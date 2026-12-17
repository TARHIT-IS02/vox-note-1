package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {

    @Query("SELECT * FROM notes WHERE isTrashed = 0 ORDER BY updatedAt DESC")
    fun observeActiveNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE isTrashed = 1 ORDER BY trashedAt DESC")
    fun observeTrashedNotes(): Flow<List<NoteEntity>>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    fun observeNoteById(id: Long): Flow<NoteEntity?>

    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): NoteEntity?

    @Query("SELECT COUNT(*) FROM notes WHERE isTrashed = 1")
    fun observeTrashCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: NoteEntity): Long

    @Update
    suspend fun updateNote(note: NoteEntity)

    @Query("UPDATE notes SET title = :title, content = :content, updatedAt = :updatedAt, wordCount = :wordCount WHERE id = :id")
    suspend fun updateNoteFields(
        id: Long,
        title: String,
        content: String,
        updatedAt: Long,
        wordCount: Int
    )

    @Query("UPDATE notes SET content = :content, updatedAt = :updatedAt, wordCount = :wordCount, modelUsed = :modelUsed WHERE id = :id")
    suspend fun updateTranscriptContent(
        id: Long,
        content: String,
        updatedAt: Long,
        wordCount: Int,
        modelUsed: String
    )

    @Query("UPDATE notes SET isTrashed = 1, trashedAt = :trashedAt WHERE id = :id")
    suspend fun moveToTrash(id: Long, trashedAt: Long)

    @Query("UPDATE notes SET isTrashed = 0, trashedAt = NULL WHERE id = :id")
    suspend fun restoreFromTrash(id: Long)

    @Query("DELETE FROM notes WHERE id = :id")
    suspend fun deletePermanently(id: Long)

    @Query("DELETE FROM notes WHERE isTrashed = 1")
    suspend fun emptyTrash()

    @Query("DELETE FROM notes WHERE isTrashed = 1 AND trashedAt IS NOT NULL AND trashedAt <= :cutoffTimestamp")
    suspend fun deleteExpiredTrash(cutoffTimestamp: Long): Int
}
