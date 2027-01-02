package com.polycarb.techscanai
import org.junit.Assert.*
import org.junit.Test
class EvidenceContradictionAnalyzerTest {
 private fun e(id:String,claim:String)=EvidenceLedgerEntry(id,"Permission",claim,if(claim.contains("not requested"))"PROBABLE" else "VERIFIED","AndroidManifest.xml","android.permission.CAMERA","manifest parser","2026-12-31","MEDIUM")
 @Test fun flagsOpposingClaimsAtSameLocator() {
  val r=EvidenceContradictionAnalyzer.buildReport(listOf(e("A","camera permission requested"),e("B","camera permission not requested")))
  assertTrue(r, r.contains("Contradiction candidates: 1"))
  assertTrue(r, r.contains("requested vs not requested"))
 }
 @Test fun doesNotCompareDifferentLocators() {
  val r=EvidenceContradictionAnalyzer.buildReport(listOf(e("A","permission enabled").copy(locator="screen A"),e("B","permission disabled").copy(locator="screen B")))
  assertTrue(r.contains("Contradiction candidates: 0"))
 }
 @Test fun doesNotCompareDifferentCategoriesAtSameLocator() {
  val r = EvidenceContradictionAnalyzer.buildReport(listOf(
   e("A","feature enabled").copy(category="Permission"),
   e("B","feature disabled").copy(category="Gameplay")
  ))
  assertTrue(r.contains("Contradiction candidates: 0"))
 }
 @Test fun doesNotResolveOrOverruleClaims() {
  val r=EvidenceContradictionAnalyzer.buildReport(listOf(e("A","feature enabled"),e("B","feature disabled")))
  assertTrue(r.contains("does not decide which claim is true"))
 }
}
