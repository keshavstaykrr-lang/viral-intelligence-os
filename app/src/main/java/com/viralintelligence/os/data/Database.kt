package com.viralintelligence.os.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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

@Entity(tableName = "analyses")
data class AnalysisRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val fileName: String,
    val model: String,
    val resultJson: String,
    val inputTokens: Int = 0,
    val outputTokens: Int = 0,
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

@Dao
interface AnalysisDao {
    @Query("SELECT * FROM analyses ORDER BY createdAt DESC")
    fun all(): Flow<List<AnalysisRecord>>

    @Insert
    suspend fun insert(item: AnalysisRecord): Long

    @Query("DELETE FROM analyses WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM analyses")
    suspend fun clear()
}

@Database(
    entities = [SavedReel::class, WatchItem::class, AnalysisRecord::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun reelDao(): ReelDao
    abstract fun watchDao(): WatchDao
    abstract fun analysisDao(): AnalysisDao
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `analyses` (" +
                "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                "`fileName` TEXT NOT NULL, " +
                "`model` TEXT NOT NULL, " +
                "`resultJson` TEXT NOT NULL, " +
                "`inputTokens` INTEGER NOT NULL, " +
                "`outputTokens` INTEGER NOT NULL, " +
                "`createdAt` INTEGER NOT NULL)"
        )
    }
}
