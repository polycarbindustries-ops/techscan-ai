package com.polycarb.techscanai

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.OutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One-shot, user-consented screen capture. Captures one frame after an 8-second
 * handoff window so the user can switch to the target app. Never records continuously.
 */
class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private var outputUri: android.net.Uri? = null
    private val finished = AtomicBoolean(false)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, notification("Switch to the target app. One screenshot in 8 seconds."))
        outputUri = intent?.getParcelableExtra(EXTRA_OUTPUT_URI)
        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val resultData = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra(EXTRA_RESULT_DATA)
        }
        if (outputUri == null || resultData == null || resultCode == 0) {
            finishWithMessage("Capture not started: missing user consent or destination.")
            return START_NOT_STICKY
        }

        try {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, resultData)
            worker = HandlerThread("TechScanCapture").also { it.start() }
            handler = Handler(worker!!.looper)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    cleanup()
                }
            }, handler)
            handler?.postDelayed({ createOneFrameDisplay() }, HANDOFF_DELAY_MS)
        } catch (e: Exception) {
            finishWithMessage("Capture failed: ${e.javaClass.simpleName}")
        }
        return START_NOT_STICKY
    }

    private fun createOneFrameDisplay() {
        if (finished.get()) return
        try {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels.coerceAtLeast(1)
            val height = metrics.heightPixels.coerceAtLeast(1)
            val density = metrics.densityDpi.coerceAtLeast(1)
            reader = ImageReader.newInstance(width, height, android.graphics.PixelFormat.RGBA_8888, 2)
            reader?.setOnImageAvailableListener({ source ->
                val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedWidth = width + rowPadding / pixelStride
                    val padded = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                    padded.copyPixelsFromBuffer(plane.buffer)
                    val bitmap = Bitmap.createBitmap(padded, 0, 0, width, height)
                    padded.recycle()
                    val uri = outputUri ?: throw IllegalStateException("No output destination")
                    val saved = contentResolver.openOutputStream(uri)?.use { stream: OutputStream ->
                        bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
                    } ?: false
                    bitmap.recycle()
                    finishWithMessage(if (saved) {
                        "Screenshot saved. Review it before sharing; sensitive screen content may be visible."
                    } else "Screenshot could not be saved.")
                } catch (e: Exception) {
                    finishWithMessage("Screenshot processing failed: ${e.javaClass.simpleName}")
                } finally {
                    image.close()
                }
            }, handler)
            virtualDisplay = projection?.createVirtualDisplay(
                "TechScan-OneShot", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader?.surface, null, handler
            ) ?: throw IllegalStateException("Virtual display unavailable")
        } catch (e: Exception) {
            finishWithMessage("Screen capture unavailable: ${e.javaClass.simpleName}. The target app may block capture.")
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "TechScan screen capture", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NotificationManager::class.java)).createNotificationChannel(channel)
        }
    }

    private fun notification(message: String): Notification {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("TechScan AI screen capture")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("TechScan AI screen capture")
                .setContentText(message)
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setOngoing(true)
                .build()
        }
    }

    private fun finishWithMessage(message: String) {
        if (!finished.compareAndSet(false, true)) return
        try {
            val manager = getSystemService(NotificationManager::class.java)
            manager.notify(NOTIFICATION_ID, notification(message).also { /* completion is visible in notification */ })
        } catch (_: Exception) {}
        cleanup()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup() {
        try { virtualDisplay?.release() } catch (_: Exception) {}
        virtualDisplay = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        worker?.quitSafely()
        worker = null
        handler = null
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_RESULT_CODE = "capture_result_code"
        const val EXTRA_RESULT_DATA = "capture_result_data"
        const val EXTRA_OUTPUT_URI = "capture_output_uri"
        private const val CHANNEL_ID = "techscan_screen_capture"
        private const val NOTIFICATION_ID = 4817
        private const val HANDOFF_DELAY_MS = 8_000L
    }
}
