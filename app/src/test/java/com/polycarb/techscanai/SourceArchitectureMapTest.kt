package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class SourceArchitectureMapTest {
    @Test fun groupsPathsWithoutClaimingCompilerAccuracy() {
        val report = SourceArchitectureMap.buildReport(
            listOf(
                SourceInput("app/src/ui/HomeScreen.kt", "class HomeScreen"),
                SourceInput("app/src/data/UserRepository.kt", "class UserRepository"),
                SourceInput("app/src/network/ApiClient.kt", "class ApiClient"),
                SourceInput("app/src/domain/LoadUser.kt", "class LoadUser")
            ),
            "sample.zip"
        )
        assertTrue(report.contains("UI / presentation (PROBABLE)"))
        assertTrue(report.contains("Data / repositories (PROBABLE)"))
        assertTrue(report.contains("Network / API (PROBABLE)"))
        assertTrue(report.contains("Domain / use cases (PROBABLE)"))
        assertTrue(report.contains("not a verified architecture specification"))
    }

    @Test fun marksPathsAndExtensionsAsDirectlyObserved() {
        val report = SourceArchitectureMap.buildReport(
            listOf(SourceInput("src/Main.kt", "fun main() {}"), SourceInput("res/logo.png", "binary")),
            "fixture"
        )
        assertTrue(report.contains("src/Main.kt"))
        assertTrue(report.contains("[no extension]") == false)
        assertTrue(report.contains("kt: 1"))
        assertTrue(report.contains("png: 1"))
        assertTrue(report.contains("POSSIBLE ENTRY-POINT FILENAMES — PROBABLE"))
        assertTrue(report.contains("execution role UNKNOWN"))
    }

    @Test fun ignoresUnsafeAndGeneratedPathsAndBoundsFileCount() {
        val report = SourceArchitectureMap.buildReport(
            listOf(
                SourceInput("../outside.kt", "class Outside"),
                SourceInput("build/generated/Generated.kt", "class Generated"),
                SourceInput("src/Keep.kt", "class Keep")
            ),
            "fixture"
        )
        assertFalse(report.contains("outside.kt"))
        assertFalse(report.contains("Generated.kt"))
        assertTrue(report.contains("src/Keep.kt"))
        assertTrue(report.contains("Files mapped: 1"))
        assertTrue(report.contains("Files omitted by bound/filter: 2"))
    }
}
