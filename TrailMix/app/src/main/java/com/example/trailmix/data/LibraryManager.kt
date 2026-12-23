package com.example.trailmix.data

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import android.Manifest
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.example.trailmix.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class LibraryManager(
    private val context: Context
) {

    private val settings = AppSettings.get(context)

    private val database =
        TrailMixDatabase.getDatabase(context)

    private val dao =
        database.songDao()

    private val playlistDao =
        database.playlistDao()

    private val playDao =
        database.playDao()

    private val scanner =
        MusicScanner(context)

    /** Bumped whenever playlists change, so open screens can reload them. */
    var playlistsVersion by mutableIntStateOf(0)
        private set

    /** Bumped when songs are added automatically, so open screens reload. */
    var libraryVersion by mutableIntStateOf(0)
        private set

    /**
     * Every song in the database, minus those hidden by the Library
     * settings (too short, or in an excluded folder). The Database tab
     * works from [scan] instead and still shows everything.
     */
    suspend fun getLibrary(): List<Song> = applyFilters(dao.getAll())

    private suspend fun applyFilters(songs: List<Song>): List<Song> {
        val minMs = settings.minDurationSeconds * 1000L
        val excluded = settings.excludedFolders
        val folders = if (excluded.isEmpty()) emptyMap() else songFolders()

        return songs.filter { song ->
            (minMs == 0L || song.duration >= minMs) &&
                    (excluded.isEmpty() || folders[song.uri] !in excluded)
        }
    }

    /**
     * Folder of every audio file on the device ("Music/", "Download/"...),
     * keyed by content URI, read from MediaStore.
     */
    suspend fun songFolders(): Map<String, String> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return@withContext emptyMap()
        val result = mutableMapOf<String, String>()
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Audio.Media._ID, MediaStore.Audio.Media.RELATIVE_PATH),
                null, null, null
            )?.use { cursor ->
                val id = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val path = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
                while (cursor.moveToNext()) {
                    val uri = MediaStore.Audio.Media
                        .getContentUri(MediaStore.VOLUME_EXTERNAL, cursor.getLong(id))
                        .toString()
                    result[uri] = cursor.getString(path) ?: ""
                }
            }
        }
        result
    }

    /**
     * Scan on launch: adds new device songs to the library (skipping ones
     * the Library filters would hide; those stay "new" in Database) and
     * marks missing / restored songs. Needs the audio permission, so a
     * denied permission can't make every song look missing.
     */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun autoScan() {
        val permission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE
        if (ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED) return

        val result = scan()
        val toAdd = applyFilters(result.newSongs)
        if (toAdd.isNotEmpty()) dao.insertAll(toAdd.map { it.copy(show = true) })
        if (toAdd.isNotEmpty() || result.missingSongs.isNotEmpty() || result.restoredSongs.isNotEmpty()) {
            libraryVersion++
        }
    }

    /** Deletes all play counts (Home stats start over). */
    suspend fun clearListeningHistory() {
        playDao.deleteAll()
        libraryVersion++
    }

    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun scan(): ScanResult {
        println("started Scan")

        val deviceSongs =
            scanner.scan()

        val librarySongs =
            dao.getAll()

        val libraryByUri =
            librarySongs.associateBy { it.uri }

        val deviceUris =
            deviceSongs.map { it.uri }.toSet()

        val newSongs =
            mutableListOf<Song>()

        val missingSongs =
            mutableListOf<Song>()

        val restoredSongs =
            mutableListOf<Song>()

        for (song in deviceSongs) {

            val existing =
                libraryByUri[song.uri]

            when {
                existing == null -> {
                    newSongs.add(song)
                }

                existing.missing -> {

                    val restored =
                        existing.copy(
                            missing = false
                        )

                    dao.update(restored)
                    restoredSongs.add(restored)
                }
            }
        }

        for (song in librarySongs) {

            if (
                song.uri !in deviceUris &&
                !song.missing
            ) {

                val missing =
                    song.copy(
                        missing = true
                    )

                dao.update(missing)
                missingSongs.add(missing)
            }
        }

        val updatedLibrary =
            dao.getAll()

        println("Scan Ended")
        return ScanResult(
            library = updatedLibrary,
            newSongs = newSongs,
            missingSongs = missingSongs,
            restoredSongs = restoredSongs
        )
    }

    suspend fun processSongs(
        newSongs: List<Song>,
        selectedSongUris: Set<String>
    ) {
        val processedNewSongs = newSongs.map { song ->
            song.copy(
                show = song.uri in selectedSongUris
            )
        }

        if (processedNewSongs.isNotEmpty()) {
            dao.insertAll(processedNewSongs)
        }

        val existingSongs = dao.getAll()

        val updatedSongs = existingSongs.map { song ->
            song.copy(
                show = song.uri in selectedSongUris
            )
        }

        if (updatedSongs.isNotEmpty()) {
            dao.updateAll(updatedSongs)
        }
    }

    suspend fun removeSongs(songs: List<Song>) {

        for (song in songs) {
            dao.update(
                song.copy(show = false)
            )
        }
    }

    suspend fun deleteEverything() {
        dao.deleteAll()
        playDao.deleteAll()
        libraryVersion++
    }

    /** URIs of the songs in the library (show = true), before Library filters. */
    suspend fun scanSongUris(): Set<String> =
        dao.getAll().filter { it.show }.map { it.uri }.toSet()

    /** Every recorded play, for Listening stats. */
    suspend fun getPlays(): List<Play> = playDao.getAll()

    /** Every song in the database, including hidden ones. */
    suspend fun allSongs(): List<Song> = dao.getAll()

    /** Play count and last-played time per song URI. */
    suspend fun getPlayStats(): Map<String, PlayStat> =
        playDao.getStats().associateBy { it.songUri }
    suspend fun updateSong(song: Song) {
        dao.update(song)
    }

    /**
     * All playlists with their songs, in playlist order. Only songs that are
     * in the library (show = true) are included.
     */
    suspend fun getPlaylists(): List<PlaylistWithSongs> {
        val songsByUri = dao.getAll()
            .filter { it.show }
            .associateBy { it.uri }

        val entries = playlistDao.getEntries().groupBy { it.playlistId }

        return playlistDao.getPlaylists().map { playlist ->
            PlaylistWithSongs(
                playlist = playlist,
                songs = entries[playlist.id].orEmpty()
                    .sortedBy { it.position }
                    .mapNotNull { songsByUri[it.songUri] }
            )
        }
    }

    /** Creates ([id] null) or updates a playlist; returns its id. */
    suspend fun savePlaylist(id: Long?, name: String, songUris: List<String>): Long {
        val playlistId = if (id == null) {
            playlistDao.insertPlaylist(
                Playlist(name = name, createdAt = System.currentTimeMillis())
            )
        } else {
            val existing = playlistDao.getPlaylists().first { it.id == id }
            playlistDao.updatePlaylist(existing.copy(name = name))
            id
        }

        playlistDao.setSongs(playlistId, songUris)
        playlistsVersion++
        return playlistId
    }

    suspend fun deletePlaylist(id: Long) {
        playlistDao.deletePlaylist(id)
        playlistsVersion++
    }

    /** Ids of the playlists that contain [songUri]. */
    suspend fun playlistIdsWith(songUri: String): Set<Long> =
        playlistDao.playlistIdsWith(songUri).toSet()

    /** Puts [songUri] in exactly the playlists in [playlistIds]. */
    suspend fun setPlaylistsFor(songUri: String, playlistIds: Set<Long>) {
        playlistDao.setPlaylistsFor(songUri, playlistIds)
        playlistsVersion++
    }
}
