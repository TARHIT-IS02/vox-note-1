package com.example.network

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.audiofx.NoiseSuppressor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Base64
import androidx.core.content.ContextCompat
import com.example.data.preferences.GeminiModelOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.util.concurrent.TimeUnit

class GeminiApiClient {

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun streamAudioTranscription(
        apiKey: String,
        modelOption: GeminiModelOption,
        wavAudioBytes: ByteArray,
        previousTailContext: String
    ): Flow<TranscriptionStreamChunk> = flow {
        val cleanedKey = apiKey.trim()
        require(cleanedKey.isNotEmpty()) { "Google AI Studio API key is missing. Add it in Settings." }

        val base64Audio = Base64.encodeToString(wavAudioBytes, Base64.NO_WRAP)
        val systemInstructionText = buildString {
            append("You are an ultra-accurate real-time speech transcription engine. ")
            append("Transcribe ONLY the exact words spoken in the provided audio segment, in the language spoken. ")
            append("Output plain text with natural punctuation and capitalization. ")
            append("Do NOT add timestamps, speaker labels, markdown, quotes, explanations, or commentary. ")
            append("If the audio contains only silence, breathing, or background noise with no intelligible speech, output an empty string.")
        }

        val promptText = if (previousTailContext.isNotBlank()) {
            "Context immediately preceding this audio (do NOT repeat these words, only continue seamlessly): \"$previousTailContext\""
        } else {
            "Transcribe the spoken words in this audio segment:"
        }

        var includeThinkingBudget = modelOption.supportsThinkingBudget
        var lastError: Throwable? = null

        for (attempt in 0..MAX_RETRIES) {
            try {
                val payload = buildTranscriptionPayload(
                    systemInstructionText = systemInstructionText,
                    promptText = promptText,
                    base64Audio = base64Audio,
                    includeZeroThinkingBudget = includeThinkingBudget
                )

                val url = "$BASE_URL/models/${modelOption.modelId}:streamGenerateContent?alt=sse"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("x-goog-api-key", cleanedKey)
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                val emittedAny = executeStreamingRequest(request) { chunk ->
                    emit(chunk)
                }
                if (emittedAny || attempt >= 0) {
                    return@flow
                }
            } catch (e: GeminiApiException) {
                lastError = e
                // If the endpoint rejects thinkingConfig, retry immediately without it
                if (e.httpCode == 400 && includeThinkingBudget &&
                    e.message.contains("thinking", ignoreCase = true)
                ) {
                    includeThinkingBudget = false
                    continue
                }
                val retryable = e.httpCode == 429 || e.httpCode == 500 || e.httpCode == 503 || e.httpCode == 504
                if (retryable && attempt < MAX_RETRIES) {
                    delay(RETRY_DELAYS_MS[attempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)])
                    continue
                }
                throw e
            } catch (e: IOException) {
                lastError = e
                if (attempt < MAX_RETRIES) {
                    delay(RETRY_DELAYS_MS[attempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)])
                    continue
                }
                throw GeminiApiException(0, "Network error: ${e.localizedMessage ?: "connection lost"}")
            }
        }

        throw (lastError ?: GeminiApiException(500, "Transcription request failed after retries."))
    }.flowOn(Dispatchers.IO)

    private fun buildTranscriptionPayload(
        systemInstructionText: String,
        promptText: String,
        base64Audio: String,
        includeZeroThinkingBudget: Boolean
    ): JSONObject {
        return JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put("text", systemInstructionText)))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().apply {
                    put(JSONObject().put("text", promptText))
                    put(JSONObject().put("inlineData", JSONObject().apply {
                        put("mimeType", "audio/wav")
                        put("data", base64Audio)
                    }))
                })
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.0)
                if (includeZeroThinkingBudget) {
                    put("thinkingConfig", JSONObject().apply {
                        put("thinkingBudget", 0)
                    })
                }
            })
        }
    }

    private suspend fun executeStreamingRequest(
        request: Request,
        onChunk: suspend (TranscriptionStreamChunk) -> Unit
    ): Boolean {
        var emittedAny = false
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                throw GeminiApiException(response.code, parseApiErrorMessage(response.code, errBody))
            }

            val body = response.body ?: throw GeminiApiException(500, "Empty response stream from Gemini API")
            val contentType = response.header("Content-Type").orEmpty()

            if (!contentType.contains("event-stream", ignoreCase = true)) {
                val raw = body.string()
                val parsed = parseSseChunk(raw)
                if (parsed != null) {
                    onChunk(parsed)
                    emittedAny = true
                }
                return emittedAny
            }

            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                val dataBuffer = StringBuilder()
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val current = line ?: continue
                    if (current.startsWith("data:")) {
                        val jsonPart = current.removePrefix("data:").trim()
                        if (jsonPart.isNotEmpty() && jsonPart != "[DONE]") {
                            if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                            dataBuffer.append(jsonPart)
                        }
                    } else if (current.isBlank() && dataBuffer.isNotEmpty()) {
                        val parsed = parseSseChunk(dataBuffer.toString())
                        dataBuffer.clear()
                        if (parsed != null) {
                            onChunk(parsed)
                            emittedAny = true
                        }
                    }
                }
                if (dataBuffer.isNotEmpty()) {
                    val parsed = parseSseChunk(dataBuffer.toString())
                    dataBuffer.clear()
                    if (parsed != null) {
                        onChunk(parsed)
                        emittedAny = true
                    }
                }
            }
        }
        return emittedAny
    }

    suspend fun refineNoteWithPro(
        apiKey: String,
        noteText: String
    ): Pair<String, TokenUsage?> = withContext(Dispatchers.IO) {
        val cleanedKey = apiKey.trim()
        require(cleanedKey.isNotEmpty()) { "Google AI Studio API key is missing. Add it in Settings." }
        require(noteText.isNotBlank()) { "Note content is empty." }

        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().apply {
                put("parts", JSONArray().put(JSONObject().put(
                    "text",
                    "You are a precision editor. Clean up punctuation, capitalization, grammar, and paragraph breaks in the user's voice transcript or note without changing facts, language, tone, or meaning, and without adding conversational preamble. Return only the refined note text."
                )))
            })
            put("contents", JSONArray().put(JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", noteText)))
            }))
            put("generationConfig", JSONObject().apply {
                put("temperature", 0.2)
            })
        }

        val url = "$BASE_URL/models/${GeminiModelOption.GEMINI_4_HYDROGEN.modelId}:generateContent"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", cleanedKey)
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        var lastError: Throwable? = null
        for (attempt in 0..MAX_RETRIES) {
            try {
                httpClient.newCall(request).execute().use { response ->
                    val raw = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val err = GeminiApiException(response.code, parseApiErrorMessage(response.code, raw))
                        val retryable = err.httpCode == 429 || err.httpCode == 500 || err.httpCode == 503 || err.httpCode == 504
                        if (retryable && attempt < MAX_RETRIES) {
                            lastError = err
                        } else {
                            throw err
                        }
                    } else {
                        val json = JSONObject(raw)
                        val outText = extractTextFromResponseJson(json)
                        val usage = extractUsageMetadata(json)
                        if (outText.isBlank()) {
                            throw GeminiApiException(500, "Model returned empty refined output.")
                        }
                        return@withContext outText to usage
                    }
                }
            } catch (e: IOException) {
                lastError = e
                if (attempt >= MAX_RETRIES) {
                    throw GeminiApiException(0, "Network error: ${e.localizedMessage ?: "connection lost"}")
                }
            }
            delay(RETRY_DELAYS_MS[attempt.coerceAtMost(RETRY_DELAYS_MS.lastIndex)])
        }
        throw (lastError ?: GeminiApiException(500, "Refine request failed after retries."))
    }

    suspend fun runAdvancedHealthCheck(
        context: Context,
        apiKey: String,
        activeModel: GeminiModelOption,
        onProgress: (HealthCheckReport) -> Unit
    ): HealthCheckReport = withContext(Dispatchers.IO) {
        val cleanedKey = apiKey.trim()
        val steps = HealthCheckReport.defaultDiagnosticSteps().toMutableList()
        var verifiedContextLimit: Int? = null
        var totalMeasuredLatencyMs = 0L

        fun emitState(running: Boolean) {
            onProgress(
                HealthCheckReport(
                    isRunning = running,
                    steps = steps.toList(),
                    verifiedContextLimit = verifiedContextLimit,
                    totalLatencyMs = if (totalMeasuredLatencyMs > 0) totalMeasuredLatencyMs else null,
                    checkedAtMillis = if (!running) System.currentTimeMillis() else null
                )
            )
        }

        fun updateStep(id: String, status: DiagnosticStepStatus, detail: String, latencyMs: Long? = null) {
            val idx = steps.indexOfFirst { it.id == id }
            if (idx >= 0) {
                steps[idx] = steps[idx].copy(status = status, detail = detail, latencyMs = latencyMs)
            }
        }

        emitState(true)

        // Step 1: Network Connectivity + DNS check
        updateStep("network", DiagnosticStepStatus.RUNNING, "Checking active network and DNS resolution...")
        emitState(true)
        val networkStart = SystemClock.elapsedRealtime()
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val activeNetwork = cm?.activeNetwork
        val caps = cm?.getNetworkCapabilities(activeNetwork)
        val hasInternet = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        val isValidated = caps?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
        val transport = when {
            caps == null -> "None"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Cellular"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }

        if (!hasInternet) {
            updateStep("network", DiagnosticStepStatus.FAIL, "No active internet transport detected.")
            emitState(false)
            return@withContext HealthCheckReport(false, steps.toList(), null, null, System.currentTimeMillis())
        }

        val dnsResolved = try {
            InetAddress.getByName("generativelanguage.googleapis.com")
            true
        } catch (_: Exception) {
            false
        }
        val netElapsed = SystemClock.elapsedRealtime() - networkStart
        if (!dnsResolved) {
            updateStep("network", DiagnosticStepStatus.FAIL, "$transport active, but DNS lookup for generativelanguage.googleapis.com failed.", netElapsed)
            emitState(false)
            return@withContext HealthCheckReport(false, steps.toList(), null, netElapsed, System.currentTimeMillis())
        }
        updateStep(
            "network",
            if (isValidated) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN,
            "$transport transport online · DNS resolved",
            netElapsed
        )

        // Step 2: API Key Authentication
        updateStep("auth", DiagnosticStepStatus.RUNNING, "Verifying API key against Google AI Studio...")
        emitState(true)
        if (cleanedKey.isEmpty()) {
            updateStep("auth", DiagnosticStepStatus.FAIL, "No API key configured. Enter your Google AI Studio key above.")
            updateStep("model", DiagnosticStepStatus.FAIL, "Skipped due to missing API key")
            updateStep("latency", DiagnosticStepStatus.FAIL, "Skipped due to missing API key")
            updateStep("audio_stream", DiagnosticStepStatus.WARN, "API stream test skipped (no API key)")
            emitState(false)
            return@withContext HealthCheckReport(false, steps.toList(), null, netElapsed, System.currentTimeMillis())
        }

        val authStart = SystemClock.elapsedRealtime()
        var authPassed = false
        try {
            val req = Request.Builder()
                .url("$BASE_URL/models?pageSize=30")
                .addHeader("x-goog-api-key", cleanedKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = SystemClock.elapsedRealtime() - authStart
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val count = runCatching { JSONObject(bodyStr).optJSONArray("models")?.length() ?: 0 }.getOrDefault(0)
                    authPassed = true
                    updateStep("auth", DiagnosticStepStatus.PASS, "Authenticated · $count models accessible", elapsed)
                } else {
                    updateStep("auth", DiagnosticStepStatus.FAIL, parseApiErrorMessage(resp.code, bodyStr), elapsed)
                }
            }
        } catch (e: Exception) {
            updateStep("auth", DiagnosticStepStatus.FAIL, e.localizedMessage ?: "Auth request failed")
        }

        if (!authPassed) {
            updateStep("model", DiagnosticStepStatus.FAIL, "Blocked by authentication failure")
            updateStep("latency", DiagnosticStepStatus.FAIL, "Blocked by authentication failure")
            updateStep("audio_stream", DiagnosticStepStatus.WARN, "SSE stream skipped due to auth failure")
            emitState(false)
            return@withContext HealthCheckReport(false, steps.toList(), null, null, System.currentTimeMillis())
        }

        // Step 3: Active Model Availability
        updateStep("model", DiagnosticStepStatus.RUNNING, "Checking ${activeModel.displayName} endpoint...")
        emitState(true)
        val modelStart = SystemClock.elapsedRealtime()
        try {
            val req = Request.Builder()
                .url("$BASE_URL/models/${activeModel.modelId}")
                .addHeader("x-goog-api-key", cleanedKey)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = SystemClock.elapsedRealtime() - modelStart
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val json = JSONObject(bodyStr)
                    val inputLimit = json.optInt("inputTokenLimit", activeModel.defaultContextTokens)
                    val outputLimit = json.optInt("outputTokenLimit", 65536)
                    verifiedContextLimit = inputLimit
                    updateStep(
                        "model",
                        DiagnosticStepStatus.PASS,
                        "${activeModel.modelId} ready (${formatK(inputLimit)} in / ${formatK(outputLimit)} out)",
                        elapsed
                    )
                } else {
                    updateStep("model", DiagnosticStepStatus.FAIL, parseApiErrorMessage(resp.code, bodyStr), elapsed)
                }
            }
        } catch (e: Exception) {
            updateStep("model", DiagnosticStepStatus.FAIL, e.localizedMessage ?: "Model check failed")
        }

        // Step 4: Response Latency Check (clean payload without unsupported thinkingLevel)
        updateStep("latency", DiagnosticStepStatus.RUNNING, "Measuring ${activeModel.displayName} response latency...")
        emitState(true)
        val pingStart = SystemClock.elapsedRealtime()
        try {
            val pingPayload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK")))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.0)
                    put("maxOutputTokens", 8)
                })
            }
            val req = Request.Builder()
                .url("$BASE_URL/models/${activeModel.modelId}:generateContent")
                .addHeader("x-goog-api-key", cleanedKey)
                .addHeader("Content-Type", "application/json")
                .post(pingPayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val elapsed = SystemClock.elapsedRealtime() - pingStart
                totalMeasuredLatencyMs = elapsed
                val bodyStr = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val status = if (elapsed < 4500L) DiagnosticStepStatus.PASS else DiagnosticStepStatus.WARN
                    updateStep("latency", status, "${activeModel.displayName} responded in $elapsed ms", elapsed)
                } else {
                    updateStep("latency", DiagnosticStepStatus.FAIL, parseApiErrorMessage(resp.code, bodyStr), elapsed)
                }
            }
        } catch (e: Exception) {
            updateStep("latency", DiagnosticStepStatus.FAIL, e.localizedMessage ?: "Latency check failed")
        }

        // Step 5: Audio Hardware & SSE Streaming Readiness
        updateStep("audio_stream", DiagnosticStepStatus.RUNNING, "Verifying 16kHz PCM audio hardware and SSE stream...")
        emitState(true)
        val streamStart = SystemClock.elapsedRealtime()
        val hasMicPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        val minBuf = AudioRecord.getMinBufferSize(
            16000,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        val audioHardwareOk = minBuf > 0
        val noiseSuppAvailable = runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)

        var sseOk = false
        var sseDetail = ""
        try {
            val ssePayload = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("parts", JSONArray().put(JSONObject().put("text", "Say READY")))
                }))
                put("generationConfig", JSONObject().apply {
                    put("temperature", 0.0)
                    put("maxOutputTokens", 8)
                })
            }
            val req = Request.Builder()
                .url("$BASE_URL/models/${activeModel.modelId}:streamGenerateContent?alt=sse")
                .addHeader("x-goog-api-key", cleanedKey)
                .addHeader("Content-Type", "application/json")
                .post(ssePayload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val firstLine = resp.body?.byteStream()?.bufferedReader(Charsets.UTF_8)?.use { reader ->
                        var found = false
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            if (line?.startsWith("data:") == true) {
                                found = true
                                break
                            }
                        }
                        found
                    } ?: false
                    sseOk = firstLine
                    sseDetail = if (firstLine) "SSE stream active" else "SSE returned no chunks"
                } else {
                    sseDetail = parseApiErrorMessage(resp.code, resp.body?.string().orEmpty())
                }
            }
        } catch (e: Exception) {
            sseDetail = e.localizedMessage ?: "SSE stream failed"
        }

        val streamElapsed = SystemClock.elapsedRealtime() - streamStart
        val micSummary = buildString {
            append(if (hasMicPerm) "Mic granted" else "Mic permission needed")
            append(" · ")
            append(if (audioHardwareOk) "16kHz PCM ready" else "Audio buffer error")
            append(" · ")
            append(if (noiseSuppAvailable) "HW NS supported" else "SW gain active")
            append(" · ")
            append(sseDetail)
        }
        val audioStatus = when {
            !sseOk || !audioHardwareOk -> DiagnosticStepStatus.FAIL
            !hasMicPerm -> DiagnosticStepStatus.WARN
            else -> DiagnosticStepStatus.PASS
        }
        updateStep("audio_stream", audioStatus, micSummary, streamElapsed)

        val finalReport = HealthCheckReport(
            isRunning = false,
            steps = steps.toList(),
            verifiedContextLimit = verifiedContextLimit,
            totalLatencyMs = totalMeasuredLatencyMs.takeIf { it > 0 } ?: streamElapsed,
            checkedAtMillis = System.currentTimeMillis()
        )
        onProgress(finalReport)
        finalReport
    }

    private fun parseSseChunk(jsonString: String): TranscriptionStreamChunk? {
        return try {
            val json = JSONObject(jsonString)
            val embeddedError = json.optJSONObject("error")
            if (embeddedError != null) {
                val code = embeddedError.optInt("code", 500)
                val msg = embeddedError.optString("message", "Streaming API error")
                throw GeminiApiException(code, parseApiErrorMessage(code, jsonString).ifBlank { msg })
            }
            val delta = extractTextFromResponseJson(json)
            val usage = extractUsageMetadata(json)
            if (delta.isEmpty() && usage == null) null else TranscriptionStreamChunk(delta, usage)
        } catch (e: GeminiApiException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    private fun extractTextFromResponseJson(json: JSONObject): String {
        val candidates = json.optJSONArray("candidates") ?: return ""
        if (candidates.length() == 0) return ""
        val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
        val parts = content.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val part = parts.optJSONObject(i) ?: continue
            if (part.optBoolean("thought", false)) continue
            val text = part.optString("text", "")
            if (text.isNotEmpty()) sb.append(text)
        }
        return sb.toString()
    }

    private fun extractUsageMetadata(json: JSONObject): TokenUsage? {
        val meta = json.optJSONObject("usageMetadata") ?: return null
        val prompt = meta.optLong("promptTokenCount", 0L)
        val output = meta.optLong("candidatesTokenCount", 0L)
        val total = meta.optLong("totalTokenCount", prompt + output)
        if (prompt == 0L && output == 0L && total == 0L) return null
        return TokenUsage(prompt, output, total)
    }

    private fun parseApiErrorMessage(code: Int, rawBody: String): String {
        val apiMessage = runCatching {
            JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
        }.getOrDefault("")
        return when (code) {
            400 -> if (apiMessage.isNotBlank()) "Bad request (400): $apiMessage" else "Invalid request or API key format (HTTP 400)."
            401, 403 -> if (apiMessage.isNotBlank()) "Auth error ($code): $apiMessage" else "API key rejected or expired (HTTP $code)."
            404 -> if (apiMessage.isNotBlank()) "Model unavailable (404): $apiMessage" else "Selected Gemini model endpoint not found (HTTP 404)."
            429 -> "Rate limit or daily quota exceeded (HTTP 429)."
            500, 503, 504 -> "Google AI Studio temporarily busy (HTTP $code)."
            else -> if (apiMessage.isNotBlank()) "HTTP $code: $apiMessage" else "HTTP $code error from Gemini API."
        }
    }

    private fun formatK(tokens: Int): String {
        return when {
            tokens >= 1_000_000 -> "${tokens / 1_000_000}M"
            tokens >= 1_000 -> "${tokens / 1_000}K"
            else -> "$tokens"
        }
    }

    companion object {
        private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val MAX_RETRIES = 2
        private val RETRY_DELAYS_MS = longArrayOf(650L, 1500L)
    }
}
