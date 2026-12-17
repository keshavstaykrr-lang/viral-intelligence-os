package com.viralintelligence.os.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "saved_reels")
data class SavedReel(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val note: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "watchlist")
data class WatchItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val value: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface ReelDao {
    @Query("SELECT * FROM saved_reels ORDER BY createdAt DESC")
    fun all(): Flow<List<SavedReel>>

    @Insert
    suspend fun insert(item: SavedReel): Long

    @Query("DELETE FROM saved_reels WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM saved_reels")
    suspend fun clear()
}

@Dao
interface WatchDao {
    @Query("SELECT * FROM watchlist ORDER BY createdAt DESC")
    fun all(): Flow<List<WatchItem>>

    @Insert
    suspend fun insert(item: WatchItem): Long

    @Query("DELETE FROM watchlist WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM watchlist")
    suspend fun clear()
}

@Database(entities = [SavedReel::class, WatchItem::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reelDao(): ReelDao
    abstract fun watchDao(): WatchDao
}
