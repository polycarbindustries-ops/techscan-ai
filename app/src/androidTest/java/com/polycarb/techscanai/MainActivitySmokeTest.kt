package com.polycarb.techscanai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MainActivitySmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun launchesAndShowsPrimaryEvidenceCollectionActions() {
        composeRule.onNodeWithText("TechScan AI").assertIsDisplayed()
        composeRule.onNodeWithText("Refresh apps").assertIsDisplayed()
        composeRule.onNodeWithText("Import source ZIP / code file").assertIsDisplayed()
        composeRule.onNodeWithText("Import reviewed screenshot into evidence bundle").assertIsDisplayed()
    }
}
