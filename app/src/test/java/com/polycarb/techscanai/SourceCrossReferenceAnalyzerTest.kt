package com.polycarb.techscanai

import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCrossReferenceAnalyzerTest {
    @Test
    fun indexesDeclarationsAndImportsWithLocations() {
        val report = SourceCrossReferenceAnalyzer.buildReport(
            listOf(
                SourceInput("src/Main.kt", "import kotlin.collections.List\nclass Main\nfun start() {}"),
                SourceInput("web/app.js", "import React from 'react';\nfunction render() {}")
            )
        )

        assertTrue(report.contains("class Main — src/Main.kt:2"))
        assertTrue(report.contains("fun start — src/Main.kt:3"))
        assertTrue(report.contains("function render — web/app.js:2"))
        assertTrue(report.contains("kotlin.collections.List — src/Main.kt:1"))
        assertTrue(report.contains("PROBABLE"))
        assertTrue(report.contains("Not a compiler symbol table"))
        assertTrue(report.contains("Import-like references: 2"))
    }

    @Test
    fun boundsFilesAndEntries() {
        val files = (1..501).map { SourceInput("src/F$it.kt", "class Item$it") }
        val report = SourceCrossReferenceAnalyzer.buildReport(files)
        assertTrue(report.contains("Files scanned: 500 (additional files omitted by limit)"))
        assertTrue(report.contains("Declaration-like symbols: 500"))
    }
}
