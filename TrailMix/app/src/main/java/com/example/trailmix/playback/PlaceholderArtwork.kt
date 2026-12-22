package com.example.trailmix.playback

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import com.example.trailmix.ui.theme.AccentColor
import java.io.ByteArrayOutputStream

/**
 * Artwork for songs that have none, so Android's media controls show the
 * app's trim color instead of a stock default.
 */
internal object PlaceholderArtwork {

    private const val SIZE = 512
    private val cache = mutableMapOf<AccentColor, ByteArray>()

    /** PNG bytes: deep trim-color square with a music note in the trim color. */
    fun bytes(accent: AccentColor): ByteArray = synchronized(cache) {
        cache.getOrPut(accent) {
            val bitmap = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(accent.darkContainer.toArgb())

            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accent.darkPrimary.toArgb()
                textSize = SIZE * 0.5f
                textAlign = Paint.Align.CENTER
                typeface = Typeface.DEFAULT_BOLD
            }
            // Vertically center the glyph on its visual bounds.
            val y = SIZE / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText("♪", SIZE / 2f, y, paint)

            ByteArrayOutputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                bitmap.recycle()
                out.toByteArray()
            }
        }
    }

    /** True if the audio file carries its own cover art. Blocking; call off the main thread. */
    fun hasEmbeddedArt(context: Context, uri: String): Boolean =
        runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(context, Uri.parse(uri))
                retriever.embeddedPicture != null
            } finally {
                retriever.release()
            }
        }.getOrDefault(false)

    fun currentAccent(context: Context) = AccentColor.saved(context)
}
