package com.example.trailmix.screen

import androidx.compose.ui.platform.LocalContext
import com.example.trailmix.settings.AppSettings
import com.example.trailmix.settings.PlayerColor

import android.graphics.Bitmap
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.trailmix.playback.LocalPlayback
import kotlinx.coroutines.delay
import android.graphics.Color as AndroidColor

private val ThumbSize = 44.dp

/**
 * Full-width now-playing bar shown above the navigation bar. Its color is
 * sampled from the song's artwork, or a muted version of the trim color
 * when the song has no artwork.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun MiniPlayer(
    inPlaylist: Boolean,
    onExpand: () -> Unit,
    onAddToPlaylist: (com.example.trailmix.data.Song) -> Unit,
    modifier: Modifier = Modifier
) {
    val playback = LocalPlayback.current
    val song = playback.current ?: return

    // Same size as the thumbnail below, so this shares its cache entry.
    val px = with(LocalDensity.current) { ThumbSize.roundToPx() }
    val artwork = rememberArtwork(song, px)

    val fallback = fallbackPlayerColor()
    val useArtwork = AppSettings.get(LocalContext.current).player == PlayerColor.ARTWORK
    val sampled = remember(artwork, useArtwork) { artwork?.takeIf { useArtwork }?.let(::barColorFrom) }

    val background by animateColorAsState(
        targetValue = sampled ?: fallback,
        animationSpec = tween(450),
        label = "miniPlayerColor"
    )

    val progress by produceState(0f, song.uri, playback.isPlaying) {
        value = playback.progress()
        while (playback.isPlaying) {
            delay(250)
            value = playback.progress()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(background)
            .clickable(onClick = onExpand)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SongThumbnail(
                song = song,
                size = ThumbSize,
                cornerRadius = 6.dp
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp)
            ) {
                Text(
                    text = song.title,
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                artistOf(song)?.let { artist ->
                    Text(
                        text = artist,
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AddToPlaylistButton(
                inPlaylist = inPlaylist,
                onClick = { onAddToPlaylist(song) }
            )

            IconButton(onClick = playback::previous) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            IconButton(onClick = playback::togglePlayPause) {
                Icon(
                    imageVector = if (playback.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (playback.isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }

            IconButton(onClick = playback::next) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }

        // Thin progress line along the bottom edge.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(Color.White.copy(alpha = 0.18f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress)
                    .background(Color.White.copy(alpha = 0.9f))
            )
        }
    }
}

/**
 * Picks the artwork's dominant color: pixels are grouped by hue and the
 * group with the most colorful weight wins, so a busy cover yields its
 * strongest color instead of a muddy average. Greyscale covers fall back
 * to their average. The result is darkened enough for white text.
 */
internal fun barColorFrom(image: ImageBitmap): Color? = runCatching {
    val source = image.asAndroidBitmap().let {
        // Hardware bitmaps can't be read pixel by pixel.
        if (it.config == Bitmap.Config.HARDWARE) it.copy(Bitmap.Config.ARGB_8888, false) else it
    }
    val small = Bitmap.createScaledBitmap(source, 32, 32, true)

    val buckets = 18 // 20 degrees of hue each
    val bucketWeight = DoubleArray(buckets)
    val bucketR = DoubleArray(buckets)
    val bucketG = DoubleArray(buckets)
    val bucketB = DoubleArray(buckets)

    var allR = 0.0
    var allG = 0.0
    var allB = 0.0
    var pixels = 0
    val hsv = FloatArray(3)

    for (y in 0 until small.height) {
        for (x in 0 until small.width) {
            val pixel = small.getPixel(x, y)
            val r = AndroidColor.red(pixel)
            val g = AndroidColor.green(pixel)
            val b = AndroidColor.blue(pixel)
            allR += r; allG += g; allB += b; pixels++

            AndroidColor.colorToHSV(pixel, hsv)
            // Skip greys and near-black pixels; they carry no hue.
            if (hsv[1] < 0.2f || hsv[2] < 0.15f) continue

            val bucket = ((hsv[0] / 360f) * buckets).toInt().coerceIn(0, buckets - 1)
            val weight = (hsv[1] * hsv[2]).toDouble()
            bucketWeight[bucket] += weight
            bucketR[bucket] += r * weight
            bucketG[bucket] += g * weight
            bucketB[bucket] += b * weight
        }
    }

    val best = bucketWeight.indices.maxBy { bucketWeight[it] }
    val colorful = bucketWeight[best] > pixels * 0.03

    val picked = if (colorful) {
        val w = bucketWeight[best]
        AndroidColor.rgb(
            (bucketR[best] / w).toInt(),
            (bucketG[best] / w).toInt(),
            (bucketB[best] / w).toInt()
        )
    } else {
        AndroidColor.rgb(
            (allR / pixels).toInt(),
            (allG / pixels).toInt(),
            (allB / pixels).toInt()
        )
    }

    AndroidColor.colorToHSV(picked, hsv)
    if (colorful) hsv[1] = hsv[1].coerceIn(0.4f, 0.85f)
    hsv[2] = hsv[2].coerceIn(0.2f, 0.45f)
    Color(AndroidColor.HSVToColor(hsv))
}.getOrNull()
