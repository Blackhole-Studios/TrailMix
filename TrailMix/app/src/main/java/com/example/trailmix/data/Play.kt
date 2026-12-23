package com.example.trailmix.data

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

/** One listen of a song (counted after 30 s, or half of a short song). */
@Entity(
    tableName = "plays",
    indices = [Index("songUri")]
)
data class Play(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val songUri: String,
    val playedAt: Long
)

/** How often and how recently a song was played. */
data class PlayStat(
    @ColumnInfo(name = "songUri") val songUri: String,
    @ColumnInfo(name = "count") val count: Int,
    @ColumnInfo(name = "lastPlayed") val lastPlayed: Long
)

@Dao
interface PlayDao {

    @Insert
    suspend fun insert(play: Play)

    @Query(
        "SELECT songUri, COUNT(*) AS count, MAX(playedAt) AS lastPlayed " +
            "FROM plays GROUP BY songUri"
    )
    suspend fun getStats(): List<PlayStat>

    @Query("DELETE FROM plays")
    suspend fun deleteAll()

    @Query("SELECT * FROM plays")
    suspend fun getAll(): List<Play>

    @androidx.room.Insert
    suspend fun insertAll(plays: List<Play>)
}
