package com.openvideo.feature.editor

import org.junit.Assert.*
import org.junit.Test
import com.openvideo.core.model.*

class EditingRulesTest {
    @Test fun persistenceIncludesSpeedTrimAndEffectsWhileShowingOriginal() {
        val clip = Clip(sourceUri = "content://test", sourceInMicros = 1_000_000,
            sourceOutMicros = 3_000_000, timelineStartMicros = 0, speed = 2f)
        val project = Project(name = "Test", tracks = listOf(Track(kind = TrackKind.VIDEO, clips = listOf(clip))))
        val effect = ColorFilter(startMicros = 0, endMicros = Long.MAX_VALUE, preset = FilterPreset.MONO)
        val state = EditorUiState(project = project, previewOriginal = true, playbackSpeed = 1f,
            trimInMicros = 0, trimOutMicros = 5_000_000, audioMuted = true)
        val updated = state.synchronizedProject(listOf(effect))!!.tracks.first().clips.first()
        assertEquals(1f, updated.speed)
        assertEquals(0L, updated.sourceInMicros)
        assertEquals(5_000_000L, updated.sourceOutMicros)
        assertEquals(0f, updated.volume)
        assertEquals(listOf(effect), updated.effects)
    }

    @Test fun unchangedEditsDoNotRequireAnotherSave() {
        val clip = Clip(sourceUri = "content://test", sourceInMicros = 0, sourceOutMicros = 0, timelineStartMicros = 0)
        val project = Project(name = "Test", tracks = listOf(Track(kind = TrackKind.VIDEO, clips = listOf(clip))))
        assertEquals(project, EditorUiState(project = project).synchronizedProject(emptyList()))
    }

}
