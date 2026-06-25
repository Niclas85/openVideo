package com.openvideo.core.engine

import android.content.Context
import androidx.media3.common.util.UnstableApi
import com.openvideo.core.model.Project

@androidx.annotation.OptIn(UnstableApi::class)
class EditorEngine(context: Context) {
    val playback = PlaybackController(context)
    val exporter = Exporter(context)

    fun open(project: Project) {
        playback.load(project)
    }

    fun release() {
        playback.release()
    }
}
