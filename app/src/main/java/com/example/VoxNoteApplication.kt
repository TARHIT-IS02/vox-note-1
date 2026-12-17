package com.example

import android.app.Application
import com.example.data.worker.TrashCleanupWorker
import com.example.di.AppContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class VoxNoteApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        TrashCleanupWorker.schedule(this)
        container.appScope.launch(Dispatchers.IO) {
            container.noteRepository.purgeExpiredTrash()
        }
    }
}
