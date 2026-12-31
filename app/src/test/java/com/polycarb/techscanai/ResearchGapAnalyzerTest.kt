package com.polycarb.techscanai
import org.junit.Assert.*
import org.junit.Test
class ResearchGapAnalyzerTest {
 private fun entry(category:String,label:String)=EvidenceLedgerEntry("id",category,"claim",label,"source","locator","method","time","MEDIUM")
 @Test fun reportsUnknownAreasWithoutCallingThemAbsent() {
  val r=ResearchGapAnalyzer.buildReport(listOf(entry("App identity","VERIFIED")),listOf("App identity","Runtime behaviour"))
  assertTrue(r.contains("[EVIDENCE_RECORDED] App identity"))
  assertTrue(r.contains("[UNKNOWN_GAP] Runtime behaviour"))
  assertTrue(r.contains("UNKNOWN, not absent"))
 }
 @Test fun separatesProbableEvidenceFromVerifiedEvidence() {
  val r=ResearchGapAnalyzer.buildReport(listOf(entry("Dependencies and licences","PROBABLE")),listOf("Dependencies and licences"))
  assertTrue(r.contains("[NEEDS_VERIFICATION] Dependencies and licences"))
  assertTrue(r.contains("corroborate the heuristic"))
 }
 @Test fun boundsExpectedAreasAndLedgerEntries() {
  val areas=(1..110).map { "Area-" + it }
  val r=ResearchGapAnalyzer.buildReport(emptyList(),areas)
  assertTrue(r.contains("Expected areas considered: 100"))
  assertFalse(r.contains("Area-101"))
 }
}
