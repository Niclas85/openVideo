package com.openvideo.app

import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import com.openvideo.feature.editor.EditorViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import androidx.test.platform.app.InstrumentationRegistry

class ProjectLoadUiInstrumentedTest {

    @get:Rule(order = 0)
    val foregroundRule = object : ExternalResource() {
        override fun before() {
            // MIUI may deny ActivityScenario's background activity launch.
            // Open the real launcher activity from the device shell first,
            // without changing background-start permissions or app data.
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            val component = "${instrumentation.targetContext.packageName}/${MainActivity::class.java.name}"
            val descriptor = instrumentation.uiAutomation.executeShellCommand(
                "am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $component",
            )
            ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { it.readBytes() }
        }
    }

    @get:Rule(order = 1)
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun savedProjectCanBeSelectedAndLoaded() {
        // Set up a fresh fixture without deleting saved projects or assuming the
        // previous session was empty. Save and load still go through the real UI.
        lateinit var editor: EditorViewModel
        composeRule.runOnUiThread {
            editor = ViewModelProvider(composeRule.activity)[EditorViewModel::class.java]
            editor.loadTestVideo()
            // Playback continuously updates Compose state. Keep the fixture
            // paused so UI synchronization can settle before save/load taps.
            editor.player.pause()
        }
        composeRule.waitUntil(timeoutMillis = 15_000L) {
            (editor.state.value.project?.tracks?.firstOrNull()?.clips?.firstOrNull()
                ?.sourceOutMicros ?: 0L) > 0L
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
            composeRule.onAllNodes(hasContentDescription("load_saved_project_", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeRule.onAllNodes(hasContentDescription("load_saved_project_", substring = true))
            .onFirst()
            .performClick()

        composeRule.waitUntil(timeoutMillis = 20_000L) {
            composeRule.onAllNodes(hasText("Projekt geladen", substring = true))
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
    }
}
