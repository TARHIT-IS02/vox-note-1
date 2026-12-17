package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "voxnote_settings")

class SettingsRepository(private val context: Context) {

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val todayPacific = currentPacificEpochDay()
        val storedDay = prefs[KEY_LAST_RESET_PACIFIC_DAY] ?: todayPacific
        val isSameDay = storedDay == todayPacific

        val modelId = prefs[KEY_SELECTED_MODEL] ?: GeminiModelOption.GEMINI_4_HYDROGEN.modelId
        val model = GeminiModelOption.fromModelId(modelId)

        AppSettings(
            selectedModelId = model.modelId,
            bubbleEnabled = prefs[KEY_BUBBLE_ENABLED] ?: false,
            bubbleSizeDp = (prefs[KEY_BUBBLE_SIZE_DP] ?: 54).coerceIn(44, 72),
            floatingContainerSizePercent = (prefs[KEY_CONTAINER_SIZE_PCT] ?: 92).coerceIn(75, 100),
            bubbleOpacity = (prefs[KEY_BUBBLE_OPACITY] ?: 0.96f).coerceIn(0.4f, 1.0f),
            containerOpacity = (prefs[KEY_CONTAINER_OPACITY] ?: 0.96f).coerceIn(0.55f, 1.0f),
            bubbleIconStyle = BubbleIconStyle.entries.firstOrNull {
                it.id == prefs[KEY_BUBBLE_ICON]
            } ?: BubbleIconStyle.MIC,
            accentColor = AccentColorOption.fromId(prefs[KEY_ACCENT_COLOR] ?: ""),
            darkSurfaceShade = DarkSurfaceShade.fromId(prefs[KEY_SURFACE_SHADE] ?: ""),
            hapticFeedbackEnabled = prefs[KEY_HAPTIC_ENABLED] ?: true,
            autoCopyOnStop = prefs[KEY_AUTO_COPY_ON_STOP] ?: false,
            editorFontSizeSp = (prefs[KEY_EDITOR_FONT_SIZE] ?: 16).coerceIn(13, 24),
            micSensitivity = (prefs[KEY_MIC_SENSITIVITY] ?: 1.0f).coerceIn(0.5f, 2.5f),
            noiseSuppressionEnabled = prefs[KEY_NOISE_SUPPRESSION] ?: true,
            bubbleActions = BubbleActionConfig(
                showTranscribeToggle = prefs[KEY_ACTION_TRANSCRIBE] ?: true,
                showFloatingNotepadButton = prefs[KEY_ACTION_NOTEPAD] ?: true,
                showCopyTranscriptButton = prefs[KEY_ACTION_COPY] ?: true,
                showTranscriptPreviewButton = prefs[KEY_ACTION_PREVIEW] ?: true
            ),
            quotaUsage = QuotaUsageState(
                promptTokensToday = if (isSameDay) (prefs[KEY_PROMPT_TOKENS_TODAY] ?: 0L) else 0L,
                outputTokensToday = if (isSameDay) (prefs[KEY_OUTPUT_TOKENS_TODAY] ?: 0L) else 0L,
                totalTokensToday = if (isSameDay) (prefs[KEY_TOTAL_TOKENS_TODAY] ?: 0L) else 0L,
                requestsToday = if (isSameDay) (prefs[KEY_REQUESTS_TODAY] ?: 0) else 0,
                lastResetPacificDay = todayPacific,
                cachedModelContextLimit = prefs[KEY_CACHED_CONTEXT_LIMIT] ?: model.defaultContextTokens
            )
        )
    }

    suspend fun setSelectedModel(modelId: String) {
        val model = GeminiModelOption.fromModelId(modelId)
        context.dataStore.edit { prefs ->
            prefs[KEY_SELECTED_MODEL] = model.modelId
            prefs[KEY_CACHED_CONTEXT_LIMIT] = model.defaultContextTokens
        }
    }

    suspend fun resetModelToDefault() {
        setSelectedModel(GeminiModelOption.GEMINI_4_HYDROGEN.modelId)
    }

    suspend fun setCachedContextLimit(tokens: Int) {
        context.dataStore.edit { it[KEY_CACHED_CONTEXT_LIMIT] = tokens }
    }

    suspend fun setBubbleEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BUBBLE_ENABLED] = enabled }
    }

    suspend fun setBubbleSizeDp(sizeDp: Int) {
        context.dataStore.edit { it[KEY_BUBBLE_SIZE_DP] = sizeDp.coerceIn(44, 72) }
    }

    suspend fun setFloatingContainerSizePercent(percent: Int) {
        context.dataStore.edit { it[KEY_CONTAINER_SIZE_PCT] = percent.coerceIn(75, 100) }
    }

    suspend fun setBubbleOpacity(opacity: Float) {
        context.dataStore.edit { it[KEY_BUBBLE_OPACITY] = opacity.coerceIn(0.4f, 1.0f) }
    }

    suspend fun setContainerOpacity(opacity: Float) {
        context.dataStore.edit { it[KEY_CONTAINER_OPACITY] = opacity.coerceIn(0.55f, 1.0f) }
    }

    suspend fun setBubbleIconStyle(style: BubbleIconStyle) {
        context.dataStore.edit { it[KEY_BUBBLE_ICON] = style.id }
    }

    suspend fun setAccentColor(option: AccentColorOption) {
        context.dataStore.edit { it[KEY_ACCENT_COLOR] = option.id }
    }

    suspend fun setDarkSurfaceShade(shade: DarkSurfaceShade) {
        context.dataStore.edit { it[KEY_SURFACE_SHADE] = shade.id }
    }

    suspend fun setHapticFeedbackEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTIC_ENABLED] = enabled }
    }

    suspend fun setAutoCopyOnStop(enabled: Boolean) {
        context.dataStore.edit { it[KEY_AUTO_COPY_ON_STOP] = enabled }
    }

    suspend fun setEditorFontSizeSp(sizeSp: Int) {
        context.dataStore.edit { it[KEY_EDITOR_FONT_SIZE] = sizeSp.coerceIn(13, 24) }
    }

    suspend fun setMicSensitivity(sensitivity: Float) {
        context.dataStore.edit { it[KEY_MIC_SENSITIVITY] = sensitivity.coerceIn(0.5f, 2.5f) }
    }

    suspend fun setNoiseSuppressionEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_NOISE_SUPPRESSION] = enabled }
    }

    suspend fun updateBubbleActionConfig(update: (BubbleActionConfig) -> BubbleActionConfig) {
        context.dataStore.edit { prefs ->
            val current = BubbleActionConfig(
                showTranscribeToggle = prefs[KEY_ACTION_TRANSCRIBE] ?: true,
                showFloatingNotepadButton = prefs[KEY_ACTION_NOTEPAD] ?: true,
                showCopyTranscriptButton = prefs[KEY_ACTION_COPY] ?: true,
                showTranscriptPreviewButton = prefs[KEY_ACTION_PREVIEW] ?: true
            )
            val next = update(current)
            prefs[KEY_ACTION_TRANSCRIBE] = next.showTranscribeToggle
            prefs[KEY_ACTION_NOTEPAD] = next.showFloatingNotepadButton
            prefs[KEY_ACTION_COPY] = next.showCopyTranscriptButton
            prefs[KEY_ACTION_PREVIEW] = next.showTranscriptPreviewButton
        }
    }

    suspend fun recordTokenUsage(promptTokens: Long, outputTokens: Long, totalTokens: Long) {
        val todayPacific = currentPacificEpochDay()
        context.dataStore.edit { prefs ->
            val storedDay = prefs[KEY_LAST_RESET_PACIFIC_DAY] ?: todayPacific
            if (storedDay != todayPacific) {
                prefs[KEY_LAST_RESET_PACIFIC_DAY] = todayPacific
                prefs[KEY_PROMPT_TOKENS_TODAY] = promptTokens
                prefs[KEY_OUTPUT_TOKENS_TODAY] = outputTokens
                prefs[KEY_TOTAL_TOKENS_TODAY] = totalTokens
                prefs[KEY_REQUESTS_TODAY] = 1
            } else {
                prefs[KEY_LAST_RESET_PACIFIC_DAY] = todayPacific
                prefs[KEY_PROMPT_TOKENS_TODAY] = (prefs[KEY_PROMPT_TOKENS_TODAY] ?: 0L) + promptTokens
                prefs[KEY_OUTPUT_TOKENS_TODAY] = (prefs[KEY_OUTPUT_TOKENS_TODAY] ?: 0L) + outputTokens
                prefs[KEY_TOTAL_TOKENS_TODAY] = (prefs[KEY_TOTAL_TOKENS_TODAY] ?: 0L) + totalTokens
                prefs[KEY_REQUESTS_TODAY] = (prefs[KEY_REQUESTS_TODAY] ?: 0) + 1
            }
        }
    }

    companion object {
        private val PACIFIC_ZONE: ZoneId = ZoneId.of("America/Los_Angeles")

        fun currentPacificEpochDay(): Long {
            return LocalDate.now(PACIFIC_ZONE).toEpochDay()
        }

        fun millisUntilNextQuotaReset(nowMillis: Long = System.currentTimeMillis()): Long {
            val nowZoned = Instant.ofEpochMilli(nowMillis).atZone(PACIFIC_ZONE)
            val nextMidnight: ZonedDateTime = nowZoned.toLocalDate().plusDays(1).atStartOfDay(PACIFIC_ZONE)
            return ChronoUnit.MILLIS.between(nowZoned, nextMidnight).coerceAtLeast(0L)
        }

        private val KEY_SELECTED_MODEL = stringPreferencesKey("selected_model")
        private val KEY_BUBBLE_ENABLED = booleanPreferencesKey("bubble_enabled")
        private val KEY_BUBBLE_SIZE_DP = intPreferencesKey("bubble_size_dp")
        private val KEY_CONTAINER_SIZE_PCT = intPreferencesKey("container_size_pct")
        private val KEY_BUBBLE_OPACITY = floatPreferencesKey("bubble_opacity")
        private val KEY_CONTAINER_OPACITY = floatPreferencesKey("container_opacity")
        private val KEY_BUBBLE_ICON = stringPreferencesKey("bubble_icon")
        private val KEY_ACCENT_COLOR = stringPreferencesKey("accent_color")
        private val KEY_SURFACE_SHADE = stringPreferencesKey("surface_shade")
        private val KEY_HAPTIC_ENABLED = booleanPreferencesKey("haptic_enabled")
        private val KEY_AUTO_COPY_ON_STOP = booleanPreferencesKey("auto_copy_on_stop")
        private val KEY_EDITOR_FONT_SIZE = intPreferencesKey("editor_font_size")
        private val KEY_MIC_SENSITIVITY = floatPreferencesKey("mic_sensitivity")
        private val KEY_NOISE_SUPPRESSION = booleanPreferencesKey("noise_suppression")
        private val KEY_ACTION_TRANSCRIBE = booleanPreferencesKey("action_transcribe")
        private val KEY_ACTION_NOTEPAD = booleanPreferencesKey("action_notepad")
        private val KEY_ACTION_COPY = booleanPreferencesKey("action_copy")
        private val KEY_ACTION_PREVIEW = booleanPreferencesKey("action_preview")
        private val KEY_PROMPT_TOKENS_TODAY = longPreferencesKey("prompt_tokens_today")
        private val KEY_OUTPUT_TOKENS_TODAY = longPreferencesKey("output_tokens_today")
        private val KEY_TOTAL_TOKENS_TODAY = longPreferencesKey("total_tokens_today")
        private val KEY_REQUESTS_TODAY = intPreferencesKey("requests_today")
        private val KEY_LAST_RESET_PACIFIC_DAY = longPreferencesKey("last_reset_pacific_day")
        private val KEY_CACHED_CONTEXT_LIMIT = intPreferencesKey("cached_context_limit")
    }
}
