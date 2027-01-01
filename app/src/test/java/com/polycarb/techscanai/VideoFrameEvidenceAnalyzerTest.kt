package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class VideoFrameEvidenceAnalyzerTest {
    @Test fun samplesAtMostEightInteriorTimestamps() {
        val times = VideoFrameEvidenceAnalyzer.frameTimestampsMs(10_000L)
        assertEquals(8, times.size)
        assertEquals(1_111L, times.first())
        assertEquals(8_888L, times.last())
        assertTrue(times.all { it in 0L until 10_000L })
    }

    @Test fun handlesShortAndInvalidDurations() {
        assertEquals(listOf(0L), VideoFrameEvidenceAnalyzer.frameTimestampsMs(1L))
        assertTrue(VideoFrameEvidenceAnalyzer.frameTimestampsMs(0L).isEmpty())
        assertTrue(VideoFrameEvidenceAnalyzer.frameTimestampsMs(-10L).isEmpty())
        assertTrue(VideoFrameEvidenceAnalyzer.frameTimestampsMs(10_000L, 0).isEmpty())
    }

    @Test fun largeDurationDoesNotOverflowTimestampMath() {
        val times = VideoFrameEvidenceAnalyzer.frameTimestampsMs(Long.MAX_VALUE)
        assertEquals(8, times.size)
        assertTrue(times.all { it >= 0L && it < Long.MAX_VALUE })
        assertTrue(times.zipWithNext().all { it.first < it.second })
    }

    @Test fun callerCannotRaiseFrameLimitAboveEight() {
        assertEquals(8, VideoFrameEvidenceAnalyzer.frameTimestampsMs(60_000L, 50).size)
    }

    @Test fun smallRequestedFrameCountIsRespected() {
        assertEquals(3, VideoFrameEvidenceAnalyzer.frameTimestampsMs(60_000L, 3).size)
    }
}
