package com.example.trailmix.screen

import androidx.compose.ui.platform.LocalContext
import com.example.trailmix.settings.AppSettings
import com.example.trailmix.settings.SongSort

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
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import com.example.trailmix.data.PlaylistWithSongs
import kotlinx.coroutines.launch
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

/** Songs tab order from Settings > Library. */
private suspend fun sortSongs(
    songs: List<Song>,
    sort: SongSort,
    stats: suspend () -> Map<String, com.example.trailmix.data.PlayStat>
): List<Song> = when (sort) {
    SongSort.TITLE -> songs.sortedBy { it.title.lowercase() }
    SongSort.ARTIST -> songs.sortedWith(
        compareBy<Song> { displayArtist(it).lowercase() }.thenBy { it.title.lowercase() }
    )
    // Database ids grow as songs are added.
    SongSort.RECENT -> songs.sortedByDescending { it.id }
    SongSort.MOST_PLAYED -> {
        val counts = stats()
        songs.sortedWith(
            compareByDescending<Song> { counts[it.uri]?.count ?: 0 }.thenBy { it.title.lowercase() }
        )
    }
}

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
    val settings = AppSettings.get(LocalContext.current)

    var tab by rememberSaveable {
        mutableStateOf(
            CollectionTab.entries.firstOrNull { it.name == settings.defaultTab } ?: CollectionTab.SONGS
        )
    }

    // Album or artist currently opened (by group name).
    var openGroupName by remember(tab) {
        mutableStateOf<String?>(null)
    }

    var playlists by remember {
        mutableStateOf<List<PlaylistWithSongs>>(emptyList())
    }

    var openPlaylistId by remember(tab) {
        mutableStateOf<Long?>(null)
    }

    var playlistEdit by remember {
        mutableStateOf<PlaylistEdit?>(null)
    }

    val scope = rememberCoroutineScope()

    LaunchedEffect(libraryManager.libraryVersion, settings.sort) {
        val library = libraryManager
            .getLibrary()
            .filter { it.show }
        songs = sortSongs(library, settings.sort) { libraryManager.getPlayStats() }
        playlists = libraryManager.getPlaylists()
        loading = false
    }

    // Picks up playlist changes made elsewhere, e.g. from the player.
    LaunchedEffect(libraryManager.playlistsVersion) {
        playlists = libraryManager.getPlaylists()
    }

    val groups = remember(songs, tab) { groupSongs(songs, tab) }
    val openGroup = groups.firstOrNull { it.name == openGroupName }
    val openPlaylist = playlists.firstOrNull { it.playlist.id == openPlaylistId }

    BackHandler(enabled = openGroup != null || openPlaylist != null) {
        openGroupName = null
        openPlaylistId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {

    Column(
        modifier = Modifier.fillMaxSize()
    ) {

        if (openGroup != null) {
            GroupDetail(
                group = openGroup,
                circular = tab == CollectionTab.ARTISTS,
                onBack = { openGroupName = null },
                onPlay = { song -> playback.play(song, songs, inOrder = openGroup.songs) }
            )
            return@Column
        }

        if (openPlaylist != null) {
            GroupDetail(
                group = openPlaylist.asGroup(),
                circular = false,
                onBack = { openPlaylistId = null },
                onPlay = { song -> playback.play(song, openPlaylist.songs) },
                emptyText = "This playlist is empty. Tap the pencil to add songs.",
                actions = {
                    IconButton(onClick = { playlistEdit = PlaylistEdit(openPlaylist) }) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit playlist"
                        )
                    }
                }
            )
            return@Column
        }

        ScreenTitle(
            title = "Library",
            trailing = if (tab == CollectionTab.PLAYLISTS && songs.isNotEmpty()) {
                {
                    FilledIconButton(
                        onClick = { playlistEdit = PlaylistEdit(existing = null) },
                        shape = CircleShape,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New playlist"
                        )
                    }
                }
            } else {
                null
            }
        )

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

            CollectionTab.PLAYLISTS -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp)
                ) {
                    if (playlists.isEmpty()) {
                        item {
                            Text(
                                text = "No playlists yet. Tap + to make one.",
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = 20.dp,
                                    vertical = 6.dp
                                )
                            )
                        }
                    }

                    items(
                        items = playlists,
                        key = { it.playlist.id }
                    ) { playlist ->
                        GroupRow(
                            group = playlist.asGroup(),
                            circular = false,
                            onClick = { openPlaylistId = playlist.playlist.id }
                        )
                    }
                }
            }
        }
    }

    ModalOverlay(
        value = playlistEdit,
        onDismiss = { playlistEdit = null }
    ) { edit ->
        PlaylistEditContent(
            edit = edit,
            librarySongs = songs,
            onCancel = { playlistEdit = null },
            onSave = { name, uris ->
                playlistEdit = null
                scope.launch {
                    val id = libraryManager.savePlaylist(
                        edit.existing?.playlist?.id, name, uris
                    )
                    playlists = libraryManager.getPlaylists()
                    // Land on the new playlist after creating it.
                    if (edit.existing == null) openPlaylistId = id
                }
            },
            onDelete = {
                playlistEdit = null
                openPlaylistId = null
                scope.launch {
                    edit.existing?.let { libraryManager.deletePlaylist(it.playlist.id) }
                    playlists = libraryManager.getPlaylists()
                }
            }
        )
    }

    }
}

/** A playlist being created ([existing] null) or edited. */
private data class PlaylistEdit(val existing: PlaylistWithSongs?)

internal fun PlaylistWithSongs.asGroup() = SongGroup(
    key = playlist.id.toString(),
    name = playlist.name,
    subtitle = "${songs.size} song${if (songs.size == 1) "" else "s"}",
    songs = songs
)

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun ColumnScope.PlaylistEditContent(
    edit: PlaylistEdit,
    librarySongs: List<Song>,
    onCancel: () -> Unit,
    onSave: (name: String, songUris: List<String>) -> Unit,
    onDelete: () -> Unit
) {
    val creating = edit.existing == null

    var name by remember(edit) {
        mutableStateOf(edit.existing?.playlist?.name ?: "")
    }

    // Insertion-ordered: existing songs keep their order, new picks append.
    var chosen by remember(edit) {
        mutableStateOf(edit.existing?.songs?.map { it.uri }?.toSet() ?: emptySet())
    }

    var confirmDelete by remember(edit) {
        mutableStateOf(false)
    }

    // Songs already in the playlist first (in playlist order), then the rest.
    val ordered = remember(edit) {
        val inPlaylist = edit.existing?.songs.orEmpty()
        val inUris = inPlaylist.map { it.uri }.toSet()
        inPlaylist + librarySongs
            .filter { it.uri !in inUris }
            .sortedBy { it.title.lowercase() }
    }

    ModalEyebrow(if (creating) "New playlist" else "Edit playlist")

    EditField(
        label = "Playlist name",
        value = name,
        onValueChange = { name = it },
        modifier = Modifier.padding(top = 12.dp)
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp, bottom = 6.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Songs",
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${chosen.size} selected",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary
        )
    }

    SongPicker(
        songs = ordered,
        chosen = chosen,
        onToggle = { uri ->
            chosen = if (uri in chosen) chosen - uri else chosen + uri
        },
        subtitleOf = ::displayArtist
    )

    ModalActions(
        confirmLabel = if (creating) "Create" else "Save",
        confirmEnabled = name.isNotBlank(),
        onCancel = onCancel,
        onConfirm = { onSave(name.trim(), chosen.toList()) },
        leading = if (creating) null else {
            {
                TextButton(
                    onClick = {
                        if (confirmDelete) onDelete() else confirmDelete = true
                    },
                    shape = CircleShape
                ) {
                    Text(
                        text = if (confirmDelete) "Tap to confirm" else "Delete",
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    )
}


@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun LibrarySongRow(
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

        val showArt = AppSettings.get(LocalContext.current).listArtwork
        if (showArt) {
            SongThumbnail(
                song = song,
                size = 46.dp
            )
        }

        Column(
            modifier = Modifier.padding(start = if (showArt) 12.dp else 0.dp)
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
        GroupArt(
            song = group.songs.firstOrNull(),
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
internal fun GroupDetail(
    group: SongGroup,
    circular: Boolean,
    onBack: () -> Unit,
    onPlay: (Song) -> Unit,
    emptyText: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp, end = 6.dp, top = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Back"
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        actions?.invoke(this)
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
                GroupArt(
                    song = group.songs.firstOrNull(),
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

        if (group.songs.isEmpty() && emptyText != null) {
            item {
                Text(
                    text = emptyText,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 12.dp)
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

/** Artwork for an album/artist/playlist: its first song's art, or a playlist tile when empty. */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun GroupArt(
    song: Song?,
    size: Dp,
    cornerRadius: Dp
) {
    if (song != null) {
        SongThumbnail(song = song, size = size, cornerRadius = cornerRadius)
        return
    }

    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.QueueMusic,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(size * 0.45f)
        )
    }
}
