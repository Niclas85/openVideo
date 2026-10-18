package com.openvideo.feature.editor

import com.openvideo.core.model.Effect
import com.openvideo.core.model.Project
import com.openvideo.core.model.TrackKind

/** The preview cache must never decide which edits get saved or exported. */
internal fun EditorUiState.synchronizedProject(effects: List<Effect>): Project? {
    val current = project ?: return null
    val videoIndex = current.tracks.indexOfFirst { it.kind == TrackKind.VIDEO }
    return current.copy(tracks = current.tracks.mapIndexed { index, track ->
        if (index != videoIndex) track else track.copy(
            muted = audioMuted,
            clips = track.clips.mapIndexed { clipIndex, clip ->
                if (clipIndex != 0) clip else clip.copy(effects = effects,
                    speed = playbackSpeed, volume = if (audioMuted) 0f else 1f,
                    sourceInMicros = trimInMicros, sourceOutMicros = trimOutMicros)
            },
        )
    })
}
