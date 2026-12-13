package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @get:Rule
  val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Test
  fun appName_matchesTabExtend() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("TabExtend", appName)
  }

  @Test
  fun navigationTabs_andValidationError_workCleanly() {
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("launch_display_button").assertIsDisplayed()

    // Invalid port shows validation error without launching display mode
    composeTestRule.onNodeWithTag("host_port_input").performTextReplacement("99999")
    composeTestRule.onNodeWithTag("launch_display_button").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("validation_error_text").assertIsDisplayed()

    // Switch to Decoders and Telemetry tabs
    composeTestRule.onNodeWithTag("nav_decoders").performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("software_fallback_switch").assertIsDisplayed()

    composeTestRule.onNodeWithTag("nav_telemetry").performClick()
    composeTestRule.waitForIdle()
  }
}
