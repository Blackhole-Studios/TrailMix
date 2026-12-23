package com.example.trailmix.screen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.ui.platform.LocalContext
import com.example.trailmix.settings.AppSettings
import com.example.trailmix.settings.PlayerColor
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.PlaylistWithSongs
import com.example.trailmix.data.Song
import com.example.trailmix.playback.LocalPlayback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Background behind white text when a song has no artwork to sample. */
@Composable
internal fun fallbackPlayerColor(): Color =
    lerp(MaterialTheme.colorScheme.primary, Color(0xFF161616), 0.62f)

/**
 * Full-screen now playing page: big artwork, a seek slider and the
 * controls, on a gradient taken from the artwork like the mini player.
 * Back, the down arrow, or dragging the page down closes it.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun NowPlayingScreen(
    inPlaylist: Boolean,
    onAddToPlaylist: (Song) -> Unit,
    onClose: () -> Unit
) {
    val playback = LocalPlayback.current
    val song = playback.current ?: return

    BackHandler(onBack = onClose)

    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    val artSize = (screenWidth - 48.dp).coerceAtMost(420.dp)
    val artPx = with(LocalDensity.current) { artSize.roundToPx() }
    val artwork = rememberArtwork(song, artPx)

    // Same small size the mini player samples, so colors match exactly.
    val smallPx = with(LocalDensity.current) { 44.dp.roundToPx() }
    val smallArt = rememberArtwork(song, smallPx)
    val useArtwork = AppSettings.get(LocalContext.current).player == PlayerColor.ARTWORK
    val sampled = remember(smallArt, useArtwork) { smallArt?.takeIf { useArtwork }?.let(::barColorFrom) }
    var sleepPicker by remember { mutableStateOf(false) }
    val top by animateColorAsState(
        targetValue = sampled ?: fallbackPlayerColor(),
        animationSpec = tween(450),
        label = "nowPlayingColor"
    )

    // Drag down to dismiss.
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    val closeDistance = with(LocalDensity.current) { 140.dp.toPx() }
    val dragState = rememberDraggableState { delta ->
        scope.launch { offset.snapTo((offset.value + delta).coerceAtLeast(0f)) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .offset { IntOffset(0, offset.value.roundToInt()) }
            .background(
                Brush.verticalGradient(
                    0f to lerp(top, Color.White, 0.06f),
                    0.55f to lerp(top, Color.Black, 0.45f),
                    1f to Color(0xFF0E0E0E)
                )
            )
            // Swallow taps so nothing underneath reacts.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { }
            .draggable(
                state = dragState,
                orientation = Orientation.Vertical,
                onDragStopped = { velocity ->
                    if (offset.value > closeDistance || velocity > 2500f) {
                        onClose()
                    } else {
                        offset.animateTo(0f)
                    }
                }
            )
            .systemBarsPadding()
            .padding(horizontal = 24.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier.offset(x = (-12).dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = "Close player",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }

            Text(
                text = "Now playing",
                color = Color.White.copy(alpha = 0.85f),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier.weight(1f)
            )

            // Sleep timer; tinted while one is set.
            val sleeping = playback.sleepEndsAt != null || playback.sleepAfterSong
            IconButton(
                onClick = { sleepPicker = true },
                modifier = Modifier.offset(x = 12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = "Sleep timer",
                    tint = if (sleeping) MaterialTheme.colorScheme.primary else Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Artwork
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(artSize)
                .shadow(24.dp, RoundedCornerShape(12.dp))
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            val image = artwork
            if (image != null) {
                Image(
                    bitmap = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(artSize * 0.4f)
                )
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        // Title, artist and the add button
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = displayArtist(song),
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }

            AddToPlaylistButton(
                inPlaylist = inPlaylist,
                onClick = { onAddToPlaylist(song) },
                size = 30.dp,
                modifier = Modifier.offset(x = 10.dp)
            )
        }

        SeekBar(modifier = Modifier.padding(top = 16.dp))

        // Controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp, bottom = 40.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = playback::previous,
                modifier = Modifier.size(64.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = playback::togglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playback.isPlaying) "Pause" else "Play",
                    tint = Color(0xFF111111),
                    modifier = Modifier.size(40.dp)
                )
            }

            IconButton(
                onClick = playback::next,
                modifier = Modifier.size(64.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(44.dp)
                )
            }
        }
    }

    SleepTimerModal(visible = sleepPicker, onDismiss = { sleepPicker = false })
}

/** Sleep timer choices; shared by the full player and Settings. */
@Composable
fun SleepTimerModal(visible: Boolean, onDismiss: () -> Unit) {
    val playback = LocalPlayback.current
    ModalOverlay(value = if (visible) Unit else null, onDismiss = onDismiss) {
        ModalEyebrow("Sleep timer")
        Text(
            text = sleepTimerStatus(playback.sleepEndsAt, playback.sleepAfterSong),
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 8.dp)
        )
        SLEEP_MINUTES.forEach { minutes ->
            SleepOption("$minutes minutes") { playback.setSleepTimer(minutes); onDismiss() }
        }
        SleepOption("End of this song") { playback.sleepAtEndOfSong(); onDismiss() }
        if (playback.sleepEndsAt != null || playback.sleepAfterSong) {
            SleepOption("Turn off timer", color = MaterialTheme.colorScheme.error) {
                playback.cancelSleepTimer(); onDismiss()
            }
        }
    }
}

internal val SLEEP_MINUTES = listOf(15, 30, 45, 60)

/** "Pauses in 12 min", or a hint when no timer is set. */
@Composable
internal fun sleepTimerStatus(endsAt: Long?, afterSong: Boolean): String {
    if (afterSong) return "Stops when this song ends."
    if (endsAt == null) return "Pauses the music after a while."
    val now by produceState(System.currentTimeMillis(), endsAt) {
        while (true) { value = System.currentTimeMillis(); delay(1000) }
    }
    val minutes = ((endsAt - now) / 60_000L).coerceAtLeast(0) + 1
    return "Pauses in $minutes min."
}

@Composable
private fun SleepOption(label: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Text(
        text = label,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = color,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 4.dp)
    )
}

/** Slider over the song with elapsed and total time; seeks on release. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekBar(modifier: Modifier = Modifier) {
    val playback = LocalPlayback.current
    val song = playback.current ?: return

    var position by remember(song.uri) { mutableLongStateOf(playback.positionMs()) }
    var duration by remember(song.uri) { mutableLongStateOf(playback.durationMs()) }

    // While dragging, the thumb follows the finger instead of the player.
    var dragging by remember(song.uri) { mutableStateOf<Float?>(null) }

    LaunchedEffect(song.uri, playback.isPlaying) {
        while (true) {
            position = playback.positionMs()
            duration = playback.durationMs()
            delay(if (playback.isPlaying) 200 else 600)
        }
    }

    val fraction = dragging
        ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f

    Column(modifier = modifier.fillMaxWidth()) {
        Slider(
            value = fraction,
            onValueChange = { dragging = it },
            onValueChangeFinished = {
                dragging?.let { playback.seekTo((it * duration).toLong()) }
                position = ((dragging ?: 0f) * duration).toLong()
                dragging = null
            },
            enabled = duration > 0,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                disabledThumbColor = Color.White.copy(alpha = 0.5f),
                disabledInactiveTrackColor = Color.White.copy(alpha = 0.25f)
            ),
            thumb = {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            },
            track = { state ->
                SliderDefaults.Track(
                    sliderState = state,
                    colors = SliderDefaults.colors(
                        activeTrackColor = Color.White,
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        disabledActiveTrackColor = Color.White.copy(alpha = 0.5f),
                        disabledInactiveTrackColor = Color.White.copy(alpha = 0.25f)
                    ),
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp,
                    modifier = Modifier.height(4.dp)
                )
            }
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = formatTime((fraction * duration).toLong()),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = formatTime(duration),
                color = Color.White.copy(alpha = 0.7f),
                fontSize = 12.sp
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

/** Circle with a plus; a filled check circle once the song is in a playlist. */
@Composable
fun AddToPlaylistButton(
    inPlaylist: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: androidx.compose.ui.unit.Dp = 24.dp
) {
    IconButton(onClick = onClick, modifier = modifier) {
        Icon(
            imageVector = if (inPlaylist) Icons.Rounded.CheckCircle else Icons.Rounded.AddCircleOutline,
            contentDescription = if (inPlaylist) "Change playlists" else "Add to playlist",
            tint = if (inPlaylist) MaterialTheme.colorScheme.primary else Color.White,
            modifier = Modifier
                .size(size)
                // White behind the check so it reads on any color.
                .then(
                    if (inPlaylist) Modifier.background(Color.White, CircleShape).padding(1.dp)
                    else Modifier
                )
        )
    }
}

/**
 * Picker for which playlists [song] is in. Each playlist has a round
 * toggle, already filled where the song is a member; Done saves.
 * A new playlist can be made here, with the song already in it.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun AddToPlaylistModal(
    song: Song?,
    libraryManager: LibraryManager,
    onDismiss: () -> Unit
) {
    ModalOverlay(value = song, onDismiss = onDismiss) { target ->
        val scope = rememberCoroutineScope()

        var playlists by remember(target.uri) { mutableStateOf<List<PlaylistWithSongs>?>(null) }
        var chosen by remember(target.uri) { mutableStateOf<Set<Long>>(emptySet()) }
        var newName by remember(target.uri) { mutableStateOf<String?>(null) }

        LaunchedEffect(target.uri) {
            playlists = libraryManager.getPlaylists()
            chosen = libraryManager.playlistIdsWith(target.uri)
        }

        ModalEyebrow("Add to playlist")

        Row(
            modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SongThumbnail(song = target, size = 40.dp, cornerRadius = 6.dp)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 10.dp)
            ) {
                Text(
                    text = target.title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = displayArtist(target),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val list = playlists
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 280.dp)
        ) {
            if (list != null) {
                items(list, key = { it.playlist.id }) { item ->
                    val id = item.playlist.id
                    val isChosen = id in chosen
                    val toggle = { chosen = if (isChosen) chosen - id else chosen + id }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = toggle)
                            .padding(vertical = 6.dp, horizontal = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GroupArt(
                            song = item.songs.firstOrNull(),
                            size = 40.dp,
                            cornerRadius = 6.dp
                        )
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 10.dp)
                        ) {
                            Text(
                                text = item.playlist.name,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${item.songs.size} song" + if (item.songs.size == 1) "" else "s",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        SelectToggle(checked = isChosen, onClick = toggle)
                    }
                }

                if (list.isEmpty() && newName == null) {
                    item {
                        Text(
                            text = "No playlists yet.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    }
                }
            }
        }

        // New playlist: a button that opens a name field.
        val name = newName
        if (name == null) {
            TextButton(
                onClick = { newName = "" },
                shape = CircleShape,
                modifier = Modifier.padding(top = 4.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("New playlist", modifier = Modifier.padding(start = 6.dp))
            }
        } else {
            Row(
                modifier = Modifier.padding(top = 8.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                EditField(
                    label = "New playlist",
                    value = name,
                    onValueChange = { newName = it },
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        val trimmed = name.trim()
                        scope.launch {
                            // Created empty; the song goes in on Done like the others.
                            val id = libraryManager.savePlaylist(null, trimmed, emptyList())
                            playlists = libraryManager.getPlaylists()
                            chosen = chosen + id
                            newName = null
                        }
                    },
                    enabled = name.isNotBlank(),
                    shape = CircleShape,
                    modifier = Modifier.padding(start = 6.dp)
                ) {
                    Text("Create", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        ModalActions(
            confirmLabel = "Done",
            confirmEnabled = playlists != null,
            onCancel = onDismiss,
            onConfirm = {
                scope.launch {
                    libraryManager.setPlaylistsFor(target.uri, chosen)
                    onDismiss()
                }
            }
        )
    }
}
