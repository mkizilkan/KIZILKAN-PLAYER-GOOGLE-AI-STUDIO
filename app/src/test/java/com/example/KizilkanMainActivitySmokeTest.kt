package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KizilkanMainActivitySmokeTest {

    @get:Rule
    val activityRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun smoke_mainActivityColdStart_welcomeWizardToHomeWithoutCrash() {
        activityRule.waitForIdle()
        // First launch shows WelcomeWizardScreen when no playlists exist
        activityRule.onNodeWithTag("welcome_wizard_screen").assertIsDisplayed()

        // Switch theme and skip to Home screen
        activityRule.onNodeWithTag("welcome_theme_turkish_flag").performScrollTo().performClick()
        activityRule.waitForIdle()

        activityRule.onNodeWithTag("welcome_skip_btn").performScrollTo().performClick()
        activityRule.waitForIdle()
    }
}
