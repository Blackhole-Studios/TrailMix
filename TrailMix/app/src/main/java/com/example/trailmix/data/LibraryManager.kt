package com.example.trailmix.data

import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

class LibraryManager(
    context: Context
) {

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

    suspend fun getLibrary(): List<Song> {
        return dao.getAll()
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
    }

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
