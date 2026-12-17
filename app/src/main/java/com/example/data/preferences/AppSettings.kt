package com.example.data.preferences

enum class GeminiModelOption(
    val modelId: String,
    val displayName: String,
    val description: String,
    val defaultContextTokens: Int,
    val defaultDailyQuotaTokens: Long,
    val supportsThinkingBudget: Boolean = false,
    val isDefault: Boolean = false
) {
    GEMINI_2_5_FLASH(
        modelId = "gemini-2.5-flash",
        displayName = "Gemini 2.5 Flash",
        description = "Recommended default for fast, accurate live voice transcription",
        defaultContextTokens = 1_048_576,
        defaultDailyQuotaTokens = 1_500_000L,
        supportsThinkingBudget = true,
        isDefault = true
    ),
    GEMINI_2_5_FLASH_LITE(
        modelId = "gemini-2.5-flash-lite",
        displayName = "Gemini 2.5 Flash-Lite",
        description = "Ultra-lightweight rapid transcription with higher daily quota",
        defaultContextTokens = 1_048_576,
        defaultDailyQuotaTokens = 2_000_000L,
        supportsThinkingBudget = true
    ),
    GEMINI_2_5_PRO(
        modelId = "gemini-2.5-pro",
        displayName = "Gemini 2.5 Pro",
        description = "High-precision multilingual audio & smart note refinement",
        defaultContextTokens = 1_048_576,
        defaultDailyQuotaTokens = 1_000_000L,
        supportsThinkingBudget = true
    ),
    GEMINI_2_0_FLASH(
        modelId = "gemini-2.0-flash",
        displayName = "Gemini 2.0 Flash",
        description = "Stable low-latency multimodal fallback model",
        defaultContextTokens = 1_048_576,
        defaultDailyQuotaTokens = 1_500_000L,
        supportsThinkingBudget = false
    );

    companion object {
        fun fromModelId(id: String): GeminiModelOption {
            return entries.firstOrNull { it.modelId == id } ?: GEMINI_2_5_FLASH
        }
    }
}

enum class BubbleIconStyle(val id: String, val label: String) {
    MIC("mic", "Microphone"),
    WAVEFORM("waveform", "Waveform"),
    NOTE("note", "Notepad"),
    SPARK("spark", "Pulse"),
    PEN("pen", "Stylus"),
    VOICE("voice", "Voice")
}

enum class AccentColorOption(
    val id: String,
    val label: String,
    val colorHex: Long,
    val containerHex: Long
) {
    SLATE_BLUE("slate_blue", "Slate Blue", 0xFF5E8BFF, 0xFF1A2540),
    SAGE_GREEN("sage_green", "Sage", 0xFF54B689, 0xFF183026),
    WARM_AMBER("warm_amber", "Amber", 0xFFD9A657, 0xFF332817),
    MUTED_ROSE("muted_rose", "Muted Rose", 0xFFD17A84, 0xFF331F23),
    CRISP_SILVER("crisp_silver", "Silver", 0xFFB8C0CC, 0xFF282C34);

    companion object {
        fun fromId(id: String): AccentColorOption =
            entries.firstOrNull { it.id == id } ?: SLATE_BLUE
    }
}

enum class DarkSurfaceShade(
    val id: String,
    val label: String,
    val backgroundHex: Long,
    val surfaceHex: Long,
    val cardHex: Long,
    val borderHex: Long
) {
    OBSIDIAN(
        id = "obsidian",
        label = "Obsidian",
        backgroundHex = 0xFF0A0B0E,
        surfaceHex = 0xFF13151A,
        cardHex = 0xFF1B1E25,
        borderHex = 0xFF2A2E39
    ),
    GRAPHITE(
        id = "graphite",
        label = "Graphite",
        backgroundHex = 0xFF101114,
        surfaceHex = 0xFF181A1F,
        cardHex = 0xFF21242B,
        borderHex = 0xFF313540
    ),
    MIDNIGHT(
        id = "midnight",
        label = "Midnight",
        backgroundHex = 0xFF07090D,
        surfaceHex = 0xFF0F131B,
        cardHex = 0xFF171C27,
        borderHex = 0xFF252C3B
    );

    companion object {
        fun fromId(id: String): DarkSurfaceShade =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN
    }
}

data class BubbleActionConfig(
    val showTranscribeToggle: Boolean = true,
    val showFloatingNotepadButton: Boolean = true,
    val showCopyTranscriptButton: Boolean = true,
    val showTranscriptPreviewButton: Boolean = true
)

data class QuotaUsageState(
    val promptTokensToday: Long = 0L,
    val outputTokensToday: Long = 0L,
    val totalTokensToday: Long = 0L,
    val requestsToday: Int = 0,
    val lastResetPacificDay: Long = 0L,
    val cachedModelContextLimit: Int = GeminiModelOption.GEMINI_2_5_FLASH.defaultContextTokens
)

data class AppSettings(
    val selectedModelId: String = GeminiModelOption.GEMINI_2_5_FLASH.modelId,
    val bubbleEnabled: Boolean = false,
    val bubbleSizeDp: Int = 54,
    val floatingContainerSizePercent: Int = 92,
    val bubbleOpacity: Float = 0.96f,
    val containerOpacity: Float = 0.96f,
    val bubbleIconStyle: BubbleIconStyle = BubbleIconStyle.MIC,
    val accentColor: AccentColorOption = AccentColorOption.SLATE_BLUE,
    val darkSurfaceShade: DarkSurfaceShade = DarkSurfaceShade.OBSIDIAN,
    val hapticFeedbackEnabled: Boolean = true,
    val autoCopyOnStop: Boolean = false,
    val editorFontSizeSp: Int = 16,
    val micSensitivity: Float = 1.0f,
    val noiseSuppressionEnabled: Boolean = true,
    val bubbleActions: BubbleActionConfig = BubbleActionConfig(),
    val quotaUsage: QuotaUsageState = QuotaUsageState()
) {
    val activeModel: GeminiModelOption
        get() = GeminiModelOption.fromModelId(selectedModelId)
}
