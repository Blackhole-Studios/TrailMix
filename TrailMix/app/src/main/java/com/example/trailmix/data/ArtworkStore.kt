package com.example.trailmix.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Custom song artwork picked by the user. Photo-picker URIs are only
 * readable temporarily, so the image is copied (downscaled) into app
 * storage and the song keeps a file:// URI to the copy.
 */
object ArtworkStore {

    private const val MAX_SIZE = 512

    private fun dir(context: Context) =
        File(context.filesDir, "artwork").apply { mkdirs() }

    /** Copies [source] into app storage; returns the new file:// URI string, or null on failure. */
    @RequiresApi(Build.VERSION_CODES.P)
    suspend fun import(context: Context, source: Uri): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val bitmap = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.contentResolver, source)
                ) { decoder, info, _ ->
                    val (w, h) = info.size.width to info.size.height
                    val scale = MAX_SIZE.toFloat() / maxOf(w, h)
                    if (scale < 1f) {
                        decoder.setTargetSize(
                            (w * scale).toInt().coerceAtLeast(1),
                            (h * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }

                val file = File(dir(context), "art_${System.currentTimeMillis()}.jpg")
                file.outputStream().use {
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
                }
                Uri.fromFile(file).toString()
            }.getOrNull()
        }

    /** Deletes [uri] if it is one of our stored artwork files. */
    fun deleteIfOwned(context: Context, uri: String?) {
        val path = uri?.let { Uri.parse(it) }
            ?.takeIf { it.scheme == "file" }
            ?.path ?: return
        val file = File(path)
        if (file.parentFile == dir(context)) file.delete()
    }
}
