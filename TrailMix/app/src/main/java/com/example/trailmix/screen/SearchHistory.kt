package com.example.trailmix.screen

import android.content.Context
import com.example.trailmix.ui.theme.AccentColor
import org.json.JSONArray
import org.json.JSONObject

/** Something the user searched for: a result they opened, or just the text. */
data class RecentSearch(
    val type: Type,
    /** Song URI, artist/album name, playlist id, or the query text. */
    val value: String
) {
    enum class Type { SONG, ARTIST, ALBUM, PLAYLIST, QUERY }
}

/** Recent searches, newest first, kept in the app's settings. */
object SearchHistory {

    private const val KEY = "recent_searches"
    private const val MAX = 15

    fun load(context: Context): List<RecentSearch> {
        val raw = prefs(context).getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.getJSONObject(i)
                val type = RecentSearch.Type.entries
                    .firstOrNull { it.name == obj.optString("t") }
                    ?: return@mapNotNull null
                RecentSearch(type, obj.optString("v"))
            }
        }.getOrDefault(emptyList())
    }

    /** Puts [entry] at the top, dropping any older copy of it. */
    fun add(context: Context, entry: RecentSearch): List<RecentSearch> {
        if (entry.value.isBlank()) return load(context)
        val updated = (listOf(entry) + load(context).filterNot { it.sameAs(entry) })
            .take(MAX)
        save(context, updated)
        return updated
    }

    fun remove(context: Context, entry: RecentSearch): List<RecentSearch> {
        val updated = load(context).filterNot { it.sameAs(entry) }
        save(context, updated)
        return updated
    }

    fun clear(context: Context) = save(context, emptyList())

    private fun RecentSearch.sameAs(other: RecentSearch) =
        type == other.type && when (type) {
            // "Tame" and "tame " are the same search.
            RecentSearch.Type.QUERY -> value.trim().equals(other.value.trim(), ignoreCase = true)
            else -> value == other.value
        }

    private fun save(context: Context, entries: List<RecentSearch>) {
        val array = JSONArray()
        entries.forEach { array.put(JSONObject().put("t", it.type.name).put("v", it.value)) }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)
}
