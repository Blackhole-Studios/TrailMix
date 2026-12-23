package com.example.trailmix.playback

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.trailmix.data.Play
import com.example.trailmix.data.Song
import com.example.trailmix.data.TrailMixDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App-wide player. Queue policy for now: the tapped song plays, then
 * every "next" (button or end of song) is a random song from the library.
 * "Previous" restarts the song if more than [RESTART_THRESHOLD_MS] in,
 * otherwise goes back through the songs already played. After going back,
 * "next" retraces the same songs forward before picking new random ones.
 *
 * [sessionPlayer] is what the system media controls (notification, lock
 * screen) talk to; it routes their next/previous buttons to this policy.
 *
 * All calls must be made on the main thread (ExoPlayer requirement).
 */
class PlaybackController private constructor(context: Context) {

    private val appContext = context.applicationContext

    /** Main-thread scope for background lookups that feed back into the player. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val playDao = TrailMixDatabase.getDatabase(appContext).playDao()

    /** Waits for the current song to be listened to long enough to count. */
    private var listenJob: Job? = null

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

    /**
     * The player handed to the MediaSession. The underlying player only ever
     * holds one item, so next/previous are advertised and handled here.
     */
    val sessionPlayer: Player = object : ForwardingPlayer(player) {

        private val extraCommands = intArrayOf(
            Player.COMMAND_SEEK_TO_NEXT,
            Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            Player.COMMAND_SEEK_TO_PREVIOUS,
            Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
        )

        override fun getAvailableCommands(): Player.Commands {
            val base = super.getAvailableCommands()
            return if (current == null) base
            else base.buildUpon().addAll(*extraCommands).build()
        }

        override fun isCommandAvailable(command: Int): Boolean =
            availableCommands.contains(command)

        override fun hasNextMediaItem() = current != null
        override fun hasPreviousMediaItem() = current != null

        override fun seekToNext() = next()
        override fun seekToNextMediaItem() = next()
        override fun seekToPrevious() = previous()
        override fun seekToPreviousMediaItem() = previous()
    }

    /** Songs "next" can pick from. */
    private var pool: List<Song> = emptyList()

    /** Songs played before [current], most recent last. */
    private val history = ArrayDeque<Song>()

    /** Songs stepped back from with "previous", next one to replay last. */
    private val forward = ArrayDeque<Song>()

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
        // A new choice replaces the path we had stepped back along.
        forward.clear()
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

        // Retrace songs we went back from before picking a new random one.
        if (forward.isNotEmpty()) {
            playing?.let { pushHistory(it) }
            start(forward.removeLast())
            return
        }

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

        current?.let { forward.addLast(it) }
        start(history.removeLast())
    }

    /** Current position in milliseconds. */
    fun positionMs(): Long = player.currentPosition.coerceAtLeast(0)

    /** Song length in milliseconds, or 0 when unknown. */
    fun durationMs(): Long =
        player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0L

    fun seekTo(positionMs: Long) {
        if (current == null) return
        player.seekTo(positionMs.coerceAtLeast(0))
    }

    /** Playback progress in 0..1, or 0 when unknown. */
    fun progress(): Float {
        val duration = player.duration
        if (duration == C.TIME_UNSET || duration <= 0) return 0f
        return (player.currentPosition.toFloat() / duration).coerceIn(0f, 1f)
    }

    private fun start(song: Song) {
        current = song
        val item = mediaItemFor(song)
        player.setMediaItem(item)
        player.prepare()
        player.play()
        countListen(song)

        if (item.mediaMetadata.artworkUri == null) {
            addPlaceholderArtIfNeeded(song, item)
        }
    }

    /**
     * Records a play once [song] has been heard for 30 s (or half of a
     * shorter song), so skipping past songs doesn't count as listening.
     */
    private fun countListen(song: Song) {
        listenJob?.cancel()
        listenJob = scope.launch {
            while (true) {
                delay(LISTEN_POLL_MS)
                if (current?.uri != song.uri) return@launch
                val duration = player.duration
                val needed = if (duration > 0) minOf(LISTEN_THRESHOLD_MS, duration / 2)
                else LISTEN_THRESHOLD_MS
                if (player.currentPosition >= needed) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            playDao.insert(Play(songUri = song.uri, playedAt = System.currentTimeMillis()))
                        }
                    }
                    return@launch
                }
            }
        }
    }

    /**
     * Songs without cover art get generated trim-color artwork so the system
     * media controls match the app. Replacing the item with the same URI
     * only updates its metadata; playback is not interrupted.
     */
    private fun addPlaceholderArtIfNeeded(song: Song, item: MediaItem) {
        scope.launch {
            val placeholder = withContext(Dispatchers.IO) {
                if (PlaceholderArtwork.hasEmbeddedArt(appContext, song.uri)) null
                else PlaceholderArtwork.bytes(PlaceholderArtwork.currentAccent(appContext))
            } ?: return@launch

            // The song may have changed while we were looking.
            if (player.currentMediaItem?.mediaId != song.uri) return@launch

            player.replaceMediaItem(
                0,
                item.buildUpon()
                    .setMediaMetadata(
                        item.mediaMetadata.buildUpon()
                            .setArtworkData(placeholder, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                            .build()
                    )
                    .build()
            )
        }
    }

    /**
     * Media item with the metadata the system controls display. Embedded
     * cover art is read from the file by ExoPlayer; custom artwork picked in
     * the app (a file:// copy) is passed as the artwork URI.
     */
    private fun mediaItemFor(song: Song): MediaItem {
        fun String?.clean() = this?.trim()?.takeIf {
            it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true)
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artist.clean())
            .setAlbumTitle(song.album.clean())
            .apply {
                song.thumbnail
                    ?.let(Uri::parse)
                    ?.takeIf { it.scheme == "file" }
                    ?.let(::setArtworkUri)
            }
            .build()

        return MediaItem.Builder()
            .setMediaId(song.uri)
            .setUri(song.uri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun pushHistory(song: Song) {
        history.addLast(song)
        while (history.size > MAX_HISTORY) history.removeFirst()
    }

    companion object {
        private const val RESTART_THRESHOLD_MS = 3_000L
        private const val LISTEN_THRESHOLD_MS = 30_000L
        private const val LISTEN_POLL_MS = 2_000L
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
