package com.example.service

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.preferences.AppSettings
import com.example.data.preferences.GeminiModelOption
import com.example.data.preferences.SecureApiKeyStore
import com.example.data.preferences.SettingsRepository
import com.example.data.repository.NoteRepository
import com.example.network.GeminiApiClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class LiveTranscriptionState(
    val isRecording: Boolean = false,
    val isFinalizing: Boolean = false,
    val activeNoteId: Long? = null,
    val committedText: String = "",
    val streamingDelta: String = "",
    val elapsedSeconds: Long = 0L,
    val activeModelName: String = GeminiModelOption.GEMINI_4_HYDROGEN.displayName,
    val statusText: String = "Ready",
    val errorMessage: String? = null
) {
    val displayTranscript: String
        get() = buildString {
            append(committedText)
            if (streamingDelta.isNotBlank()) {
                if (isNotEmpty() && !endsWith(" ") && !endsWith("\n")) append(" ")
                append(streamingDelta.trim())
            }
        }
}

class LiveTranscriptionCoordinator(
    private val context: Context,
    private val noteRepository: NoteRepository,
    private val settingsRepository: SettingsRepository,
    private val apiKeyStore: SecureApiKeyStore,
    private val geminiApiClient: GeminiApiClient,
    private val scope: CoroutineScope
) {
    val settingsFlow: StateFlow<AppSettings> = settingsRepository.settingsFlow.stateIn(
        scope = scope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings()
    )

    private val audioEngine = AudioRecorderEngine(scope)
    val audioAmplitude: StateFlow<Float> = audioEngine.amplitude

    private val _state = MutableStateFlow(LiveTranscriptionState())
    val state: StateFlow<LiveTranscriptionState> = _state.asStateFlow()

    private val _isFloatingBubbleVisible = MutableStateFlow(false)
    val isFloatingBubbleVisible: StateFlow<Boolean> = _isFloatingBubbleVisible.asStateFlow()

    private val _isFloatingNotepadOpen = MutableStateFlow(false)
    val isFloatingNotepadOpen: StateFlow<Boolean> = _isFloatingNotepadOpen.asStateFlow()

    private val _toastEvent = MutableStateFlow<String?>(null)
    val toastEvent: StateFlow<String?> = _toastEvent.asStateFlow()

    private var consumerJob: Job? = null
    private var timerJob: Job? = null

    init {
        scope.launch {
            settingsFlow.collect { s ->
                audioEngine.updateAudioSettings(s.micSensitivity, s.noiseSuppressionEnabled)
                if (s.bubbleEnabled && canDrawOverlays()) {
                    if (!_isFloatingBubbleVisible.value) {
                        _isFloatingBubbleVisible.value = true
                        startOverlayService(OverlayTranscriptionService.ACTION_SHOW_BUBBLE)
                    }
                } else if (!s.bubbleEnabled && _isFloatingBubbleVisible.value) {
                    _isFloatingBubbleVisible.value = false
                    _isFloatingNotepadOpen.value = false
                    if (!_state.value.isRecording) {
                        stopOverlayService()
                    } else {
                        startOverlayService(OverlayTranscriptionService.ACTION_SYNC_NOTIFICATION)
                    }
                }
            }
        }
    }

    fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun canDrawOverlays(): Boolean {
        return Settings.canDrawOverlays(context)
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun consumeToast() {
        _toastEvent.value = null
    }

    fun showToast(message: String) {
        _toastEvent.value = message
    }

    /**
     * Starts live transcription WITHOUT inserting an empty database note.
     * A real note row is only created once non-blank transcribed speech arrives.
     * Returns true if recording started successfully.
     */
    suspend fun startLiveTranscription(): Boolean {
        if (_state.value.isRecording) return true

        if (!hasRecordAudioPermission()) {
            _state.update { it.copy(errorMessage = "Microphone permission is required for live transcription.") }
            return false
        }

        val apiKey = apiKeyStore.getActiveApiKey()
        if (apiKey.isBlank()) {
            _state.update {
                it.copy(errorMessage = "Google AI Studio API key is missing. Open Settings to enter your API key.")
            }
            return false
        }

        val currentSettings = settingsFlow.value
        val model = currentSettings.activeModel

        // Drain any stale audio chunks before starting
        while (audioEngine.segmentChannel.tryReceive().isSuccess) {
            // discard
        }

        _state.value = LiveTranscriptionState(
            isRecording = true,
            isFinalizing = false,
            activeNoteId = null, // Deferred: no empty DB note created until speech arrives
            committedText = "",
            streamingDelta = "",
            elapsedSeconds = 0L,
            activeModelName = model.displayName,
            statusText = "Listening · ${model.displayName}",
            errorMessage = null
        )

        performHapticFeedback()
        startOverlayService(OverlayTranscriptionService.ACTION_START_RECORDING)

        try {
            audioEngine.updateAudioSettings(
                currentSettings.micSensitivity,
                currentSettings.noiseSuppressionEnabled
            )
            audioEngine.start()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start AudioRecord", e)
            _state.update {
                it.copy(
                    isRecording = false,
                    statusText = "Ready",
                    errorMessage = e.localizedMessage ?: "Unable to start microphone."
                )
            }
            if (!_isFloatingBubbleVisible.value) stopOverlayService()
            return false
        }

        startTimerLoop()
        startSegmentConsumer()
        return true
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    fun stopLiveTranscription() {
        if (!_state.value.isRecording) return
        performHapticFeedback()

        scope.launch(Dispatchers.IO) {
            _state.update {
                it.copy(
                    isRecording = false,
                    isFinalizing = true,
                    statusText = "Finalizing..."
                )
            }

            timerJob?.cancel()
            timerJob = null

            audioEngine.stop()

            // Give the consumer up to 5s to finish the final flushed audio segment
            withTimeoutOrNull(5000L) {
                while (!audioEngine.segmentChannel.isEmpty) {
                    delay(100L)
                }
                delay(250L)
            }
            consumerJob?.cancel()
            consumerJob = null

            val snapshot = _state.value
            val finalText = snapshot.displayTranscript.trim()
            val noteId = snapshot.activeNoteId
            val activeModelId = settingsFlow.value.activeModel.modelId

            if (finalText.isBlank()) {
                // Zero empty notes rule: permanently delete if one somehow existed; never send to trash
                if (noteId != null) {
                    noteRepository.deletePermanently(noteId)
                }
                showToast("No speech detected — no empty note saved")
                _state.update {
                    it.copy(
                        isRecording = false,
                        isFinalizing = false,
                        activeNoteId = null,
                        committedText = "",
                        streamingDelta = "",
                        statusText = "Ready"
                    )
                }
            } else {
                val savedId = if (noteId == null) {
                    noteRepository.createTranscriptionNote(activeModelId, finalText)
                } else {
                    noteRepository.updateLiveTranscript(noteId, finalText, activeModelId)
                    noteId
                }

                if (settingsFlow.value.autoCopyOnStop) {
                    copyToClipboard(finalText, "Transcript copied to clipboard")
                }

                _state.update {
                    it.copy(
                        isRecording = false,
                        isFinalizing = false,
                        activeNoteId = savedId,
                        committedText = finalText,
                        streamingDelta = "",
                        statusText = "Saved"
                    )
                }
            }

            if (_isFloatingBubbleVisible.value) {
                startOverlayService(OverlayTranscriptionService.ACTION_SYNC_NOTIFICATION)
            } else {
                stopOverlayService()
            }
        }
    }

    fun enableFloatingBubble(enabled: Boolean) {
        scope.launch {
            settingsRepository.setBubbleEnabled(enabled)
        }
    }

    fun openFloatingNotepad() {
        if (!canDrawOverlays()) {
            showToast("Overlay permission is required to open the Floating Notepad.")
            return
        }
        scope.launch {
            if (!settingsFlow.value.bubbleEnabled) {
                settingsRepository.setBubbleEnabled(true)
            }
            _isFloatingBubbleVisible.value = true
            _isFloatingNotepadOpen.value = true
            startOverlayService(OverlayTranscriptionService.ACTION_OPEN_NOTEPAD)
        }
    }

    fun closeFloatingNotepad() {
        _isFloatingNotepadOpen.value = false
    }

    fun hideFloatingBubble() {
        _isFloatingNotepadOpen.value = false
        _isFloatingBubbleVisible.value = false
        scope.launch {
            settingsRepository.setBubbleEnabled(false)
        }
    }

    fun copyToClipboard(text: String, toastMessage: String = "Copied to clipboard") {
        if (text.isBlank()) {
            showToast("Nothing to copy yet")
            return
        }
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("VoxNote", text))
        performHapticFeedback()
        showToast(toastMessage)
    }

    fun performHapticFeedback() {
        if (!settingsFlow.value.hapticFeedbackEnabled) return
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(
                        VibrationEffect.createOneShot(18L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(18L)
                }
            }
        }
    }

    private fun startTimerLoop() {
        timerJob?.cancel()
        timerJob = scope.launch(Dispatchers.Default) {
            while (isActive) {
                delay(1000L)
                _state.update { current ->
                    if (current.isRecording) current.copy(elapsedSeconds = current.elapsedSeconds + 1L)
                    else current
                }
            }
        }
    }

    private fun startSegmentConsumer() {
        consumerJob?.cancel()
        consumerJob = scope.launch(Dispatchers.IO) {
            for (wavBytes in audioEngine.segmentChannel) {
                val currentSettings = settingsFlow.value
                val apiKey = apiKeyStore.getActiveApiKey()
                val model = currentSettings.activeModel

                if (apiKey.isBlank()) {
                    _state.update {
                        it.copy(errorMessage = "API key missing. Add your key in Settings.")
                    }
                    continue
                }

                val tailContext = _state.value.committedText.takeLast(140).trim()
                val segmentBuilder = StringBuilder()
                var lastPromptTokens = 0L
                var lastOutputTokens = 0L
                var lastTotalTokens = 0L

                try {
                    _state.update { it.copy(statusText = "Transcribing · ${model.displayName}") }
                    geminiApiClient.streamAudioTranscription(
                        apiKey = apiKey,
                        modelOption = model,
                        wavAudioBytes = wavBytes,
                        previousTailContext = tailContext
                    ).collect { chunk ->
                        if (chunk.textDelta.isNotEmpty()) {
                            segmentBuilder.append(chunk.textDelta)
                            _state.update { st ->
                                st.copy(streamingDelta = segmentBuilder.toString())
                            }
                        }
                        chunk.usage?.let { u ->
                            lastPromptTokens = u.promptTokens
                            lastOutputTokens = u.outputTokens
                            lastTotalTokens = u.totalTokens
                        }
                    }

                    val cleanedSegment = segmentBuilder.toString().trim()
                    if (cleanedSegment.isNotEmpty()) {
                        val updatedFullText = buildString {
                            val existing = _state.value.committedText.trimEnd()
                            append(existing)
                            if (existing.isNotEmpty()) append(" ")
                            append(cleanedSegment)
                        }
                        // Deferred DB creation: insert the note ONLY when real non-blank speech arrives
                        val existingId = _state.value.activeNoteId
                        val resolvedNoteId = if (existingId == null) {
                            noteRepository.createTranscriptionNote(model.modelId, updatedFullText)
                        } else {
                            noteRepository.updateLiveTranscript(existingId, updatedFullText, model.modelId)
                            existingId
                        }
                        _state.update { st ->
                            st.copy(
                                activeNoteId = resolvedNoteId,
                                committedText = updatedFullText,
                                streamingDelta = "",
                                statusText = if (st.isRecording) "Listening · ${model.displayName}" else "Saved",
                                errorMessage = null
                            )
                        }
                    } else {
                        _state.update { st ->
                            st.copy(
                                streamingDelta = "",
                                statusText = if (st.isRecording) "Listening · ${model.displayName}" else "Saved"
                            )
                        }
                    }

                    if (lastTotalTokens > 0L || lastPromptTokens > 0L) {
                        settingsRepository.recordTokenUsage(
                            promptTokens = lastPromptTokens,
                            outputTokens = lastOutputTokens,
                            totalTokens = lastTotalTokens
                        )
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Transcription chunk failed", e)
                    _state.update { st ->
                        st.copy(
                            streamingDelta = "",
                            statusText = if (st.isRecording) "Listening (retrying)" else "Error",
                            errorMessage = e.localizedMessage ?: "Transcription error"
                        )
                    }
                }
            }
        }
    }

    private fun startOverlayService(action: String) {
        val intent = Intent(context, OverlayTranscriptionService::class.java).apply {
            this.action = action
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        }.onFailure { Log.e(TAG, "Failed to start OverlayTranscriptionService", it) }
    }

    private fun stopOverlayService() {
        runCatching {
            context.stopService(Intent(context, OverlayTranscriptionService::class.java))
        }
    }

    companion object {
        private const val TAG = "LiveTranscriptionCoord"
    }
}
