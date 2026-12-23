package com.example.trailmix.screen

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.data.LibraryManager
import com.example.trailmix.data.Play
import com.example.trailmix.data.Song
import com.example.trailmix.playback.LocalPlayback
import java.text.NumberFormat
import java.util.Calendar

private enum class StatsRange(val label: String, val days: Int?) {
    MONTH("Last 4 weeks", 28),
    HALF_YEAR("Last 6 months", 182),
    ALL("All time", null)
}

/** A ranked song, artist or album with its play count. */
private data class Ranked(
    val name: String,
    val subtitle: String?,
    val plays: Int,
    /** Song whose artwork stands in for the row (and plays on tap for songs). */
    val song: Song
)

private data class ListeningStats(
    val minutes: Long,
    val plays: Int,
    val songs: Int,
    val artists: Int,
    val topSongs: List<Ranked>,
    val topArtists: List<Ranked>,
    val topAlbums: List<Ranked>,
    /** Plays per hour of the day, 0..23. */
    val byHour: IntArray
)

private const val DAY_MS = 24L * 60 * 60 * 1000

private fun buildStats(allPlays: List<Play>, songs: Map<String, Song>, range: StatsRange): ListeningStats {
    val since = range.days?.let { System.currentTimeMillis() - it * DAY_MS } ?: 0L
    val plays = allPlays.filter { it.playedAt >= since && it.songUri in songs }
    val played = plays.map { songs.getValue(it.songUri) }

    val calendar = Calendar.getInstance()
    val byHour = IntArray(24)
    plays.forEach {
        calendar.timeInMillis = it.playedAt
        byHour[calendar.get(Calendar.HOUR_OF_DAY)]++
    }

    fun rank(key: (Song) -> String?, limit: Int, subtitle: (Song) -> String?): List<Ranked> =
        played.groupBy(key)
            .filterKeys { it != null }
            .map { (name, list) ->
                // Artwork from the group's most played song.
                val top = list.groupingBy { it.uri }.eachCount().maxBy { it.value }.key
                val song = list.first { it.uri == top }
                Ranked(name!!, subtitle(song), list.size, song)
            }
            .sortedWith(compareByDescending<Ranked> { it.plays }.thenBy { it.name.lowercase() })
            .take(limit)

    return ListeningStats(
        // Each play counts the whole song; skips under the listen threshold aren't recorded.
        minutes = played.sumOf { it.duration } / 60_000,
        plays = plays.size,
        songs = played.distinctBy { it.uri }.size,
        artists = played.mapNotNull { artistOf(it) }.distinct().size,
        topSongs = played.groupBy { it.uri }
            .map { (_, list) -> Ranked(list[0].title, displayArtist(list[0]), list.size, list[0]) }
            .sortedWith(compareByDescending<Ranked> { it.plays }.thenBy { it.name.lowercase() })
            .take(10),
        topArtists = rank({ artistOf(it) }, 5) { null },
        topAlbums = rank({ albumOf(it) }, 5) { displayArtist(it) },
        byHour = byHour
    )
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
internal fun ListeningStatsPage(libraryManager: LibraryManager) {
    val playback = LocalPlayback.current
    var range by remember { mutableStateOf(StatsRange.MONTH) }

    val source by produceState<Pair<List<Play>, Map<String, Song>>?>(null) {
        value = libraryManager.getPlays() to libraryManager.allSongs().associateBy { it.uri }
    }
    val data = source
    val stats = remember(data, range) { data?.let { buildStats(it.first, it.second, range) } }

    // Range chips
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        StatsRange.entries.forEach { option ->
            val selected = option == range
            Text(
                text = option.label,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.surfaceContainerHighest
                    )
                    .clickable { range = option }
                    .padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
    }

    if (stats == null) return

    if (stats.plays == 0) {
        Text(
            text = "Nothing here yet. Songs count once they've played for a bit.",
            fontSize = 14.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(20.dp)
        )
        return
    }

    val number = NumberFormat.getIntegerInstance()

    // Headline numbers
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(
            text = number.format(stats.minutes),
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(text = "minutes listened", fontSize = 15.sp, fontWeight = FontWeight.Medium)
        Text(
            text = "${number.format(stats.plays)} plays · ${stats.songs} songs · ${stats.artists} artists",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }

    StatsHeading("Top artists")
    stats.topArtists.forEachIndexed { i, item -> RankRow(i + 1, item, circle = true) }

    StatsHeading("Top songs")
    stats.topSongs.forEachIndexed { i, item ->
        RankRow(i + 1, item, circle = false) {
            playback.play(item.song, stats.topSongs.map { it.song })
        }
    }

    StatsHeading("Top albums")
    stats.topAlbums.forEachIndexed { i, item -> RankRow(i + 1, item, circle = false) }

    StatsHeading("When you listen")
    HourChart(stats.byHour)
}

@Composable
private fun StatsHeading(text: String) {
    Text(
        text = text,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 6.dp)
    )
}

@RequiresApi(Build.VERSION_CODES.Q)
@Composable
private fun RankRow(rank: Int, item: Ranked, circle: Boolean, onClick: (() -> Unit)? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = rank.toString(),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(26.dp)
        )
        SongThumbnail(song = item.song, size = 48.dp, cornerRadius = if (circle) 24.dp else 4.dp)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
        ) {
            Text(
                text = item.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            item.subtitle?.let {
                Text(
                    text = it,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            text = "${item.plays} play" + if (item.plays == 1) "" else "s",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Plays per hour of the day as bars, with the busiest hour called out. */
@Composable
private fun HourChart(byHour: IntArray) {
    val max = byHour.max().coerceAtLeast(1)
    val peak = byHour.indices.maxBy { byHour[it] }

    Column(modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            text = "Most often around ${hourLabel(peak)}",
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .padding(top = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            byHour.forEachIndexed { hour, count ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight((count.toFloat() / max).coerceAtLeast(0.03f))
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(
                            if (hour == peak) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                        )
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            listOf("12 AM", "6 AM", "12 PM", "6 PM").forEach {
                Text(
                    text = it,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun hourLabel(hour: Int): String = when {
    hour == 0 -> "12 AM"
    hour < 12 -> "$hour AM"
    hour == 12 -> "12 PM"
    else -> "${hour - 12} PM"
}
