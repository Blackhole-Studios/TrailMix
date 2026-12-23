package com.example.trailmix.playback

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.example.trailmix.data.Play
import com.example.trailmix.data.Song
import com.example.trailmix.data.TrailMixDatabase
import com.example.trailmix.settings.AppSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * App-wide player. With [shuffle] on (the default), the tapped song plays,
 * then every "next" (button or end of song) is a random song from the pool.
 * With shuffle off, "next" follows the list the song was tapped in, and
 * [repeat] decides what happens at its end (or repeats one song).
 * "Previous" restarts the song if more than [RESTART_THRESHOLD_MS] in,
 * otherwise goes back through the songs already played. After going back,
 * "next" retraces the same songs forward before picking new random ones.
 *
 * With gapless playback on, the song that will play next is queued in the
 * player as a second item, so ExoPlayer moves into it without a gap.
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

    private val database = TrailMixDatabase.getDatabase(appContext)
    private val playDao = database.playDao()
    private val songDao = database.songDao()

    private val settings = AppSettings.get(appContext)

    val equalizer = EqualizerControl()

    /** Waits for the current song to be listened to long enough to count. */
    private var listenJob: Job? = null

    /** Applies fades and volume normalization while playing. */
    private var volumeJob: Job? = null

    private var sleepJob: Job? = null

    var current by mutableStateOf<Song?>(null)
        private set

    var isPlaying by mutableStateOf(false)
        private set

    /** Random "next" from the pool; off plays the tapped list in order. */
    var shuffle by mutableStateOf(PlaybackSettings.shuffle(appContext))
        private set

    var repeat by mutableStateOf(PlaybackSettings.repeat(appContext))
        private set

    /** When the sleep timer pauses playback (epoch ms), or null. */
    var sleepEndsAt by mutableStateOf<Long?>(null)
        private set

    /** Sleep timer set to stop when the current song ends. */
    var sleepAfterSong by mutableStateOf(false)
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
            .setHandleAudioBecomingNoisy(settings.pauseOnDisconnect)
            .build()

    /**
     * The player handed to the MediaSession. Next/previous are advertised
     * and handled here, by the queue policy above.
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

    /** The list the song was tapped in, played in order when shuffle is off. */
    private var order: List<Song> = emptyList()

    /** Songs played before [current], most recent last. */
    private val history = ArrayDeque<Song>()

    /** Songs stepped back from with "previous", next one to replay last. */
    private val forward = ArrayDeque<Song>()

    /** The song queued after [current] in the player (gapless), if any. */
    private var upNext: Song? = null

    /** ReplayGain volume for the current song (1 = unchanged). */
    private var replayGain = 1f

    /** Consecutive failed songs, so a library of unplayable files can't loop forever. */
    private var consecutiveErrors = 0

    init {
        player.addListener(object : Player.Listener {

            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) startVolumeLoop() else {
                    volumeJob?.cancel()
                    saveResumePoint()
                }
            }

            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> consecutiveErrors = 0
                    Player.STATE_ENDED -> onSongEnded()
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) onGaplessAdvance()
            }

            override fun onTracksChanged(tracks: Tracks) {
                replayGain = replayGainVolume(tracks)
                applyVolume()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                attachEqualizer(audioSessionId)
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

        player.skipSilenceEnabled = settings.skipSilence
        player.audioSessionId.takeIf { it != C.AUDIO_SESSION_ID_UNSET }?.let(::attachEqualizer)

        // Follow settings changes made while the app runs.
        scope.launch { snapshotFlow { settings.skipSilence }.collect { player.skipSilenceEnabled = it } }
        scope.launch {
            snapshotFlow { settings.pauseOnDisconnect }.collect { player.setHandleAudioBecomingNoisy(it) }
        }
        scope.launch { snapshotFlow { settings.gapless }.collect { queueNext() } }
        scope.launch { snapshotFlow { settings.normalizeVolume to settings.crossfadeSeconds }.collect { applyVolume() } }
        scope.launch {
            snapshotFlow {
                Triple(settings.equalizerOn, settings.equalizerPreset, settings.equalizerBands)
            }.collect { applyEqualizer() }
        }
    }

    // ---------- Public controls ----------

    /**
     * Plays [song] now. [library] is the pool for random "next"; [inOrder]
     * is the list played in order when shuffle is off (defaults to [library]).
     */
    fun play(song: Song, library: List<Song>, inOrder: List<Song> = library) {
        pool = library.filter { it.show && !it.missing }
        order = inOrder.filter { it.show && !it.missing }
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

    fun updateShuffle(on: Boolean) {
        shuffle = on
        PlaybackSettings.save(appContext, shuffle, repeat)
        queueNext()
    }

    fun updateRepeat(mode: RepeatMode) {
        repeat = mode
        PlaybackSettings.save(appContext, shuffle, repeat)
        queueNext()
    }

    /** Re-reads shuffle and repeat, e.g. after a restore. */
    fun reloadSettings() {
        shuffle = PlaybackSettings.shuffle(appContext)
        repeat = PlaybackSettings.repeat(appContext)
        queueNext()
    }

    /** The next button: skips ahead (never repeats the same song). */
    fun next() {
        val playing = current ?: return

        // Use the song already queued, so the pick matches what was coming.
        val queued = upNext?.takeIf { it.uri != playing.uri }
        val target = queued ?: decideNext(fromSongEnd = false)

        if (target == null) {
            // End of the list with repeat off: back to the first song, paused.
            val first = order.firstOrNull() ?: return
            advanceTo(first)
            start(first, autoplay = false)
            return
        }

        advanceTo(target)
        start(target)
    }

    fun previous() {
        val playing = current ?: return

        if (player.currentPosition > RESTART_THRESHOLD_MS || history.isEmpty()) {
            player.seekTo(0)
            player.play()
            return
        }

        forward.addLast(playing)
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
        applyVolume()
    }

    /** Playback progress in 0..1, or 0 when unknown. */
    fun progress(): Float {
        val duration = durationMs()
        if (duration <= 0) return 0f
        return (positionMs().toFloat() / duration).coerceIn(0f, 1f)
    }

    // ---------- Sleep timer ----------

    /** Pauses playback after [minutes]. */
    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        val endsAt = System.currentTimeMillis() + minutes * 60_000L
        sleepEndsAt = endsAt
        sleepJob = scope.launch {
            delay(endsAt - System.currentTimeMillis())
            player.pause()
            sleepEndsAt = null
        }
    }

    /** Stops when the current song ends. */
    fun sleepAtEndOfSong() {
        cancelSleepTimer()
        sleepAfterSong = true
        queueNext()
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        sleepJob = null
        sleepEndsAt = null
        if (sleepAfterSong) {
            sleepAfterSong = false
            queueNext()
        }
    }

    // ---------- Resume ----------

    /**
     * Puts the last played song back, paused at its old position, when
     * "Resume where I left off" is on and nothing is playing yet.
     */
    fun restoreLastSong() {
        if (current != null || !settings.resumeLastSong) return
        val uri = settings.lastSongUri.takeIf { it.isNotBlank() } ?: return
        val position = settings.lastPositionMs

        scope.launch {
            val (song, library) = withContext(Dispatchers.IO) {
                songDao.getByUri(uri) to songDao.getAll().filter { it.show && !it.missing }
            }
            if (song == null || !song.show || song.missing || current != null) return@launch

            pool = library
            order = library
            start(song, autoplay = false, startPositionMs = position)
        }
    }

    private fun saveResumePoint() {
        val song = current ?: return
        settings.lastSongUri = song.uri
        settings.lastPositionMs = positionMs()
    }

    // ---------- Queue policy ----------

    /**
     * The song that should follow [current], or null when nothing should
     * (end of the list with repeat off). [fromSongEnd] is true when the
     * song finishes by itself, where repeat one replays it.
     */
    private fun decideNext(fromSongEnd: Boolean): Song? {
        val playing = current ?: return null

        if (fromSongEnd && repeat == RepeatMode.ONE) return playing

        // Retrace songs we went back from before picking a new one.
        forward.lastOrNull()?.let { return it }

        if (!shuffle) {
            if (order.isEmpty()) return playing
            val index = order.indexOfFirst { it.uri == playing.uri }
            return order.getOrNull(index + 1)
                ?: if (repeat == RepeatMode.ALL) order.first() else null
        }

        val candidates = pool.filter { it.uri != playing.uri }
        // Only one song in the library: start it over.
        return if (candidates.isEmpty()) playing else candidates.random()
    }

    /** History bookkeeping for moving from [current] to [target]. */
    private fun advanceTo(target: Song) {
        if (forward.lastOrNull()?.uri == target.uri) forward.removeLast()
        current?.takeIf { it.uri != target.uri }?.let { pushHistory(it) }
    }

    /** The song finished and nothing was queued after it. */
    private fun onSongEnded() {
        if (sleepAfterSong) {
            sleepAfterSong = false
            saveResumePoint()
            return
        }
        val target = decideNext(fromSongEnd = true) ?: return
        advanceTo(target)
        start(target)
    }

    /** ExoPlayer moved into the queued song by itself (gapless). */
    private fun onGaplessAdvance() {
        val song = upNext ?: return
        upNext = null
        advanceTo(song)
        current = song

        // Drop the finished song so the current one is always the first item.
        val index = player.currentMediaItemIndex
        if (index > 0) player.removeMediaItems(0, index)

        onSongStarted(song, startPositionMs = 0)
    }

    /** Queues the song that will follow, when gapless is on. */
    private fun queueNext() {
        if (current == null) return

        val index = player.currentMediaItemIndex
        if (player.mediaItemCount > index + 1) {
            player.removeMediaItems(index + 1, player.mediaItemCount)
        }
        upNext = null

        if (!settings.gapless || sleepAfterSong) return
        val following = decideNext(fromSongEnd = true) ?: return
        upNext = following
        player.addMediaItem(mediaItemFor(following))
    }

    private fun start(song: Song, autoplay: Boolean = true, startPositionMs: Long = 0) {
        current = song
        upNext = null
        val item = mediaItemFor(song)
        player.setMediaItem(item, startPositionMs)
        player.prepare()
        if (autoplay) player.play() else player.pause()
        onSongStarted(song, startPositionMs)
    }

    private fun onSongStarted(song: Song, startPositionMs: Long) {
        replayGain = 1f
        applyVolume()
        countListen(song, startPositionMs)
        saveResumePoint()
        queueNext()

        val item = player.currentMediaItem
        if (item != null && item.mediaMetadata.artworkUri == null) {
            addPlaceholderArtIfNeeded(song, item)
        }
    }

    // ---------- Volume: fades and normalization ----------

    private fun startVolumeLoop() {
        volumeJob?.cancel()
        volumeJob = scope.launch {
            var ticks = 0
            while (true) {
                applyVolume()
                // Remember the position every ~10 s for "resume".
                if (++ticks % 100 == 0) saveResumePoint()
                delay(VOLUME_TICK_MS)
            }
        }
    }

    /**
     * Volume = ReplayGain (when normalizing) x fade. With crossfade set,
     * each song fades in over its first seconds and out over its last.
     */
    private fun applyVolume() {
        val gain = if (settings.normalizeVolume) replayGain else 1f

        val fadeMs = settings.crossfadeSeconds * 1000L
        var fade = 1f
        if (fadeMs > 0 && current != null) {
            val position = positionMs()
            val duration = durationMs()
            fade = minOf(fade, position.toFloat() / fadeMs)
            if (duration > 0) fade = minOf(fade, (duration - position).toFloat() / fadeMs)
        }

        player.volume = (gain * fade.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }

    // ---------- Equalizer ----------

    private fun attachEqualizer(audioSessionId: Int) {
        equalizer.attach(audioSessionId)
        applyEqualizer()
    }

    private fun applyEqualizer() {
        equalizer.apply(
            enabled = settings.equalizerOn,
            preset = settings.equalizerPreset,
            levels = settings.equalizerBands.split(",").mapNotNull { it.trim().toIntOrNull() }
        )
    }

    // ---------- Listening stats ----------

    /**
     * Records a play once [song] has been heard for the "counts as a listen"
     * time (or half of a shorter song), so skipping doesn't count.
     */
    private fun countListen(song: Song, startPositionMs: Long) {
        listenJob?.cancel()
        if (!settings.countPlays) return
        val threshold = settings.listenSeconds * 1000L

        listenJob = scope.launch {
            while (true) {
                delay(LISTEN_POLL_MS)
                if (current?.uri != song.uri) return@launch
                val duration = durationMs()
                val needed = if (duration > 0) minOf(threshold, duration / 2) else threshold
                if (positionMs() - startPositionMs >= needed) {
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

    // ---------- Media items ----------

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
                player.currentMediaItemIndex,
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
        private const val LISTEN_POLL_MS = 2_000L
        private const val VOLUME_TICK_MS = 100L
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
