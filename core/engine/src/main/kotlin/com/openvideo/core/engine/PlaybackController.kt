package com.openvideo.core.engine

import android.content.Context
import android.util.Log
import android.os.Handler
import android.os.Looper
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "Playback"

@OptIn(UnstableApi::class)
class PlaybackController(context: Context) {
    private val appContext = context.applicationContext
    private val effectHandler = Handler(Looper.getMainLooper())
    private var pendingEffects: Runnable? = null
    private val listeners = mutableSetOf<Player.Listener>()
    private val currentPlayer = MutableStateFlow(createPlayer())
    val players = currentPlayer.asStateFlow()
    val player: ExoPlayer get() = currentPlayer.value

    fun addListener(listener: Player.Listener) {
        listeners.add(listener)
        player.addListener(listener)
    }

    private fun createPlayer(): ExoPlayer = ExoPlayer.Builder(appContext)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build(),
            /* handleAudioFocus= */ true,
        )
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply {
            // Initialize Media3's effect pipeline before any media is prepared.
            setVideoEffects(emptyList())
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
        cancelPendingEffects()
        val items = project.tracks
            .flatMap { it.clips }
            .map { MediaItem.fromUri(it.sourceUri) }
        player.setMediaItems(items)
        player.prepare()
    }

    fun applyEffects(effects: List<Effect>) {
        cancelPendingEffects()
        if ((!player.playWhenReady || player.playbackState == Player.STATE_ENDED) && player.mediaItemCount > 0) {
            // A slider emits many updates per gesture. Coalesce them before
            // allocating a decoder/GL graph, so retired graphs can finish release.
            pendingEffects = Runnable {
                pendingEffects = null
                applyEffectsNow(effects)
            }.also { effectHandler.postDelayed(it, 150L) }
        } else {
            applyEffectsNow(effects)
        }
    }

    private fun cancelPendingEffects() {
        pendingEffects?.let(effectHandler::removeCallbacks)
        pendingEffects = null
    }

    private fun applyEffectsNow(effects: List<Effect>) {
        val media3Effects = EffectMapper.map(effects)
        Log.d(TAG, "applyEffects: ${media3Effects.size}")
        val previous = player
        val ended = previous.playbackState == Player.STATE_ENDED
        if ((!previous.playWhenReady || ended) && previous.mediaItemCount > 0) {
            // Media3 1.5 retains queued frames/effect graphs while paused, even
            // after stop/prepare. Rebuild only this paused preview pipeline so
            // the first decoded frame uses the new effects and output geometry.
            val items = (0 until previous.mediaItemCount).map(previous::getMediaItemAt)
            val index = previous.currentMediaItemIndex
            // The duration itself is past the final decodable frame.
            val position = if (ended && previous.duration > 0L) {
                (previous.duration - 1L).coerceAtLeast(0L)
            } else {
                previous.currentPosition
            }
            val replacement = createPlayer().apply {
                volume = previous.volume
                playbackParameters = previous.playbackParameters
                repeatMode = previous.repeatMode
                shuffleModeEnabled = previous.shuffleModeEnabled
                setVideoEffects(media3Effects)
                listeners.forEach(::addListener)
                setMediaItems(items, index, position)
                playWhenReady = false
            }
            currentPlayer.value = replacement
            previous.release()
            replacement.prepare()
        } else {
            previous.setVideoEffects(media3Effects)
        }
    }

    fun release() {
        cancelPendingEffects()
        player.release()
    }
}
