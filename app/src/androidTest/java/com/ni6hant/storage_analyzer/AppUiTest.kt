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
 * FR-001, FR-020: overview gate and Settings screen.
 * The first-launch All files access request is recorded before launch so these tests
 * stay on the gate screen; the automatic Settings request is verified separately on device.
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
    fun overviewShowsAllFilesPermissionGate() {
        composeRule.onNodeWithText("Storage Analyzer").assertIsDisplayed()
        composeRule.onNodeWithText("All files access needed").assertIsDisplayed()
        composeRule.onNodeWithText("Allow access to manage all files").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Settings").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun settingsShowsThemeOptionsAndGoesBack() {
        composeRule.onNodeWithText("Settings").performClick()
        composeRule.onNodeWithText("Theme").assertIsDisplayed()
        composeRule.onNodeWithText("Auto").assertIsDisplayed()
        composeRule.onNodeWithText("Dark").assertIsDisplayed()
        composeRule.onNodeWithText("White").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Black (AMOLED)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Dark").performScrollTo().performClick()
        composeRule.onNodeWithText("Back").performScrollTo().performClick()
        composeRule.onNodeWithText("Storage Analyzer").performScrollTo().assertIsDisplayed()
    }
}
