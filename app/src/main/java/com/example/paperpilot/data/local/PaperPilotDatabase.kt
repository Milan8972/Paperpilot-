package com.example.paperpilot.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "local_documents")
data class LocalDocumentEntity(
    @PrimaryKey val filePath: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val starred: Boolean = false,
    val encrypted: Boolean = false,
    val ocrProcessed: Boolean = false,
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val lastPageIndex: Int = 0,
    val folderTag: String = "Workspace"
)

@Entity(tableName = "document_bookmarks")
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val filePath: String,
    val pageIndex: Int,
    val label: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "processing_history")
data class ProcessingJobEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val operationName: String,
    val sourceName: String,
    val outputPath: String? = null,
    val inputBytes: Long = 0L,
    val outputBytes: Long = 0L,
    val succeeded: Boolean = true,
    val summary: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface LocalDocumentDao {
    @Query("SELECT * FROM local_documents ORDER BY lastOpenedAt DESC")
    fun observeAllDocuments(): Flow<List<LocalDocumentEntity>>

    @Query("SELECT * FROM local_documents WHERE starred = 1 ORDER BY lastOpenedAt DESC")
    fun observeStarredDocuments(): Flow<List<LocalDocumentEntity>>

    @Query("SELECT * FROM local_documents WHERE filePath = :path LIMIT 1")
    suspend fun getByPath(path: String): LocalDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: LocalDocumentEntity)

    @Query("UPDATE local_documents SET starred = :starred WHERE filePath = :path")
    suspend fun setStarred(path: String, starred: Boolean)

    @Query("UPDATE local_documents SET displayName = :newName, filePath = :newPath WHERE filePath = :oldPath")
    suspend fun renameDocument(oldPath: String, newPath: String, newName: String)

    @Query("UPDATE local_documents SET lastOpenedAt = :ts WHERE filePath = :path")
    suspend fun touchLastOpened(path: String, ts: Long = System.currentTimeMillis())

    @Query("UPDATE local_documents SET lastPageIndex = :pageIndex, lastOpenedAt = :ts WHERE filePath = :path")
    suspend fun updateLastReadPage(path: String, pageIndex: Int, ts: Long = System.currentTimeMillis())

    @Query("DELETE FROM local_documents WHERE filePath = :path")
    suspend fun deleteByPath(path: String)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM document_bookmarks WHERE filePath = :path ORDER BY pageIndex ASC")
    fun observeBookmarksForDocument(path: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM document_bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("UPDATE document_bookmarks SET filePath = :newPath WHERE filePath = :oldPath")
    suspend fun updateDocumentPath(oldPath: String, newPath: String)

    @Query("DELETE FROM document_bookmarks WHERE filePath = :path")
    suspend fun deleteByFilePath(path: String)
}

@Dao
interface ProcessingHistoryDao {
    @Query("SELECT * FROM processing_history ORDER BY createdAt DESC LIMIT 60")
    fun observeHistory(): Flow<List<ProcessingJobEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertJob(job: ProcessingJobEntity)

    @Query("DELETE FROM processing_history")
    suspend fun clearHistory()
}

@Database(
    entities = [LocalDocumentEntity::class, BookmarkEntity::class, ProcessingJobEntity::class],
    version = 2,
    exportSchema = false
)
abstract class PaperPilotDatabase : RoomDatabase() {
    abstract fun documentDao(): LocalDocumentDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): ProcessingHistoryDao

    companion object {
        @Volatile
        private var instance: PaperPilotDatabase? = null

        fun getInstance(context: Context): PaperPilotDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    PaperPilotDatabase::class.java,
                    "paperpilot_local.db"
                ).fallbackToDestructiveMigration(true)
                    .build()
                    .also { instance = it }
            }
    }
}
