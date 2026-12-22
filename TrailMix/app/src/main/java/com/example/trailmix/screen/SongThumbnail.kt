package com.example.trailmix.screen

import android.graphics.ImageDecoder
import android.net.Uri
import java.io.File
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.trailmix.data.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object ThumbnailCache {
    val images = LruCache<String, ImageBitmap>(200)
    val misses = mutableSetOf<String>()
}

/**
 * Loads a song's artwork at [px] pixels: [Song.thumbnail] (custom file or
 * content URI) or the song's own URI, which yields embedded cover art.
 * Returns null while loading and when there is no artwork.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun rememberArtwork(song: Song, px: Int): ImageBitmap? {
    val context = LocalContext.current
    val source = song.thumbnail ?: song.uri
    val cacheKey = "$source@$px"

    val bitmap by produceState(
        initialValue = ThumbnailCache.images.get(cacheKey),
        cacheKey
    ) {
        // produceState keeps the previous value when the key changes, so
        // reset it here or the old song's artwork would stick around.
        val cached = ThumbnailCache.images.get(cacheKey)
        value = cached
        if (cached != null || cacheKey in ThumbnailCache.misses) return@produceState

        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val uri = Uri.parse(source)
                if (uri.scheme == "file") {
                    // Custom artwork copied into app storage.
                    ImageDecoder.decodeBitmap(
                        ImageDecoder.createSource(File(uri.path!!))
                    ) { decoder, info, _ ->
                        val longest = maxOf(info.size.width, info.size.height)
                        if (longest > px) {
                            val scale = px.toFloat() / longest
                            decoder.setTargetSize(
                                (info.size.width * scale).toInt().coerceAtLeast(1),
                                (info.size.height * scale).toInt().coerceAtLeast(1)
                            )
                        }
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    }.asImageBitmap()
                } else {
                    context.contentResolver
                        .loadThumbnail(uri, Size(px, px), null)
                        .asImageBitmap()
                }
            }.getOrNull()
        }

        if (loaded != null) {
            ThumbnailCache.images.put(cacheKey, loaded)
        } else {
            ThumbnailCache.misses.add(cacheKey)
        }
        value = loaded
    }

    return bitmap
}

/**
 * Square artwork for a song, falling back to a music-note tile.
 */
@RequiresApi(Build.VERSION_CODES.Q)
@Composable
fun SongThumbnail(
    song: Song,
    size: Dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 6.dp
) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bitmap = rememberArtwork(song, px)

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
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
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(size * 0.45f)
            )
        }
    }
}
