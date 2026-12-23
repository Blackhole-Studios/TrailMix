package com.example.trailmix.screen

import com.example.trailmix.settings.AppSettings

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Terrain
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.PlayStat
import com.example.trailmix.data.PlaylistWithSongs
import com.example.trailmix.data.Song
import com.example.trailmix.playback.LocalPlayback
import java.util.Calendar

private const val ROW_LIMIT = 10
private const val RECENT_LIMIT = 6
private const val DAY_MS = 24L * 60 * 60 * 1000

/** Everything Home shows, worked out once per visit. */
private data class HomeData(
    val songs: List<Song>,
    val recent: List<Song>,
    val topSongs: List<Song>,
    val topArtists: List<SongGroup>,
    val topAlbums: List<SongGroup>,
    val playlists: List<PlaylistWithSongs>,
    val rediscover: List<Song>
)

private sealed interface HomeOpen {
    data class Artist(val name: String) : HomeOpen
    data class Album(val name: String) : HomeOpen
    data class PlaylistOpen(val id: Long) : HomeOpen
}

@RequiresApi(Build.VERSION_CODES.R)
@Composable
fun HomeScreen(
    libraryManager: LibraryManager,
    onSearch: () -> Unit
) {
    val context = LocalContext.current
    val playback = LocalPlayback.current

    val layout = remember { HomeLayout.load(context).filter { it.enabled }.map { it.section } }

    var data by remember { mutableStateOf<HomeData?>(null) }
    var open by remember { mutableStateOf<HomeOpen?>(null) }

    val settings = remember { AppSettings.get(context) }

    LaunchedEffect(libraryManager.libraryVersion, libraryManager.playlistsVersion) {
        val songs = libraryManager.getLibrary().filter { it.show && !it.missing }
        data = buildHome(
            songs = songs,
            playlists = libraryManager.getPlaylists(),
            stats = libraryManager.getPlayStats(),
            rediscoverAfterMs = settings.rediscoverDays * DAY_MS
        )
    }

    val home = data

    // ---------- Opened artist / album / playlist ----------

    val openGroup: SongGroup? = home?.let {
        when (val o = open) {
            is HomeOpen.Artist -> it.topArtists.firstOrNull { g -> g.name == o.name }
            is HomeOpen.Album -> it.topAlbums.firstOrNull { g -> g.name == o.name }
            is HomeOpen.PlaylistOpen ->
                it.playlists.firstOrNull { p -> p.playlist.id == o.id }?.asGroup()
            null -> null
        }
    }

    BackHandler(enabled = openGroup != null) { open = null }

    if (openGroup != null) {
        Column(modifier = Modifier.fillMaxSize()) {
            GroupDetail(
                group = openGroup,
                circular = open is HomeOpen.Artist,
                onBack = { open = null },
                onPlay = { song -> playback.play(song, openGroup.songs) },
                emptyText = "This playlist is empty."
            )
        }
        return
    }

    // ---------- Home ----------

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item(key = "header") {
            HomeHeader(onSearch = onSearch)
        }

        item(key = "greeting") {
            Text(
                text = greeting(),
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp)
            )
        }

        if (home == null) return@LazyColumn

        if (home.songs.isEmpty()) {
            item(key = "empty") {
                Text(
                    text = "Your library is empty.\nAdd songs from the Database tab.",
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(32.dp)
                )
            }
            return@LazyColumn
        }

        val playSong: (Song) -> Unit = { song -> playback.play(song, home.songs) }

        layout.forEach { section ->
            when (section) {
                HomeSection.SHUFFLE -> item(key = section.name) {
                    ShuffleButton(onClick = { playSong(home.songs.random()) })
                }

                HomeSection.RECENT -> if (home.recent.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        RecentGrid(home.recent, onPlay = playSong)
                    }
                }

                HomeSection.TOP_SONGS -> if (home.topSongs.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        CardRow(home.topSongs, key = { it.uri }) { song ->
                            HomeCard(
                                title = song.title,
                                subtitle = artistOf(song),
                                art = { SongThumbnail(song = song, size = CARD_SIZE, cornerRadius = 10.dp) },
                                onClick = { playSong(song) }
                            )
                        }
                    }
                }

                HomeSection.TOP_ARTISTS -> if (home.topArtists.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        CardRow(home.topArtists, key = { it.name }) { group ->
                            HomeCard(
                                title = group.name,
                                subtitle = null,
                                centered = true,
                                art = {
                                    GroupArt(
                                        song = group.songs.firstOrNull(),
                                        size = CARD_SIZE,
                                        cornerRadius = CARD_SIZE / 2
                                    )
                                },
                                onClick = { open = HomeOpen.Artist(group.name) }
                            )
                        }
                    }
                }

                HomeSection.TOP_ALBUMS -> if (home.topAlbums.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        CardRow(home.topAlbums, key = { it.name }) { group ->
                            HomeCard(
                                title = group.name,
                                subtitle = group.songs.firstNotNullOfOrNull(::artistOf),
                                art = {
                                    GroupArt(
                                        song = group.songs.firstOrNull(),
                                        size = CARD_SIZE,
                                        cornerRadius = 10.dp
                                    )
                                },
                                onClick = { open = HomeOpen.Album(group.name) }
                            )
                        }
                    }
                }

                HomeSection.PLAYLISTS -> if (home.playlists.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        CardRow(home.playlists, key = { it.playlist.id }) { playlist ->
                            val count = playlist.songs.size
                            HomeCard(
                                title = playlist.playlist.name,
                                subtitle = "$count song${if (count == 1) "" else "s"}",
                                art = {
                                    GroupArt(
                                        song = playlist.songs.firstOrNull(),
                                        size = CARD_SIZE,
                                        cornerRadius = 10.dp
                                    )
                                },
                                onClick = { open = HomeOpen.PlaylistOpen(playlist.playlist.id) }
                            )
                        }
                    }
                }

                HomeSection.REDISCOVER -> if (home.rediscover.isNotEmpty()) {
                    item(key = section.name) {
                        HomeSectionTitle(section.label)
                        CardRow(home.rediscover, key = { it.uri }) { song ->
                            HomeCard(
                                title = song.title,
                                subtitle = artistOf(song),
                                art = { SongThumbnail(song = song, size = CARD_SIZE, cornerRadius = 10.dp) },
                                onClick = { playSong(song) }
                            )
                        }
                    }
                }
            }
        }
    }
}

private val CARD_SIZE = 140.dp

/** Ranks the library by listening history. */
private fun buildHome(
    songs: List<Song>,
    playlists: List<PlaylistWithSongs>,
    stats: Map<String, PlayStat>,
    rediscoverAfterMs: Long = 14 * DAY_MS
): HomeData {
    fun plays(song: Song) = stats[song.uri]?.count ?: 0
    fun plays(group: List<Song>) = group.sumOf(::plays)

    val now = System.currentTimeMillis()

    val recent = songs
        .filter { stats.containsKey(it.uri) }
        .sortedByDescending { stats[it.uri]!!.lastPlayed }
        .take(RECENT_LIMIT)

    val topSongs = songs
        .filter { plays(it) > 0 }
        .sortedByDescending(::plays)
        .take(ROW_LIMIT)

    // Groups rank by plays, then by size, so Home is useful before any listening.
    val byPlays = compareByDescending<SongGroup> { plays(it.songs) }
        .thenByDescending { it.songs.size }
        .thenBy { it.name.lowercase() }

    val topArtists = groupSongs(songs, CollectionTab.ARTISTS)
        .filter { it.key != null }
        .sortedWith(byPlays)
        .take(ROW_LIMIT)

    val topAlbums = groupSongs(songs, CollectionTab.ALBUMS)
        .filter { it.key != null }
        .sortedWith(byPlays)
        .take(ROW_LIMIT)

    val rankedPlaylists = playlists.sortedWith(
        compareByDescending<PlaylistWithSongs> { plays(it.songs) }
            .thenBy { it.playlist.name.lowercase() }
    )

    // Never played, or not within the Rediscover window; shuffled so it changes each visit.
    val rediscover = songs
        .filter { song ->
            val last = stats[song.uri]?.lastPlayed
            last == null || now - last > rediscoverAfterMs
        }
        .shuffled()
        .take(ROW_LIMIT)

    return HomeData(songs, recent, topSongs, topArtists, topAlbums, rankedPlaylists, rediscover)
}

private fun greeting(): String =
    when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
        in 5..11 -> "Good morning"
        in 12..17 -> "Good afternoon"
        else -> "Good evening"
    }

// ---------- Pieces ----------

@Composable
private fun HomeHeader(onSearch: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Placeholder logo until TrailMix has real artwork.
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Terrain,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(22.dp)
            )
        }

        Text(
            text = "TrailMix",
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(start = 10.dp)
                .weight(1f)
        )

        Row(
            modifier = Modifier
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onSearch)
                .padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Search",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
    }
}

@Composable
private fun HomeSectionTitle(text: String) {
    Text(
        text = text,
        fontSize = 19.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp)
    )
}

@Composable
private fun ShuffleButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Shuffle,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary
            )
        }
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text = "Shuffle everything",
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = "Random songs from your whole library",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
            )
        }
    }
}

/** Two-column grid of compact tiles, like a quick-pick shelf. */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun RecentGrid(songs: List<Song>, onPlay: (Song) -> Unit) {
    val playing = LocalPlayback.current.current?.uri

    Column(
        modifier = Modifier.padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        songs.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { song ->
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                            .clickable { onPlay(song) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SongThumbnail(song = song, size = 52.dp, cornerRadius = 0.dp)
                        Text(
                            text = song.title,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            color = if (song.uri == playing) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp)
                        )
                    }
                }
                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun <T> CardRow(
    items: List<T>,
    key: (T) -> Any,
    card: @Composable (T) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        items(items, key = key) { card(it) }
    }
}

@Composable
private fun HomeCard(
    title: String,
    subtitle: String?,
    art: @Composable () -> Unit,
    onClick: () -> Unit,
    centered: Boolean = false,
    width: Dp = CARD_SIZE
) {
    Column(
        modifier = Modifier
            .width(width)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start
    ) {
        art()
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.padding(top = 8.dp)
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
