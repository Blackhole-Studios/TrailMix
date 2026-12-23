package com.example.trailmix.screen

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.PlaylistWithSongs
import com.example.trailmix.data.Song
import com.example.trailmix.playback.LocalPlayback

/** What a tapped album / artist / playlist result opened. */
private sealed interface SearchOpen {
    data class Album(val name: String) : SearchOpen
    data class Artist(val name: String) : SearchOpen
    data class PlaylistOpen(val id: Long) : SearchOpen
}

private const val SONG_PREVIEW = 5
private const val SONG_LIMIT = 100
private const val GROUP_LIMIT = 8

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun SearchScreen(
    libraryManager: LibraryManager
) {
    var songs by remember { mutableStateOf<List<Song>>(emptyList()) }
    var playlists by remember { mutableStateOf<List<PlaylistWithSongs>>(emptyList()) }
    var query by rememberSaveable { mutableStateOf("") }
    var open by remember { mutableStateOf<SearchOpen?>(null) }
    var showAllSongs by remember(query) { mutableStateOf(false) }

    val playback = LocalPlayback.current
    val focusManager = LocalFocusManager.current
    val context = LocalContext.current

    var recents by remember { mutableStateOf(SearchHistory.load(context)) }

    // True once what was typed has been "used": a result opened or the query saved.
    var querySaved by remember(query) { mutableStateOf(false) }

    fun saveRecent(entry: RecentSearch) {
        recents = SearchHistory.add(context, entry)
        querySaved = true
    }

    fun saveQuery() {
        if (query.isNotBlank()) saveRecent(RecentSearch(RecentSearch.Type.QUERY, query.trim()))
    }

    // Leaving Search with something typed but nothing opened keeps the text.
    val latestQuery by rememberUpdatedState(query)
    val latestSaved by rememberUpdatedState(querySaved)
    DisposableEffect(Unit) {
        onDispose {
            if (latestQuery.isNotBlank() && !latestSaved) {
                SearchHistory.add(context, RecentSearch(RecentSearch.Type.QUERY, latestQuery.trim()))
            }
        }
    }

    LaunchedEffect(libraryManager.libraryVersion, libraryManager.playlistsVersion) {
        songs = libraryManager.getLibrary().filter { it.show }
        playlists = libraryManager.getPlaylists()
    }

    val albums = remember(songs) { groupSongs(songs, CollectionTab.ALBUMS) }
    val artists = remember(songs) { groupSongs(songs, CollectionTab.ARTISTS) }

    val terms = remember(query) {
        query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    }

    // Every word must appear somewhere in the item's searchable text.
    fun matches(vararg fields: String?): Boolean {
        if (terms.isEmpty()) return false
        val text = fields.filterNotNull().joinToString(" ").lowercase()
        return terms.all { it in text }
    }

    val songHits = remember(terms, songs) {
        songs.filter { matches(it.title, artistOf(it), albumOf(it)) }
    }
    val albumHits = remember(terms, albums) {
        albums.filter { group ->
            matches(group.name, group.songs.firstNotNullOfOrNull(::artistOf))
        }
    }
    val artistHits = remember(terms, artists) {
        artists.filter { matches(it.name) }
    }
    val playlistHits = remember(terms, playlists) {
        playlists.filter { matches(it.playlist.name) }
    }

    // ---------- Opened album / artist / playlist ----------

    val openGroup: SongGroup? = when (val o = open) {
        is SearchOpen.Album -> albums.firstOrNull { it.name == o.name }
        is SearchOpen.Artist -> artists.firstOrNull { it.name == o.name }
        is SearchOpen.PlaylistOpen ->
            playlists.firstOrNull { it.playlist.id == o.id }?.asGroup()
        null -> null
    }

    BackHandler(enabled = openGroup != null) { open = null }

    if (openGroup != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            GroupDetail(
                group = openGroup,
                circular = open is SearchOpen.Artist,
                onBack = { open = null },
                onPlay = { song ->
                    // Albums/artists/playlists shuffle within themselves.
                    playback.play(song, openGroup.songs)
                },
                emptyText = "This playlist is empty."
            )
        }
        return
    }

    // ---------- Search ----------

    Column(modifier = Modifier.fillMaxSize()) {

        ScreenTitle(title = "Search")

        SearchField(
            query = query,
            onQueryChange = { query = it },
            onDone = {
                saveQuery()
                focusManager.clearFocus()
            }
        )

        if (terms.isEmpty()) {
            RecentSearches(
                recents = recents,
                songs = songs,
                artists = artists,
                albums = albums,
                playlists = playlists,
                onOpen = { entry ->
                    focusManager.clearFocus()
                    when (entry.type) {
                        RecentSearch.Type.SONG -> songs
                            .firstOrNull { it.uri == entry.value }
                            ?.let { playback.play(it, songs) }
                        RecentSearch.Type.ARTIST -> open = SearchOpen.Artist(entry.value)
                        RecentSearch.Type.ALBUM -> open = SearchOpen.Album(entry.value)
                        RecentSearch.Type.PLAYLIST ->
                            entry.value.toLongOrNull()?.let { open = SearchOpen.PlaylistOpen(it) }
                        RecentSearch.Type.QUERY -> query = entry.value
                    }
                    if (entry.type != RecentSearch.Type.QUERY) saveRecent(entry)
                },
                onRemove = { recents = SearchHistory.remove(context, it) },
                onClear = {
                    SearchHistory.clear(context)
                    recents = emptyList()
                }
            )
            return@Column
        }

        val nothing = songHits.isEmpty() && albumHits.isEmpty() &&
            artistHits.isEmpty() && playlistHits.isEmpty()

        if (nothing) {
            Text(
                text = "Nothing matches \"${query.trim()}\".",
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(32.dp)
            )
            return@Column
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (songHits.isNotEmpty()) {
                item(key = "h-songs") { SectionHeader("Songs", songHits.size) }
                val shown = if (showAllSongs) SONG_LIMIT else SONG_PREVIEW
                items(songHits.take(shown), key = { "s-" + it.uri }) { song ->
                    LibrarySongRow(
                        song = song,
                        onPlay = {
                            focusManager.clearFocus()
                            saveRecent(RecentSearch(RecentSearch.Type.SONG, song.uri))
                            playback.play(song, songs)
                        }
                    )
                }
                if (songHits.size > SONG_PREVIEW) {
                    item(key = "more-songs") {
                        TextButton(
                            onClick = { showAllSongs = !showAllSongs },
                            modifier = Modifier.padding(start = 8.dp)
                        ) {
                            Text(
                                text = if (showAllSongs) "Show less"
                                else "See all ${songHits.size} songs",
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }

            if (artistHits.isNotEmpty()) {
                item(key = "h-artists") { SectionHeader("Artists", artistHits.size) }
                items(artistHits.take(GROUP_LIMIT), key = { "ar-" + it.name }) { group ->
                    GroupRow(
                        group = group,
                        circular = true,
                        onClick = {
                            focusManager.clearFocus()
                            saveRecent(RecentSearch(RecentSearch.Type.ARTIST, group.name))
                            open = SearchOpen.Artist(group.name)
                        }
                    )
                }
            }

            if (albumHits.isNotEmpty()) {
                item(key = "h-albums") { SectionHeader("Albums", albumHits.size) }
                items(albumHits.take(GROUP_LIMIT), key = { "al-" + it.name }) { group ->
                    GroupRow(
                        group = group,
                        circular = false,
                        onClick = {
                            focusManager.clearFocus()
                            saveRecent(RecentSearch(RecentSearch.Type.ALBUM, group.name))
                            open = SearchOpen.Album(group.name)
                        }
                    )
                }
            }

            if (playlistHits.isNotEmpty()) {
                item(key = "h-playlists") { SectionHeader("Playlists", playlistHits.size) }
                items(playlistHits.take(GROUP_LIMIT), key = { "pl-" + it.playlist.id }) { playlist ->
                    GroupRow(
                        group = playlist.asGroup(),
                        circular = false,
                        onClick = {
                            focusManager.clearFocus()
                            saveRecent(
                                RecentSearch(RecentSearch.Type.PLAYLIST, playlist.playlist.id.toString())
                            )
                            open = SearchOpen.PlaylistOpen(playlist.playlist.id)
                        }
                    )
                }
            }
        }
    }
}

/** Recent searches shown before anything is typed. */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun RecentSearches(
    recents: List<RecentSearch>,
    songs: List<Song>,
    artists: List<SongGroup>,
    albums: List<SongGroup>,
    playlists: List<PlaylistWithSongs>,
    onOpen: (RecentSearch) -> Unit,
    onRemove: (RecentSearch) -> Unit,
    onClear: () -> Unit
) {
    // Items whose song/artist/album/playlist no longer exists are skipped.
    val shown = recents.filter { entry ->
        when (entry.type) {
            RecentSearch.Type.SONG -> songs.any { it.uri == entry.value }
            RecentSearch.Type.ARTIST -> artists.any { it.name == entry.value }
            RecentSearch.Type.ALBUM -> albums.any { it.name == entry.value }
            RecentSearch.Type.PLAYLIST -> playlists.any { it.playlist.id.toString() == entry.value }
            RecentSearch.Type.QUERY -> true
        }
    }

    if (shown.isEmpty()) {
        Text(
            text = "Find songs, albums, artists and playlists.",
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .padding(32.dp)
        )
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 16.dp)
    ) {
        item(key = "recent-header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 8.dp, top = 14.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Recent searches",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onClear) {
                    Text(
                        text = "Clear all",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        items(shown, key = { it.type.name + ":" + it.value }) { entry ->
            when (entry.type) {
                RecentSearch.Type.SONG -> {
                    val song = songs.first { it.uri == entry.value }
                    RecentRow(
                        title = song.title,
                        subtitle = listOfNotNull("Song", artistOf(song)).joinToString(" • "),
                        art = { SongThumbnail(song = song, size = 48.dp, cornerRadius = 6.dp) },
                        onClick = { onOpen(entry) },
                        onRemove = { onRemove(entry) }
                    )
                }

                RecentSearch.Type.ARTIST -> {
                    val group = artists.first { it.name == entry.value }
                    RecentRow(
                        title = group.name,
                        subtitle = "Artist",
                        art = { GroupArt(song = group.songs.firstOrNull(), size = 48.dp, cornerRadius = 24.dp) },
                        onClick = { onOpen(entry) },
                        onRemove = { onRemove(entry) }
                    )
                }

                RecentSearch.Type.ALBUM -> {
                    val group = albums.first { it.name == entry.value }
                    RecentRow(
                        title = group.name,
                        subtitle = listOfNotNull("Album", group.songs.firstNotNullOfOrNull(::artistOf))
                            .joinToString(" • "),
                        art = { GroupArt(song = group.songs.firstOrNull(), size = 48.dp, cornerRadius = 6.dp) },
                        onClick = { onOpen(entry) },
                        onRemove = { onRemove(entry) }
                    )
                }

                RecentSearch.Type.PLAYLIST -> {
                    val playlist = playlists.first { it.playlist.id.toString() == entry.value }
                    RecentRow(
                        title = playlist.playlist.name,
                        subtitle = "Playlist",
                        art = { GroupArt(song = playlist.songs.firstOrNull(), size = 48.dp, cornerRadius = 6.dp) },
                        onClick = { onOpen(entry) },
                        onRemove = { onRemove(entry) }
                    )
                }

                RecentSearch.Type.QUERY -> RecentRow(
                    title = entry.value,
                    subtitle = null,
                    art = {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = { onOpen(entry) },
                    onRemove = { onRemove(entry) }
                )
            }
        }
    }
}

@Composable
private fun RecentRow(
    title: String,
    subtitle: String?,
    art: @Composable () -> Unit,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        art()
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 14.dp)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Remove from recent searches",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onDone: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }

    // Open the keyboard when the tab is first shown with an empty box.
    LaunchedEffect(Unit) {
        if (query.isEmpty()) focusRequester.requestFocus()
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .height(48.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = "Songs, albums, artists, playlists",
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onSurface
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onDone() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        }

        if (query.isNotEmpty()) {
            IconButton(onClick = { onQueryChange("") }) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Clear search",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
