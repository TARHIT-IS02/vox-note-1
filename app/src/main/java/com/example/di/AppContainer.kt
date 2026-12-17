package com.example.di

import android.content.Context
import com.example.data.local.VoxNoteDatabase
import com.example.data.preferences.SecureApiKeyStore
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.NoteRepository
import com.example.network.GeminiApiClient
import com.example.service.LiveTranscriptionCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val database: VoxNoteDatabase by lazy { VoxNoteDatabase.getInstance(appContext) }
    val noteRepository: NoteRepository by lazy { NoteRepository(database.noteDao()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(appContext) }
    val apiKeyStore: SecureApiKeyStore by lazy { SecureApiKeyStore(appContext) }
    val geminiApiClient: GeminiApiClient by lazy { GeminiApiClient() }
    val transcriptionCoordinator: LiveTranscriptionCoordinator by lazy {
        LiveTranscriptionCoordinator(
            context = appContext,
            noteRepository = noteRepository,
            settingsRepository = settingsRepository,
            apiKeyStore = apiKeyStore,
            geminiApiClient = geminiApiClient,
            scope = appScope
        )
    }
}
