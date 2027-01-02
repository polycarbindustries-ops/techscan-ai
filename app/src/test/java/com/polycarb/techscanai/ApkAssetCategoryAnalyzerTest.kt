package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class ApkAssetCategoryAnalyzerTest {
    @Test fun classifiesCommonGameAssetFamilies() {
        val result = ApkAssetCategoryAnalyzer.analyze(listOf(
            "base:assets/ui/home.png",
            "split-1:assets/models/board.glb",
            "base:assets/audio/click.ogg",
            "base:assets/fonts/game.ttf",
            "base:assets/locale/en/strings.json",
            "base:assets/config/game.json",
            "base:assets/unknown.payload"
        ))
        val counts = result.categories.associate { it.category to it.count }
        assertEquals(1, counts["IMAGE_TEXTURE"])
        assertEquals(1, counts["MODEL_3D"])
        assertEquals(1, counts["AUDIO"])
        assertEquals(1, counts["FONT"])
        assertEquals(1, counts["LOCALIZATION"])
        assertEquals(1, counts["CONFIG_DATA"])
        assertEquals(1, counts["OTHER_PACKAGED_RESOURCE"])
    }

    @Test fun preservesSplitAndOriginalArchiveLocators() {
        val result = ApkAssetCategoryAnalyzer.analyze(listOf("split-2:assets/vehicles/car.glb"))
        assertEquals("split-2:assets/vehicles/car.glb", result.categories.single().samplePaths.single())
    }

    @Test fun boundsInputAndMarksTruncation() {
        val paths = (1..(ApkAssetCategoryAnalyzer.MAX_INPUT_PATHS + 2)).map { "base:assets/$it.png" }
        val result = ApkAssetCategoryAnalyzer.analyze(paths)
        assertEquals(ApkAssetCategoryAnalyzer.MAX_INPUT_PATHS, result.inspectedPaths)
        assertTrue(result.truncated)
    }

    @Test fun doesNotTreatUnknownOrEmptyInventoryAsProofOfAbsence() {
        val result = ApkAssetCategoryAnalyzer.analyze(emptyList())
        assertTrue(result.categories.isEmpty())
        assertTrue(result.report.contains("does not prove"))
    }
}
