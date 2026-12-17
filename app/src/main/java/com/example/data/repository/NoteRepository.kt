package com.example.data.repository

import com.example.data.local.NoteDao
import com.example.data.local.NoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class NoteRepository(private val noteDao: NoteDao) {

    val activeNotes: Flow<List<NoteEntity>> = noteDao.observeActiveNotes()
    val trashedNotes: Flow<List<NoteEntity>> = noteDao.observeTrashedNotes()
    val trashCount: Flow<Int> = noteDao.observeTrashCount()

    fun observeNote(noteId: Long): Flow<NoteEntity?> = noteDao.observeNoteById(noteId)

    suspend fun getNoteById(noteId: Long): NoteEntity? = withContext(Dispatchers.IO) {
        noteDao.getNoteById(noteId)
    }

    suspend fun createBlankNote(title: String = "", content: String = ""): Long = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val resolvedTitle = title.ifBlank { "Note ${formatTimestampShort(now)}" }
        noteDao.insertNote(
            NoteEntity(
                title = resolvedTitle,
                content = content,
                createdAt = now,
                updatedAt = now,
                isTranscription = false,
                wordCount = NoteEntity.countWords(content)
            )
        )
    }

    suspend fun createTranscriptionNote(modelId: String, initialContent: String = ""): Long =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            noteDao.insertNote(
                NoteEntity(
                    title = "Voice Note ${formatTimestampShort(now)}",
                    content = initialContent,
                    createdAt = now,
                    updatedAt = now,
                    isTranscription = true,
                    modelUsed = modelId,
                    wordCount = NoteEntity.countWords(initialContent)
                )
            )
        }

    suspend fun saveNote(noteId: Long, title: String, content: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val safeTitle = title.trim().ifBlank { "Untitled Note" }
        noteDao.updateNoteFields(
            id = noteId,
            title = safeTitle,
            content = content,
            updatedAt = now,
            wordCount = NoteEntity.countWords(content)
        )
    }

    suspend fun updateLiveTranscript(noteId: Long, content: String, modelId: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        noteDao.updateTranscriptContent(
            id = noteId,
            content = content,
            updatedAt = now,
            wordCount = NoteEntity.countWords(content),
            modelUsed = modelId
        )
    }

    suspend fun moveToTrash(noteId: Long) = withContext(Dispatchers.IO) {
        noteDao.moveToTrash(noteId, System.currentTimeMillis())
    }

    suspend fun restoreFromTrash(noteId: Long) = withContext(Dispatchers.IO) {
        noteDao.restoreFromTrash(noteId)
    }

    suspend fun deletePermanently(noteId: Long) = withContext(Dispatchers.IO) {
        noteDao.deletePermanently(noteId)
    }

    suspend fun emptyTrash() = withContext(Dispatchers.IO) {
        noteDao.emptyTrash()
    }

    suspend fun purgeExpiredTrash(): Int = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - NoteEntity.TRASH_RETENTION_MS
        noteDao.deleteExpiredTrash(cutoff)
    }

    private fun formatTimestampShort(millis: Long): String {
        val formatter = SimpleDateFormat("MMM d, HH:mm", Locale.getDefault())
        return formatter.format(Date(millis))
    }
}
