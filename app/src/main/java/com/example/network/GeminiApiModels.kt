package com.example.network

data class TokenUsage(
    val promptTokens: Long = 0L,
    val outputTokens: Long = 0L,
    val totalTokens: Long = 0L
)

data class TranscriptionStreamChunk(
    val textDelta: String,
    val usage: TokenUsage? = null
)

enum class DiagnosticStepStatus {
    PENDING,
    RUNNING,
    PASS,
    WARN,
    FAIL
}

data class DiagnosticStep(
    val id: String,
    val title: String,
    val status: DiagnosticStepStatus,
    val detail: String,
    val latencyMs: Long? = null
)

data class HealthCheckReport(
    val isRunning: Boolean = false,
    val steps: List<DiagnosticStep> = defaultDiagnosticSteps(),
    val verifiedContextLimit: Int? = null,
    val totalLatencyMs: Long? = null,
    val checkedAtMillis: Long? = null
) {
    val passedCount: Int get() = steps.count { it.status == DiagnosticStepStatus.PASS }
    val failedCount: Int get() = steps.count { it.status == DiagnosticStepStatus.FAIL }

    companion object {
        fun defaultDiagnosticSteps(): List<DiagnosticStep> = listOf(
            DiagnosticStep("network", "Network Connectivity", DiagnosticStepStatus.PENDING, "Waiting to verify network transport"),
            DiagnosticStep("auth", "API Key Authentication", DiagnosticStepStatus.PENDING, "Waiting to authenticate with Google AI Studio"),
            DiagnosticStep("model", "Active Gemini Model Availability", DiagnosticStepStatus.PENDING, "Waiting to inspect model endpoint"),
            DiagnosticStep("latency", "Response Latency Check", DiagnosticStepStatus.PENDING, "Waiting to measure round-trip ms"),
            DiagnosticStep("audio_stream", "Audio & Streaming Readiness", DiagnosticStepStatus.PENDING, "Waiting to verify mic hardware and SSE stream")
        )
    }
}

class GeminiApiException(
    val httpCode: Int,
    override val message: String
) : Exception(message)
