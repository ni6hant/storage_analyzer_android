package com.ni6hant.storage_analyzer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.storage_analyzer.ui.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** AT-001, FR-001, FR-007, FR-020: least-privilege overview and access explanation UI. */
@RunWith(AndroidJUnit4::class)
class AppUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun overviewShowsModesWithoutBroadPermissionPrompt() {
        composeRule.onNodeWithText("Storage Analyzer").assertIsDisplayed()
        composeRule.onNodeWithText("Folder access (no extra permission)").assertIsDisplayed()
        composeRule.onNodeWithText("Add folder").assertIsDisplayed()
        composeRule.onNodeWithText("All files access (optional)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Set up all files access").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun accessScreenExplainsModesAndGoesBack() {
        composeRule.onNodeWithText("Access").performClick()
        composeRule.onNodeWithText("Access and coverage").assertIsDisplayed()
        composeRule.onNodeWithText("1. Folder access (SAF, no storage permission)").assertIsDisplayed()
        composeRule.onNodeWithText("Privacy").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Back").performScrollTo().performClick()
        composeRule.onNodeWithText("Storage Analyzer").performScrollTo().assertIsDisplayed()
    }
}
