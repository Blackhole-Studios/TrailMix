package com.example.trailmix.screen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.Song
import com.example.trailmix.playback.LocalPlayback

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun LibraryScreen(
    libraryManager: LibraryManager
) {
    var songs by remember {
        mutableStateOf<List<Song>>(emptyList())
    }

    var loading by remember {
        mutableStateOf(true)
    }

    val playback = LocalPlayback.current

    var tab by rememberSaveable {
        mutableStateOf(CollectionTab.SONGS)
    }

    // Album or artist currently opened (by group name).
    var openGroupName by remember(tab) {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(Unit) {
        songs = libraryManager
            .getLibrary()
            .filter { it.show }
        loading = false
    }

    val groups = remember(songs, tab) { groupSongs(songs, tab) }
    val openGroup = groups.firstOrNull { it.name == openGroupName }

    BackHandler(enabled = openGroup != null) {
        openGroupName = null
    }

    Column(
        modifier = Modifier.fillMaxSize()
    ) {

        if (openGroup != null) {
            GroupDetail(
                group = openGroup,
                circular = tab == CollectionTab.ARTISTS,
                onBack = { openGroupName = null },
                onPlay = { song -> playback.play(song, songs) }
            )
            return@Column
        }

        ScreenTitle(title = "Library")

        CollectionPills(
            selected = tab,
            onSelect = { tab = it }
        )

        if (!loading && songs.isEmpty()) {
            Text(
                text = "No songs in your library yet.\nAdd some from the Database tab.",
                fontSize = 15.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp)
            )
            return@Column
        }

        when (tab) {
            CollectionTab.SONGS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)
                ) {
                    items(
                        items = songs,
                        key = { it.uri }
                    ) { song ->
                        LibrarySongRow(
                            song = song,
                            onPlay = { playback.play(song, songs) }
                        )
                    }
                }
            }

            CollectionTab.ALBUMS -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    items(
                        items = groups,
                        key = { it.name }
                    ) { group ->
                        AlbumTile(
                            group = group,
                            onClick = { openGroupName = group.name }
                        )
                    }
                }
            }

            CollectionTab.ARTISTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)
                ) {
                    items(
                        items = groups,
                        key = { it.name }
                    ) { group ->
                        GroupRow(
                            group = group,
                            circular = true,
                            onClick = { openGroupName = group.name }
                        )
                    }
                }
            }
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun LibrarySongRow(
    song: Song,
    onPlay: () -> Unit
) {
    val playing = LocalPlayback.current.current?.uri == song.uri

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (song.missing) Modifier else Modifier.clickable(onClick = onPlay))
            .alpha(if (song.missing) 0.4f else 1f)
            .padding(
                horizontal = 20.dp,
                vertical = 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        SongThumbnail(
            song = song,
            size = 46.dp
        )

        Column(
            modifier = Modifier.padding(start = 12.dp)
        ) {

            Text(
                text = song.title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = if (playing) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = displayArtist(song) +
                        if (song.missing) " · Missing from device" else "",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun AlbumTile(
    group: SongGroup,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            SongThumbnail(
                song = group.songs.first(),
                size = maxWidth,
                cornerRadius = 10.dp
            )
        }

        Text(
            text = group.name,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 8.dp)
        )

        Text(
            text = group.subtitle,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun GroupRow(
    group: SongGroup,
    circular: Boolean,
    onClick: (() -> Unit)?,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SongThumbnail(
            song = group.songs.first(),
            size = 52.dp,
            cornerRadius = if (circular) 26.dp else 6.dp
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 12.dp)
        ) {
            Text(
                text = group.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = group.subtitle,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        trailing?.invoke()
    }
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun GroupDetail(
    group: SongGroup,
    circular: Boolean,
    onBack: () -> Unit,
    onPlay: (Song) -> Unit
) {
    IconButton(
        onClick = onBack,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp)
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "Back"
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                SongThumbnail(
                    song = group.songs.first(),
                    size = 168.dp,
                    cornerRadius = if (circular) 84.dp else 12.dp
                )
                Text(
                    text = group.name,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 14.dp, start = 24.dp, end = 24.dp)
                )
                Text(
                    text = group.subtitle,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }

        items(
            items = group.songs,
            key = { it.uri }
        ) { song ->
            LibrarySongRow(
                song = song,
                onPlay = { onPlay(song) }
            )
        }
    }
}
