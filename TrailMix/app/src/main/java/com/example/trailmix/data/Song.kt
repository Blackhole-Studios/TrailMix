package com.example.trailmix.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "songs")
data class Song(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    val uri: String,
    val title: String,
    val artist: String?,
    val album: String?,
    val duration: Long,

    // Content URI of the artwork to show for this song. Null falls back to
    // the song's own URI (embedded cover art via ContentResolver.loadThumbnail).
    val thumbnail: String? = null,

    val missing: Boolean = false,
    val show: Boolean = true
)