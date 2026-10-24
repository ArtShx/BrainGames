package com.example.braingames

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class GameNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun selecting_memory_opens_setup_screen() {
        composeRule.onNodeWithTag("play_Memory").performClick()

        composeRule.onNodeWithTag("mode_fixed").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_endless").assertIsDisplayed()
        composeRule.onNodeWithTag("mode_infinite").assertIsDisplayed()
        composeRule.onNodeWithTag("start_button").assertIsDisplayed()
    }

    @Test
    fun starting_fixed_memory_shows_first_round() {
        composeRule.onNodeWithTag("play_Memory").performClick()
        composeRule.onNodeWithTag("start_button").performClick()

        composeRule.onNodeWithText("Round 1/10").assertIsDisplayed()
        composeRule.onNodeWithText("Lives 3").assertIsDisplayed()
    }

    @Test
    fun starting_endless_memory_shows_first_level() {
        composeRule.onNodeWithTag("play_Memory").performClick()
        composeRule.onNodeWithTag("mode_endless").performClick()
        composeRule.onNodeWithTag("start_button").performClick()

        composeRule.onNodeWithText("Level 1").assertIsDisplayed()
        composeRule.onNodeWithText("Lives 3").assertIsDisplayed()
    }
}
