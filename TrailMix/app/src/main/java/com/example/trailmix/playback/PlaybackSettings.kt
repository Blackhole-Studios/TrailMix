package com.example.trailmix.playback

import android.content.Context
import com.example.trailmix.ui.theme.AccentColor

/** What happens when a song ends. */
enum class RepeatMode(val label: String) {
    OFF("Off"),
    ALL("All"),
    ONE("One")
}

/** Shuffle and repeat, kept in the app's settings. */
internal object PlaybackSettings {

    private const val KEY_SHUFFLE = "shuffle"
    private const val KEY_REPEAT = "repeat"

    fun shuffle(context: Context): Boolean = prefs(context).getBoolean(KEY_SHUFFLE, true)

    fun repeat(context: Context): RepeatMode =
        RepeatMode.entries.firstOrNull { it.name == prefs(context).getString(KEY_REPEAT, null) }
            ?: RepeatMode.OFF

    fun save(context: Context, shuffle: Boolean, repeat: RepeatMode) {
        prefs(context).edit()
            .putBoolean(KEY_SHUFFLE, shuffle)
            .putString(KEY_REPEAT, repeat.name)
            .apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)
}
