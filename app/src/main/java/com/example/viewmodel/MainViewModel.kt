package com.example.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.VoxNoteApplication
import com.example.data.local.NoteEntity
import com.example.data.preferences.AccentColorOption
import com.example.data.preferences.AppSettings
import com.example.data.preferences.BubbleActionConfig
import com.example.data.preferences.BubbleIconStyle
import com.example.data.preferences.DarkSurfaceShade
import com.example.data.preferences.SettingsRepository
import com.example.network.HealthCheckReport
import com.example.service.LiveTranscriptionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as VoxNoteApplication).container
    private val noteRepo = container.noteRepository
    private val settingsRepo = container.settingsRepository
    private val keyStore = container.apiKeyStore
    private val geminiClient = container.geminiApiClient
    val coordinator = container.transcriptionCoordinator

    val settings: StateFlow<AppSettings> = coordinator.settingsFlow
    val transcriptionState: StateFlow<LiveTranscriptionState> = coordinator.state
    val audioAmplitude: StateFlow<Float> = coordinator.audioAmplitude
    val toastEvent: StateFlow<String?> = coordinator.toastEvent
    val hasSavedUserKey: StateFlow<Boolean> = keyStore.hasSavedUserKey
    val maskedKeyPreview: StateFlow<String> = keyStore.maskedKeyPreview

    val activeNotes: StateFlow<List<NoteEntity>> = noteRepo.activeNotes.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val trashedNotes: StateFlow<List<NoteEntity>> = noteRepo.trashedNotes.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    val trashCount: StateFlow<Int> = noteRepo.trashCount.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = 0
    )

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredNotes: StateFlow<List<NoteEntity>> = combine(activeNotes, _searchQuery) { notes, query ->
        val q = query.trim().lowercase()
        if (q.isEmpty()) notes
        else notes.filter {
            it.title.lowercase().contains(q) || it.content.lowercase().contains(q)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = emptyList()
    )

    private val _healthReport = MutableStateFlow(HealthCheckReport())
    val healthReport: StateFlow<HealthCheckReport> = _healthReport.asStateFlow()

    private val _isRefiningNote = MutableStateFlow(false)
    val isRefiningNote: StateFlow<Boolean> = _isRefiningNote.asStateFlow()

    val quotaResetCountdown: StateFlow<String> = flow {
        while (true) {
            val remainingMs = SettingsRepository.millisUntilNextQuotaReset()
            val totalSeconds = remainingMs / 1000L
            val h = totalSeconds / 3600L
            val m = (totalSeconds % 3600L) / 60L
            val s = totalSeconds % 60L
            emit(String.format("%02d:%02d:%02d", h, m, s))
            delay(1000L)
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(2000L),
            initialValue = "--:--:--"
        )

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun observeNote(noteId: Long): Flow<NoteEntity?> = noteRepo.observeNote(noteId)

    suspend fun startLiveTranscription(): Boolean {
        return coordinator.startLiveTranscription()
    }

    fun stopLiveTranscription() {
        coordinator.stopLiveTranscription()
    }

    suspend fun createBlankNote(): Long {
        coordinator.performHapticFeedback()
        return noteRepo.createBlankNote()
    }

    fun saveNote(noteId: Long, title: String, content: String) {
        viewModelScope.launch {
            if (noteId <= 0L) {
                if (content.isNotBlank() || title.isNotBlank()) {
                    noteRepo.createBlankNote(title, content)
                }
            } else {
                noteRepo.saveNote(noteId, title, content)
            }
        }
    }

    fun moveToTrash(noteId: Long) {
        if (noteId <= 0L) return
        viewModelScope.launch {
            noteRepo.moveToTrash(noteId)
            coordinator.performHapticFeedback()
            coordinator.showToast("Moved to Trash (auto-deletes in 30 days)")
        }
    }

    fun restoreFromTrash(noteId: Long) {
        viewModelScope.launch {
            noteRepo.restoreFromTrash(noteId)
            coordinator.performHapticFeedback()
            coordinator.showToast("Note restored")
        }
    }

    fun deletePermanently(noteId: Long) {
        viewModelScope.launch {
            noteRepo.deletePermanently(noteId)
            coordinator.performHapticFeedback()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch {
            noteRepo.emptyTrash()
            coordinator.performHapticFeedback()
            coordinator.showToast("Trash emptied")
        }
    }

    fun copyText(text: String, toastMessage: String = "Copied to clipboard") {
        coordinator.copyToClipboard(text, toastMessage)
    }

    fun getCurrentEnteredApiKey(): String = keyStore.getUserEnteredKey()

    fun saveApiKey(rawKey: String) {
        viewModelScope.launch {
            keyStore.saveApiKey(rawKey)
            coordinator.performHapticFeedback()
            coordinator.showToast(
                if (rawKey.isBlank()) "Custom API key cleared" else "API key saved securely"
            )
        }
    }

    fun clearApiKey() {
        viewModelScope.launch {
            keyStore.clearUserApiKey()
            coordinator.showToast("Custom API key removed")
        }
    }

    fun selectModel(modelId: String) {
        viewModelScope.launch {
            settingsRepo.setSelectedModel(modelId)
            coordinator.performHapticFeedback()
        }
    }

    fun resetModelToDefault() {
        viewModelScope.launch {
            settingsRepo.resetModelToDefault()
            coordinator.performHapticFeedback()
            coordinator.showToast("Default model restored: Gemini 2.5 Flash")
        }
    }

    fun runAdvancedHealthCheck() {
        if (_healthReport.value.isRunning) return
        viewModelScope.launch {
            val activeModel = settings.value.activeModel
            val apiKey = keyStore.getActiveApiKey()
            val report = geminiClient.runAdvancedHealthCheck(
                context = getApplication(),
                apiKey = apiKey,
                activeModel = activeModel
            ) { progress ->
                _healthReport.value = progress
            }
            report.verifiedContextLimit?.let { limit ->
                settingsRepo.setCachedContextLimit(limit)
            }
        }
    }

    fun refineNoteWithPro(noteId: Long, title: String, content: String, onSuccess: (String) -> Unit) {
        if (_isRefiningNote.value || content.isBlank()) return
        val apiKey = keyStore.getActiveApiKey()
        if (apiKey.isBlank()) {
            coordinator.showToast("Add your Google AI Studio API key in Settings first")
            return
        }
        viewModelScope.launch {
            _isRefiningNote.value = true
            try {
                val (refined, usage) = geminiClient.refineNoteWithPro(apiKey, content)
                if (noteId > 0L) {
                    noteRepo.saveNote(noteId, title, refined)
                }
                usage?.let {
                    settingsRepo.recordTokenUsage(it.promptTokens, it.outputTokens, it.totalTokens)
                }
                onSuccess(refined)
                coordinator.performHapticFeedback()
                coordinator.showToast("Refined with Gemini 2.5 Pro")
            } catch (e: Exception) {
                coordinator.showToast(e.localizedMessage ?: "AI refinement failed")
            } finally {
                _isRefiningNote.value = false
            }
        }
    }

    fun setBubbleEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setBubbleEnabled(enabled) }
    }

    fun openFloatingNotepad() {
        coordinator.openFloatingNotepad()
    }

    fun setBubbleSizeDp(sizeDp: Int) {
        viewModelScope.launch { settingsRepo.setBubbleSizeDp(sizeDp) }
    }

    fun setContainerSizePercent(percent: Int) {
        viewModelScope.launch { settingsRepo.setFloatingContainerSizePercent(percent) }
    }

    fun setBubbleOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.setBubbleOpacity(opacity) }
    }

    fun setContainerOpacity(opacity: Float) {
        viewModelScope.launch { settingsRepo.setContainerOpacity(opacity) }
    }

    fun setBubbleIconStyle(style: BubbleIconStyle) {
        viewModelScope.launch { settingsRepo.setBubbleIconStyle(style) }
    }

    fun setAccentColor(option: AccentColorOption) {
        viewModelScope.launch { settingsRepo.setAccentColor(option) }
    }

    fun setDarkSurfaceShade(shade: DarkSurfaceShade) {
        viewModelScope.launch { settingsRepo.setDarkSurfaceShade(shade) }
    }

    fun setHapticFeedback(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setHapticFeedbackEnabled(enabled) }
    }

    fun setAutoCopyOnStop(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoCopyOnStop(enabled) }
    }

    fun setEditorFontSizeSp(sizeSp: Int) {
        viewModelScope.launch { settingsRepo.setEditorFontSizeSp(sizeSp) }
    }

    fun setMicSensitivity(sensitivity: Float) {
        viewModelScope.launch { settingsRepo.setMicSensitivity(sensitivity) }
    }

    fun setNoiseSuppression(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setNoiseSuppressionEnabled(enabled) }
    }

    fun updateBubbleActions(update: (BubbleActionConfig) -> BubbleActionConfig) {
        viewModelScope.launch { settingsRepo.updateBubbleActionConfig(update) }
    }

    fun consumeToast() {
        coordinator.consumeToast()
    }

    fun clearTranscriptionError() {
        coordinator.clearError()
    }
}
