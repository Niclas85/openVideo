package com.openvideo.app

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class ProjectLoadUiInstrumentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun savedProjectCanBeSelectedAndLoaded() {
        composeRule.onAllNodesWithContentDescription("load_test_video")
            .onFirst()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            composeRule.onAllNodesWithContentDescription("save_project")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeRule.onAllNodesWithContentDescription("save_project")
            .onFirst()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 20_000L) {
            composeRule.onAllNodes(hasText("Projekt gespeichert", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }

        composeRule.onAllNodesWithContentDescription("load_project")
            .onFirst()
            .performClick()
        composeRule.waitUntil(timeoutMillis = 10_000L) {
            composeRule.onAllNodesWithText("Untitled")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onAllNodesWithText("Untitled")
            .onFirst()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 20_000L) {
            composeRule.onAllNodes(hasText("Projekt geladen", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }
}
