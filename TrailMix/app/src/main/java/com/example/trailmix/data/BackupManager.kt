package com.example.trailmix.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.trailmix.ui.theme.AccentColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves playlists, play history and settings to a JSON file the user
 * picks, and restores them. Songs are stored by URI plus title and artist,
 * so a restore on another phone (where URIs differ) can still match them.
 */
class BackupManager(private val context: Context) {

    private val database = TrailMixDatabase.getDatabase(context)

    data class Summary(val playlists: Int, val plays: Int, val settings: Int)

    suspend fun export(target: Uri): Summary = withContext(Dispatchers.IO) {
        val songs = database.songDao().getAll().associateBy { it.uri }
        fun songJson(uri: String) = JSONObject().put("uri", uri).apply {
            songs[uri]?.let { put("title", it.title).put("artist", it.artist ?: "") }
        }

        val entries = database.playlistDao().getEntries().groupBy { it.playlistId }
        val playlists = JSONArray()
        val savedPlaylists = database.playlistDao().getPlaylists()
        savedPlaylists.forEach { playlist ->
            val list = JSONArray()
            entries[playlist.id].orEmpty().sortedBy { it.position }.forEach { list.put(songJson(it.songUri)) }
            playlists.put(
                JSONObject()
                    .put("name", playlist.name)
                    .put("createdAt", playlist.createdAt)
                    .put("songs", list)
            )
        }

        val plays = JSONArray()
        val savedPlays = database.playDao().getAll()
        savedPlays.forEach { play -> plays.put(songJson(play.songUri).put("playedAt", play.playedAt)) }

        val settings = JSONObject()
        prefs().all.forEach { (key, value) ->
            when (value) {
                is Boolean -> settings.put(key, JSONObject().put("type", "bool").put("value", value))
                is Int -> settings.put(key, JSONObject().put("type", "int").put("value", value))
                is Long -> settings.put(key, JSONObject().put("type", "long").put("value", value))
                is Float -> settings.put(key, JSONObject().put("type", "float").put("value", value.toDouble()))
                is String -> settings.put(key, JSONObject().put("type", "string").put("value", value))
                is Set<*> -> settings.put(
                    key,
                    JSONObject().put("type", "set").put("value", JSONArray(value.map { it.toString() }))
                )
            }
        }

        val root = JSONObject()
            .put("app", "TrailMix")
            .put("version", 1)
            .put("exportedAt", System.currentTimeMillis())
            .put("playlists", playlists)
            .put("plays", plays)
            .put("settings", settings)

        context.contentResolver.openOutputStream(target, "wt")?.use {
            it.write(root.toString(2).toByteArray())
        } ?: error("Couldn't open the file")

        Summary(savedPlaylists.size, savedPlays.size, settings.length())
    }

    /** Replaces playlists, play history and settings with the backup's. */
    suspend fun restore(source: Uri): Summary = withContext(Dispatchers.IO) {
        val text = context.contentResolver.openInputStream(source)?.use { it.readBytes().decodeToString() }
            ?: error("Couldn't open the file")
        val root = JSONObject(text)
        require(root.optString("app") == "TrailMix") { "Not a TrailMix backup" }

        // Match by URI first, then by title + artist.
        val songs = database.songDao().getAll()
        val byUri = songs.associateBy { it.uri }
        val byName = songs.associateBy { nameKey(it.title, it.artist) }
        fun resolve(obj: JSONObject): String? {
            val uri = obj.optString("uri")
            if (uri in byUri) return uri
            return byName[nameKey(obj.optString("title"), obj.optString("artist"))]?.uri
        }

        val playlists = root.optJSONArray("playlists") ?: JSONArray()
        val plays = root.optJSONArray("plays") ?: JSONArray()

        database.withTransaction {
            val playlistDao = database.playlistDao()
            playlistDao.deleteAllEntries()
            playlistDao.deleteAllPlaylists()
            for (i in 0 until playlists.length()) {
                val obj = playlists.getJSONObject(i)
                val id = playlistDao.insertPlaylist(
                    Playlist(name = obj.optString("name", "Playlist"), createdAt = obj.optLong("createdAt"))
                )
                val list = obj.optJSONArray("songs") ?: JSONArray()
                val uris = (0 until list.length()).mapNotNull { resolve(list.getJSONObject(it)) }
                playlistDao.setSongs(id, uris)
            }

            val playDao = database.playDao()
            playDao.deleteAll()
            playDao.insertAll(
                (0 until plays.length()).mapNotNull { i ->
                    val obj = plays.getJSONObject(i)
                    resolve(obj)?.let { Play(songUri = it, playedAt = obj.optLong("playedAt")) }
                }
            )
        }

        val settings = root.optJSONObject("settings") ?: JSONObject()
        val editor = prefs().edit().clear()
        settings.keys().forEach { key ->
            val entry = settings.getJSONObject(key)
            when (entry.optString("type")) {
                "bool" -> editor.putBoolean(key, entry.getBoolean("value"))
                "int" -> editor.putInt(key, entry.getInt("value"))
                "long" -> editor.putLong(key, entry.getLong("value"))
                "float" -> editor.putFloat(key, entry.getDouble("value").toFloat())
                "string" -> editor.putString(key, entry.getString("value"))
                "set" -> {
                    val array = entry.getJSONArray("value")
                    editor.putStringSet(key, (0 until array.length()).map { array.getString(it) }.toSet())
                }
            }
        }
        editor.commit()

        Summary(playlists.length(), plays.length(), settings.length())
    }

    private fun nameKey(title: String?, artist: String?) =
        "${title.orEmpty().trim().lowercase()}|${artist.orEmpty().trim().lowercase()}"

    private fun prefs() = context.getSharedPreferences(AccentColor.PREFS, Context.MODE_PRIVATE)
}
