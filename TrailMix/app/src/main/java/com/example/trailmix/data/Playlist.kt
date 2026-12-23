package com.example.trailmix.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update

@Entity(tableName = "playlists")
data class Playlist(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val createdAt: Long
)

/** One song in a playlist, referenced by its stable content URI. */
@Entity(
    tableName = "playlist_songs",
    primaryKeys = ["playlistId", "songUri"],
    foreignKeys = [
        ForeignKey(
            entity = Playlist::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("songUri")]
)
data class PlaylistSong(
    val playlistId: Long,
    val songUri: String,
    val position: Int
)

/** A playlist with its songs resolved, in playlist order. */
data class PlaylistWithSongs(
    val playlist: Playlist,
    val songs: List<Song>
)

@Dao
interface PlaylistDao {

    @Query("SELECT * FROM playlists ORDER BY name COLLATE NOCASE")
    suspend fun getPlaylists(): List<Playlist>

    @Query("SELECT * FROM playlist_songs ORDER BY playlistId, position")
    suspend fun getEntries(): List<PlaylistSong>

    @Insert
    suspend fun insertPlaylist(playlist: Playlist): Long

    @Update
    suspend fun updatePlaylist(playlist: Playlist)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun deleteEntries(playlistId: Long)

    @Insert
    suspend fun insertEntries(entries: List<PlaylistSong>)

    @Query("SELECT playlistId FROM playlist_songs WHERE songUri = :songUri")
    suspend fun playlistIdsWith(songUri: String): List<Long>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun lastPosition(playlistId: Long): Int

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songUri = :songUri")
    suspend fun deleteEntry(playlistId: Long, songUri: String)

    /** Makes [songUri] a member of exactly [playlistIds]; new entries go at the end. */
    @Transaction
    suspend fun setPlaylistsFor(songUri: String, playlistIds: Set<Long>) {
        val current = playlistIdsWith(songUri).toSet()
        (current - playlistIds).forEach { deleteEntry(it, songUri) }
        (playlistIds - current).forEach { id ->
            insertEntries(listOf(PlaylistSong(id, songUri, lastPosition(id) + 1)))
        }
    }

    /** Replaces the playlist's songs with [songUris], in that order. */
    @Transaction
    suspend fun setSongs(playlistId: Long, songUris: List<String>) {
        deleteEntries(playlistId)
        if (songUris.isNotEmpty()) {
            insertEntries(
                songUris.distinct().mapIndexed { index, uri ->
                    PlaylistSong(playlistId, uri, index)
                }
            )
        }
    }

    @Query("DELETE FROM playlist_songs")
    suspend fun deleteAllEntries()

    @Query("DELETE FROM playlists")
    suspend fun deleteAllPlaylists()

    @Transaction
    suspend fun deletePlaylist(id: Long) {
        // Explicit, in case SQLite foreign-key enforcement is off.
        deleteEntries(id)
        deletePlaylistRow(id)
    }
}
