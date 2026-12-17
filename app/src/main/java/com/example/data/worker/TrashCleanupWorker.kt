package com.example.data.worker

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.NoteEntity
import com.example.data.local.VoxNoteDatabase
import java.util.concurrent.TimeUnit

class TrashCleanupWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            val dao = VoxNoteDatabase.getInstance(applicationContext).noteDao()
            val cutoff = System.currentTimeMillis() - NoteEntity.TRASH_RETENTION_MS
            val deletedCount = dao.deleteExpiredTrash(cutoff)
            Log.d(TAG, "TrashCleanupWorker purged $deletedCount expired notes")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "TrashCleanupWorker failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "TrashCleanupWorker"
        private const val UNIQUE_WORK_NAME = "voxnote_trash_auto_purge"

        fun schedule(context: Context) {
            try {
                val request = PeriodicWorkRequestBuilder<TrashCleanupWorker>(12, TimeUnit.HOURS)
                    .build()
                WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
                    UNIQUE_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            } catch (e: IllegalStateException) {
                Log.w(TAG, "WorkManager is not initialized; skipping TrashCleanupWorker schedule", e)
            }
        }
    }
}
