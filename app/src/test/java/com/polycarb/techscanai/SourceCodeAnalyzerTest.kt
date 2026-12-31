package com.polycarb.techscanai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceCodeAnalyzerTest {
    @Test
    fun recognizesSupportedExtensionsCaseInsensitively() {
        listOf("Main.kt", "app.JAVA", "src/index.TSX", "lib.rs", "config.yaml", "build.gradle")
            .forEach { assertTrue("Expected supported path: $it", SourceCodeAnalyzer.isSupportedPath(it)) }
        listOf("README", "image.png", "archive.zip", "binary.dex")
            .forEach { assertFalse("Expected unsupported path: $it", SourceCodeAnalyzer.isSupportedPath(it)) }
    }

    @Test
    fun inventoriesOnlySupportedFilesOutsideIgnoredDirectories() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(
                SourceInput("src/Main.kt", "class Main"),
                SourceInput("node_modules/pkg/index.js", "function ignored() {}"),
                SourceInput("assets/logo.png", "not source"),
                SourceInput("web/app.js", "function start() {}")
            ),
            skipped = 2,
            inputName = "fixture.zip"
        )

        assertTrue(report.contains("Supported text files analyzed: 2"))
        assertTrue(report.contains("Declaration-like lines: 2"))
        assertTrue(report.contains("Kotlin=1"))
        assertTrue(report.contains("JavaScript=1"))
        assertFalse(report.contains("node_modules/pkg/index.js"))
        assertFalse(report.contains("assets/logo.png"))
    }

    @Test
    fun reportsLineLocatedHeuristicFindingsAsProbable() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(SourceInput("src/Web.kt", "val endpoint = \"http://example.test\"\nwebView.settings.javaScriptEnabled = true")),
            skipped = 0,
            inputName = "sample"
        )

        assertTrue(report.contains("[MEDIUM] Plain HTTP URL"))
        assertTrue(report.contains("Location: src/Web.kt:1"))
        assertTrue(report.contains("[MEDIUM] WebView JavaScript enabled"))
        assertTrue(report.contains("Location: src/Web.kt:2"))
        assertTrue(report.contains("Confidence: PROBABLE"))
        assertTrue(report.contains("not proof that the project is secure or bug-free") == false)
    }

    @Test
    fun redactsGenericSecretAssignmentsFromFullSourceAppendix() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(SourceInput("config.kt", "val secret = \"do-not-export-this-value\"\nval password = \"another-private-value\"")),
            skipped = 0,
            inputName = "secret-fixture"
        )

        assertTrue(report.contains("secret = [REDACTED]"))
        assertTrue(report.contains("password = [REDACTED]"))
        assertFalse(report.contains("do-not-export-this-value"))
        assertFalse(report.contains("another-private-value"))
    }

    @Test
    fun capsStoredFindingsButReportsHowManyWereOmitted() {
        val source = (1..305).joinToString("\n") { "val url$it = \"http://example.test/$it\"" }
        val report = SourceCodeAnalyzer.buildReport(
            listOf(SourceInput("src/Many.kt", source)),
            skipped = 0,
            inputName = "many-findings"
        )

        assertTrue(report.contains("300. [MEDIUM] Plain HTTP URL"))
        assertTrue(report.contains("Additional findings omitted from this report: 5"))
        assertFalse(report.contains("301. [MEDIUM] Plain HTTP URL"))
    }

    @Test
    fun inventoriesPackageJsonAndRequirementsDependencies() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(
                SourceInput("web/package.json", """{"dependencies":{"react":"^18.2.0"},"devDependencies":{"vite":"^5.0.0"}}"""),
                SourceInput("python/requirements.txt", "requests==2.31.0\nflask>=3.0")
            ),
            skipped = 0,
            inputName = "dependency-fixture"
        )

        assertTrue(report.contains("react @ ^18.2.0"))
        assertTrue(report.contains("vite @ ^5.0.0"))
        assertTrue(report.contains("requests ==2.31.0"))
        assertTrue(report.contains("flask >=3.0"))
        assertTrue(report.contains("DEPENDENCY MANIFEST INVENTORY"))
    }

    @Test
    fun inventoriesGradleCoordinatesWithoutExecutingBuildScripts() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(SourceInput("app/build.gradle.kts", """dependencies { implementation("org.example:library:1.2.3") }""")),
            skipped = 0,
            inputName = "gradle-fixture"
        )

        assertTrue(report.contains("org.example:library:1.2.3"))
        assertTrue(report.contains("build-script execution"))
    }

    @Test
    fun ignoresDependencyManifestsInsideExcludedDirectories() {
        val report = SourceCodeAnalyzer.buildReport(
            listOf(
                SourceInput("node_modules/pkg/package.json", """{"dependencies":{"ignored":"1.0"}}"""),
                SourceInput("src/Main.kt", "class Main")
            ),
            skipped = 1,
            inputName = "excluded-fixture"
        )

        assertFalse(report.contains("ignored @ 1.0"))
        assertTrue(report.contains("Dependency coordinates extracted: 0"))
    }

}
