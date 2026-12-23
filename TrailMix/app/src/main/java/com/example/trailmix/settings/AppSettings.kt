package com.example.trailmix.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import com.example.trailmix.ui.theme.AccentColor
import kotlin.properties.ReadWriteProperty
import kotlin.reflect.KProperty

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

enum class PlayerColor(val label: String) { ARTWORK("Artwork"), THEME("Theme color") }

enum class SongSort(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    RECENT("Recently added"),
    MOST_PLAYED("Most played")
}

/**
 * App-wide settings, stored in `trailmix_settings`. Every value is
 * Compose state, so screens and the player react as soon as it changes.
 */
class AppSettings private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)

    private val all = mutableListOf<Pref<*>>()

    // Playback
    var gapless by bool("gapless", true)
    var crossfadeSeconds by int("crossfade_seconds", 0)
    var skipSilence by bool("skip_silence", false)
    var resumeLastSong by bool("resume_last_song", true)

    // Audio
    var equalizerOn by bool("eq_on", false)
    /** Preset index, or -1 for the custom band levels in [equalizerBands]. */
    var equalizerPreset by int("eq_preset", -1)
    /** Custom band levels in millibels, comma separated. */
    var equalizerBands by string("eq_bands", "")
    var normalizeVolume by bool("normalize_volume", false)
    var pauseOnDisconnect by bool("pause_on_disconnect", true)

    // Library
    var autoScan by bool("auto_scan", false)
    var minDurationSeconds by int("min_duration_seconds", 0)
    var excludedFolders by stringSet("excluded_folders")
    var defaultTab by string("default_library_tab", "SONGS")
    var songSort by string("song_sort", SongSort.TITLE.name)

    // Home & stats
    var countPlays by bool("count_plays", true)
    var listenSeconds by int("listen_seconds", 30)
    var rediscoverDays by int("rediscover_days", 14)

    // Appearance
    var themeMode by string("theme_mode", ThemeMode.SYSTEM.name)
    var playerColor by string("player_color", PlayerColor.ARTWORK.name)
    var listArtwork by bool("list_artwork", true)

    // Remembered playback position (not shown in Settings)
    var lastSongUri by string("last_song_uri", "")
    var lastPositionMs by long("last_position_ms", 0L)

    val theme get() = ThemeMode.entries.firstOrNull { it.name == themeMode } ?: ThemeMode.SYSTEM
    val player get() = PlayerColor.entries.firstOrNull { it.name == playerColor } ?: PlayerColor.ARTWORK
    val sort get() = SongSort.entries.firstOrNull { it.name == songSort } ?: SongSort.TITLE

    /** Re-reads every value, e.g. after a restore wrote new settings. */
    fun reload() = all.forEach { it.reload() }

    // ---------- Persistent state delegates ----------

    private abstract inner class Pref<T>(val key: String) : ReadWriteProperty<Any?, T> {
        abstract fun read(): T
        abstract fun write(editor: SharedPreferences.Editor, value: T)

        private val state: MutableState<T> by lazy { mutableStateOf(read()) }

        fun reload() { state.value = read() }

        override fun getValue(thisRef: Any?, property: KProperty<*>): T = state.value

        override fun setValue(thisRef: Any?, property: KProperty<*>, value: T) {
            state.value = value
            prefs.edit().also { write(it, value) }.apply()
        }
    }

    private fun bool(key: String, default: Boolean) = object : Pref<Boolean>(key) {
        override fun read() = prefs.getBoolean(key, default)
        override fun write(editor: SharedPreferences.Editor, value: Boolean) { editor.putBoolean(key, value) }
    }.also { all += it }

    private fun int(key: String, default: Int) = object : Pref<Int>(key) {
        override fun read() = prefs.getInt(key, default)
        override fun write(editor: SharedPreferences.Editor, value: Int) { editor.putInt(key, value) }
    }.also { all += it }

    private fun long(key: String, default: Long) = object : Pref<Long>(key) {
        override fun read() = prefs.getLong(key, default)
        override fun write(editor: SharedPreferences.Editor, value: Long) { editor.putLong(key, value) }
    }.also { all += it }

    private fun string(key: String, default: String) = object : Pref<String>(key) {
        override fun read() = prefs.getString(key, null) ?: default
        override fun write(editor: SharedPreferences.Editor, value: String) { editor.putString(key, value) }
    }.also { all += it }

    private fun stringSet(key: String) = object : Pref<Set<String>>(key) {
        override fun read(): Set<String> = prefs.getStringSet(key, null)?.toSet() ?: emptySet()
        override fun write(editor: SharedPreferences.Editor, value: Set<String>) { editor.putStringSet(key, value) }
    }.also { all += it }

    companion object {
        @Volatile
        private var instance: AppSettings? = null

        fun get(context: Context): AppSettings =
            instance ?: synchronized(this) {
                instance ?: AppSettings(context.applicationContext).also { instance = it }
            }
    }
}
