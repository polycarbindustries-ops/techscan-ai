package com.polycarb.techscanai

import org.junit.Assert.*
import org.junit.Test

class GameProgressionEvidenceAnalyzerTest {
 @Test fun recordsProgressionAndEconomyEvidenceWithoutInferringRates() {
  val r=GameProgressionEvidenceAnalyzer.analyze("LEVEL | Level 4 | complete stage 3 | level changes from 3 to 4 | level-up.png\nCURRENCY | Coins | finish daily task | +50 coins | reward-screen.png\nUNLOCK | Desert map | reach level 10 | map becomes selectable | map-menu.png")
  assertEquals(3,r.records.size); assertEquals("CURRENCY",r.records[1].category)
  assertTrue(r.report.contains("No progression formula"))
  assertTrue(r.json.toString().contains("USER_REPORTED_NOT_INDEPENDENTLY_VERIFIED"))
 }
 @Test fun flagsIncompleteLinesAndCapsRecords() {
  val input=buildString { appendLine("LEVEL | missing fields"); repeat(GameProgressionEvidenceAnalyzer.MAX_RECORDS+2){appendLine("XP | XP | win match | +100 XP | result-$it")} }
  val r=GameProgressionEvidenceAnalyzer.analyze(input)
  assertEquals(GameProgressionEvidenceAnalyzer.MAX_RECORDS,r.records.size)
  assertTrue(r.incompleteLines.contains(1)); assertTrue(r.json.optBoolean("input_or_record_truncated"))
 }
 @Test fun unknownCategoryAndEmptyInputRemainConservative() {
  val parsed=GameProgressionEvidenceAnalyzer.analyze("CUSTOM | badge | complete challenge | badge unlocked | badge.png")
  assertEquals("OTHER",parsed.records.single().category)
  assertTrue(GameProgressionEvidenceAnalyzer.analyze("").report.contains("remain UNKNOWN"))
 }
}
