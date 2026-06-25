package com.openvideo.core.engine

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.openvideo.core.engine.effects.EffectMapper
import com.openvideo.core.model.Effect
import com.openvideo.core.model.Project

private const val TAG = "Playback"

@OptIn(UnstableApi::class)
class PlaybackController(context: Context) {

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus= */ false,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    Log.d(TAG, "playbackState=" + when (state) {
                        Player.STATE_IDLE -> "IDLE"
                        Player.STATE_BUFFERING -> "BUFFERING"
                        Player.STATE_READY -> "READY"
                        Player.STATE_ENDED -> "ENDED"
                        else -> "?"
                    })
                }
                override fun onPlayerError(error: PlaybackException) {
                    Log.e(TAG, "Player error", error)
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    Log.d(TAG, "isPlaying=$isPlaying")
                }
            })
        }

    fun load(project: Project) {
        val items = project.tracks
            .flatMap { it.clips }
            .map { MediaItem.fromUri(it.sourceUri) }
        player.setMediaItems(items)
        player.prepare()
    }

    fun applyEffects(effects: List<Effect>) {
        val media3Effects = EffectMapper.map(effects)
        Log.d(TAG, "applyEffects: ${media3Effects.size}")
        player.setVideoEffects(media3Effects)
    }

    fun release() {
        player.release()
    }
}
