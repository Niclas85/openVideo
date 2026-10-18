package com.openvideo.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.openvideo.feature.editor.EditorViewModel
import com.openvideo.feature.editor.ContextAction
import com.openvideo.core.model.ColorFilter
import com.openvideo.core.model.FilterPreset
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EditorStateRegressionTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun withEditor(test: (EditorViewModel) -> Unit) {
        val app = instrumentation.targetContext.applicationContext as Application
        val video = File(app.cacheDir, "state-regression-source.mp4")
        instrumentation.context.assets.open("people_sample.mp4").use { input ->
            video.outputStream().use(input::copyTo)
        }
        val store = ViewModelStore()
        lateinit var vm: EditorViewModel
        instrumentation.runOnMainSync {
            vm = ViewModelProvider(object : ViewModelStoreOwner { override val viewModelStore = store },
                ViewModelProvider.AndroidViewModelFactory(app))[EditorViewModel::class.java]
            // Select immediately, while restoration can still be waiting on storage.
            vm.onVideoSelected(Uri.fromFile(video))
        }
        try {
            val deadline = System.currentTimeMillis() + 15_000
            var ready = false
            while (!ready && System.currentTimeMillis() < deadline) {
                instrumentation.runOnMainSync {
                    ready = vm.player.playbackState == androidx.media3.common.Player.STATE_READY &&
                        (vm.state.value.project?.tracks?.firstOrNull()?.clips?.firstOrNull()?.sourceOutMicros ?: 0L) > 0L
                }
                Thread.sleep(50)
            }
            assertTrue("Test video must be ready", ready)
            instrumentation.runOnMainSync {
                assertEquals(Uri.fromFile(video).toString(),
                    vm.state.value.project!!.tracks.first().clips.first().sourceUri)
            }
            test(vm)
        } finally { instrumentation.runOnMainSync { store.clear() } }
    }

    @Test fun originalPreviewDoesNotPreventSavingEdits() = withEditor { vm ->
        instrumentation.runOnMainSync {
            vm.toggleOriginalPreview()
            vm.onContextAction(ContextAction.ApplyFilter(FilterPreset.MONO))
            val clip = vm.state.value.project!!.tracks.first().clips.first()
            assertEquals(FilterPreset.MONO, clip.effects.filterIsInstance<ColorFilter>().single().preset)
            vm.toggleOriginalPreview()
            assertFalse(vm.state.value.previewOriginal)
            assertEquals(clip.effects, vm.state.value.project!!.tracks.first().clips.first().effects)
        }
    }

    @Test fun constantSpeedResetAndUndoPersistToProject() = withEditor { vm ->
        instrumentation.runOnMainSync {
            vm.setSpeed(2f)
            vm.finishContinuousEdit()
            vm.resetSpeed()
            assertEquals(1f, vm.state.value.project!!.tracks.first().clips.first().speed)
            vm.undo()
            assertEquals(2f, vm.state.value.project!!.tracks.first().clips.first().speed)
            vm.redo()
            assertEquals(1f, vm.state.value.project!!.tracks.first().clips.first().speed)
        }
    }

    @Test fun trimUndoAndRedoRestoreExportBounds() = withEditor { vm ->
        instrumentation.runOnMainSync {
            val original = vm.state.value.project!!.tracks.first().clips.first()
            vm.player.pause()
            vm.player.seekTo(1000)
            vm.markTrimOut()
            val trimmed = vm.state.value.project!!.tracks.first().clips.first()
            assertEquals(1_000_000L, trimmed.sourceOutMicros)
            assertTrue("Trim ${trimmed.sourceOutMicros} must shorten ${original.sourceOutMicros}",
                trimmed.sourceOutMicros < original.sourceOutMicros)
            vm.undo()
            assertEquals(original.sourceOutMicros, vm.state.value.project!!.tracks.first().clips.first().sourceOutMicros)
            vm.redo()
            assertEquals(trimmed.sourceOutMicros, vm.state.value.project!!.tracks.first().clips.first().sourceOutMicros)
        }
    }
}
