package com.example.trailmix.playback

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.trailmix.data.Song

/**
 * App-wide player. Queue policy for now: the tapped song plays, then
 * every "next" (button or end of song) is a random song from the library.
 * "Previous" restarts the song if more than [RESTART_THRESHOLD_MS] in,
 * otherwise goes back through the songs already played.
 *
 * All calls must be made on the main thread (ExoPlayer requirement).
 */
class PlaybackController private constructor(context: Context) {

    var current by mutableStateOf<Song?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    private val player: ExoPlayer =
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

    /** Songs "next" can pick from. */
    private var pool: List<Song> = emptyList()

    /** Songs played before [current], most recent last. */
    private val history = ArrayDeque<Song>()

    /** Consecutive failed songs, so a library of unplayable files can't loop forever. */
    private var consecutiveErrors = 0

    init {
        player.addListener(object : Player.Listener {

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> consecutiveErrors = 0
                    Player.STATE_ENDED -> next()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                consecutiveErrors++
                if (consecutiveErrors < pool.size.coerceAtLeast(1)) {
                    next()
                } else {
                    isPlaying = false
                }
            }
        })
    }

    /** Plays [song] now; [library] becomes the pool for random "next". */
    fun play(song: Song, library: List<Song>) {
        pool = library.filter { it.show && !it.missing }
        current?.let { pushHistory(it) }
        start(song)
    }

    fun togglePlayPause() {
        when {
            current == null -> return
            player.isPlaying -> player.pause()
            player.playbackState == Player.STATE_ENDED ||
                    player.playbackState == Player.STATE_IDLE -> {
                player.seekTo(0)
                player.prepare()
                player.play()
            }

            else -> player.play()
        }
    }

    fun next() {
        val playing = current
        val candidates = pool.filter { it.uri != playing?.uri }

        if (candidates.isEmpty()) {
            // Only one song in the library: start it over.
            if (playing != null) start(playing)
            return
        }

        playing?.let { pushHistory(it) }
        start(candidates.random())
    }

    fun previous() {
        if (current == null) return

        if (player.currentPosition > RESTART_THRESHOLD_MS || history.isEmpty()) {
            player.seekTo(0)
            player.play()
            return
        }

        start(history.removeLast())
    }

    /** Playback progress in 0..1, or 0 when unknown. */
    fun progress(): Float {
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return 0f
        return (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
    }

    private fun start(song: Song) {
        current = song
        player.setMediaItem(MediaItem.fromUri(song.uri))
        player.prepare()
        player.play()
    }

    private fun pushHistory(song: Song) {
        history.addLast(song)
        while (history.size > MAX_HISTORY) history.removeFirst()
    }

    companion object {
        private const val RESTART_THRESHOLD_MS = 3_000L
        private const val MAX_HISTORY = 100

        @Volatile
        private var instance: PlaybackController? = null

        fun get(context: Context): PlaybackController =
            instance ?: synchronized(this) {
                instance ?: PlaybackController(context.applicationContext)
                    .also { instance = it }
            }
    }
}

val LocalPlayback = staticCompositionLocalOf<PlaybackController> {
    error("PlaybackController not provided")
}
