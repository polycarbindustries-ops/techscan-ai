package com.polycarb.techscanai
import org.junit.Assert.*
import org.junit.Test
class SourceArchitectureMapTest {
 @Test fun groupsPathsAsProbableLayers() {
  val r=SourceArchitectureMap.buildReport(listOf(SourceInput("app/src/ui/HomeScreen.kt","class HomeScreen"),SourceInput("app/src/data/UserRepository.kt","class UserRepository"),SourceInput("app/src/network/ApiClient.kt","class ApiClient"),SourceInput("app/src/domain/LoadUser.kt","class LoadUser")),"sample.zip")
  assertTrue(r.contains("UI / presentation (PROBABLE)")); assertTrue(r.contains("Data / repositories (PROBABLE)")); assertTrue(r.contains("Network / API (PROBABLE)")); assertTrue(r.contains("Domain / use cases (PROBABLE)")); assertTrue(r.contains("not a verified architecture specification"))
 }
 @Test fun reportsObservedExtensionsAndProbableEntryFilename() {
  val r=SourceArchitectureMap.buildReport(listOf(SourceInput("src/Main.kt","fun main() {}"),SourceInput("res/logo.png","binary")),"fixture")
  assertTrue(r.contains("src/Main.kt")); assertTrue(r.contains("kt: 1")); assertTrue(r.contains("png: 1")); assertTrue(r.contains("POSSIBLE ENTRY-POINT FILENAMES — PROBABLE")); assertTrue(r.contains("execution role UNKNOWN"))
 }
 @Test fun filtersUnsafeAndGeneratedPaths() {
  val r=SourceArchitectureMap.buildReport(listOf(SourceInput("../outside.kt","class Outside"),SourceInput("build/generated/Generated.kt","class Generated"),SourceInput("src/Keep.kt","class Keep")),"fixture")
  assertFalse(r.contains("outside.kt")); assertFalse(r.contains("Generated.kt")); assertTrue(r.contains("src/Keep.kt")); assertTrue(r.contains("Files mapped: 1")); assertTrue(r.contains("Files omitted by bound/filter: 2"))
 }
}
