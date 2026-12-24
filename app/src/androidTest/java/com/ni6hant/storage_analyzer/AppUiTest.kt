package com.ni6hant.storage_analyzer

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ni6hant.storage_analyzer.data.preferences.UserPreferences
import com.ni6hant.storage_analyzer.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * FR-001, FR-007, FR-020: overview and access UI.
 * The first-launch All files access request is recorded before launch so these tests
 * stay on the overview screen; that request is verified separately on device.
 */
@RunWith(AndroidJUnit4::class)
class AppUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        runBlocking { UserPreferences(context).consumeFirstLaunchAccessPrompt() }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        composeRule.waitForIdle()
    }

    @After
    fun tearDown() {
        scenario.close()
    }

    @Test
    fun overviewShowsModes() {
        composeRule.onNodeWithText("Storage Analyzer").assertIsDisplayed()
        composeRule.onNodeWithText("Folder access (no extra permission)").assertIsDisplayed()
        composeRule.onNodeWithText("Add folder").assertIsDisplayed()
        composeRule.onNodeWithText("All files access").performScrollTo().assertIsDisplayed()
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
