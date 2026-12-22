package com.example.trailmix.screen

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.example.trailmix.data.Song

// ---------- Text helpers ----------

private fun String?.cleanTag(): String? =
    this?.trim()?.takeIf {
        it.isNotEmpty() && !it.equals("<unknown>", ignoreCase = true)
    }

/** The song's album, or null if it is blank / unknown. */
fun albumOf(song: Song): String? = song.album.cleanTag()

/** The song's artist, or null if it is blank / unknown. */
fun artistOf(song: Song): String? = song.artist.cleanTag()

fun displayArtist(song: Song): String = artistOf(song) ?: "Not Specified"

// ---------- Grouping ----------

enum class CollectionTab(val label: String) {
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

/**
 * Songs grouped by album or artist. [key] is the raw tag value, or null for
 * the "Unknown" group.
 */
data class SongGroup(
    val key: String?,
    val name: String,
    val subtitle: String,
    val songs: List<Song>
)

fun groupSongs(songs: List<Song>, tab: CollectionTab): List<SongGroup> {
    val keyOf: (Song) -> String? = when (tab) {
        CollectionTab.ALBUMS -> ::albumOf
        CollectionTab.ARTISTS -> ::artistOf
        CollectionTab.SONGS, CollectionTab.PLAYLISTS -> return emptyList()
    }

    return songs
        .groupBy { keyOf(it)?.lowercase() }
        .map { (_, groupSongs) ->
            val key = keyOf(groupSongs.first())
            val count = "${groupSongs.size} song${if (groupSongs.size == 1) "" else "s"}"

            val subtitle = when (tab) {
                CollectionTab.ALBUMS -> {
                    val artists = groupSongs.mapNotNull(::artistOf).distinct()
                    val by = when (artists.size) {
                        0 -> null
                        1 -> artists.first()
                        else -> "Various Artists"
                    }
                    listOfNotNull(by, count).joinToString(" · ")
                }

                else -> {
                    val albums = groupSongs.mapNotNull(::albumOf).distinct().size
                    if (albums > 0) "$count · $albums album${if (albums == 1) "" else "s"}"
                    else count
                }
            }

            SongGroup(
                key = key,
                name = key ?: if (tab == CollectionTab.ALBUMS) "Unknown Album" else "Unknown Artist",
                subtitle = subtitle,
                songs = groupSongs.sortedBy { it.title.lowercase() }
            )
        }
        // Named groups alphabetically, "Unknown" last.
        .sortedWith(compareBy<SongGroup> { it.key == null }.thenBy { it.name.lowercase() })
}

// ---------- Headers ----------

@Composable
fun ScreenTitle(
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 30.sp,
                fontWeight = FontWeight.Bold
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun SectionHeader(
    title: String,
    count: Int? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(
            start = 20.dp,
            end = 20.dp,
            top = 12.dp,
            bottom = 6.dp
        ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title.uppercase(),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp,
            color = MaterialTheme.colorScheme.primary
        )

        if (count != null) {
            Text(
                text = count.toString(),
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(horizontal = 8.dp, vertical = 1.dp)
            )
        }
    }
}

// ---------- Pills ----------

@Composable
fun CollectionPills(
    selected: CollectionTab,
    onSelect: (CollectionTab) -> Unit,
    modifier: Modifier = Modifier,
    tabs: List<CollectionTab> = CollectionTab.entries
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tabs.forEach { tab ->
            val isSelected = tab == selected

            val background by animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant,
                label = "pillBg"
            )
            val content by animateColorAsState(
                if (isSelected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                label = "pillFg"
            )

            Text(
                text = tab.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = content,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(background)
                    .clickable { onSelect(tab) }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }
}

// ---------- Controls ----------

/** Round select toggle used instead of a stock checkbox. */
@Composable
fun SelectToggle(
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val fill by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "toggleFill"
    )
    val ring by animateColorAsState(
        if (checked) MaterialTheme.colorScheme.primary
        else MaterialTheme.colorScheme.outline,
        label = "toggleRing"
    )

    Box(
        modifier = modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.5.dp, ring, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

/** Flat filled text field with a small caption label. */
@Composable
fun EditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }

    val borderColor by animateColorAsState(
        if (focused) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "fieldBorder"
    )

    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp, bottom = 4.dp)
        )

        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.5.dp, borderColor, RoundedCornerShape(10.dp))
                .onFocusChanged { focused = it.isFocused }
                .padding(horizontal = 12.dp, vertical = 11.dp)
        )
    }
}

// ---------- Modal ----------

/**
 * Dimmed scrim plus a compact centered card. Shows while [value] is non-null;
 * the last value is kept during the exit animation. Scrim tap and Back dismiss.
 *
 * Rendered in its own full-screen dialog window so the scrim also covers the
 * mini player and navigation bar, which live outside the screen content.
 */
@Composable
fun <T : Any> ModalOverlay(
    value: T?,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(T) -> Unit
) {
    val visibility = remember { MutableTransitionState(false) }
    visibility.targetState = value != null

    var last by remember { mutableStateOf<T?>(null) }
    value?.let { last = it }

    // Keep the window up until the exit animation has finished.
    val showWindow = visibility.currentState || visibility.targetState
    if (!showWindow) return
    val current = last ?: return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        // We draw our own animated scrim; turn off the window's default dim.
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect {
            window?.setDimAmount(0f)
            window?.setWindowAnimations(0)
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss
                        )
                )
            }

            AnimatedVisibility(
                visibleState = visibility,
                enter = fadeIn() + scaleIn(initialScale = 0.92f),
                exit = fadeOut() + scaleOut(targetScale = 0.92f)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 12.dp,
                    modifier = Modifier
                        .widthIn(max = 340.dp)
                        .fillMaxWidth(0.84f)
                        .imePadding()
                        // Swallow taps so they don't reach the scrim.
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { }
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp)
                    ) {
                        content(current)
                    }
                }
            }
        }
    }
}

/** Small uppercase label used at the top of modal cards. */
@Composable
fun ModalEyebrow(text: String) {
    Text(
        text = text.uppercase(),
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.4.sp,
        color = MaterialTheme.colorScheme.primary
    )
}

// ---------- Song picker ----------

/** Scrollable list of songs with round toggles, used in modal sheets. */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun SongPicker(
    songs: List<Song>,
    chosen: Set<String>,
    onToggle: (uri: String) -> Unit,
    subtitleOf: (Song) -> String,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp)
    ) {
        items(
            items = songs,
            key = { it.uri }
        ) { song ->
            val isChosen = song.uri in chosen

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggle(song.uri) }
                    .padding(vertical = 5.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SongThumbnail(
                    song = song,
                    size = 36.dp,
                    cornerRadius = 5.dp
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp)
                ) {
                    Text(
                        text = song.title,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitleOf(song),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SelectToggle(
                    checked = isChosen,
                    onClick = { onToggle(song.uri) }
                )
            }
        }
    }
}

/** Cancel + confirm buttons at the bottom of a modal sheet. */
@Composable
fun ModalActions(
    confirmLabel: String,
    confirmEnabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    leading: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(modifier = Modifier.weight(1f))
        }

        TextButton(
            onClick = onCancel,
            shape = CircleShape
        ) {
            Text(
                text = "Cancel",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Medium
            )
        }

        Button(
            onClick = onConfirm,
            enabled = confirmEnabled,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 22.dp),
            modifier = Modifier
                .padding(start = 6.dp)
                .height(38.dp)
        ) {
            Text(
                text = confirmLabel,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}
