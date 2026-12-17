package com.example.service

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.sqrt

object WavEncoder {
    fun pcm16ToWav(pcmData: ByteArray, sampleRate: Int = 16000, channels: Int = 1): ByteArray {
        val byteRate = sampleRate * channels * 2
        val totalDataLen = pcmData.size + 36
        val header = ByteArray(44)

        // RIFF chunk
        header[0] = 'R'.code.toByte()
        header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte()
        header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, totalDataLen)
        header[8] = 'W'.code.toByte()
        header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte()
        header[11] = 'E'.code.toByte()

        // fmt subchunk
        header[12] = 'f'.code.toByte()
        header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte()
        header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16) // Subchunk1Size for PCM
        writeShortLE(header, 20, 1) // AudioFormat = 1 (PCM)
        writeShortLE(header, 22, channels.toShort())
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, byteRate)
        writeShortLE(header, 32, (channels * 2).toShort())
        writeShortLE(header, 34, 16) // BitsPerSample

        // data subchunk
        header[36] = 'd'.code.toByte()
        header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte()
        header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, pcmData.size)

        return header + pcmData
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value shr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value shr 16) and 0xFF).toByte()
        buf[offset + 3] = ((value shr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, value: Short) {
        val v = value.toInt()
        buf[offset] = (v and 0xFF).toByte()
        buf[offset + 1] = ((v shr 8) and 0xFF).toByte()
    }
}

class AudioRecorderEngine(
    private val scope: CoroutineScope
) {
    private var captureJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var agc: AutomaticGainControl? = null

    @Volatile
    private var sensitivityMultiplier: Float = 1.0f

    @Volatile
    private var noiseSuppressionEnabled: Boolean = true

    private val _amplitude = MutableStateFlow(0f)
    val amplitude: StateFlow<Float> = _amplitude.asStateFlow()

    val segmentChannel = Channel<ByteArray>(capacity = Channel.UNLIMITED)

    fun updateAudioSettings(sensitivity: Float, noiseSuppression: Boolean) {
        sensitivityMultiplier = sensitivity.coerceIn(0.5f, 2.5f)
        if (noiseSuppressionEnabled != noiseSuppression) {
            noiseSuppressionEnabled = noiseSuppression
            runCatching { noiseSuppressor?.enabled = noiseSuppression }
            runCatching { agc?.enabled = noiseSuppression }
        }
    }

    @SuppressLint("MissingPermission")
    fun start() {
        if (captureJob?.isActive == true) return

        val sampleRate = SAMPLE_RATE
        val minBufBytes = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(sampleRate / 5 * 2)

        val record = AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minBufBytes * 2
        )

        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("Microphone hardware failed to initialize.")
        }

        audioRecord = record

        runCatching {
            if (NoiseSuppressor.isAvailable()) {
                noiseSuppressor = NoiseSuppressor.create(record.audioSessionId)?.apply {
                    enabled = noiseSuppressionEnabled
                }
            }
            if (AutomaticGainControl.isAvailable()) {
                agc = AutomaticGainControl.create(record.audioSessionId)?.apply {
                    enabled = noiseSuppressionEnabled
                }
            }
        }

        record.startRecording()

        captureJob = scope.launch(Dispatchers.IO) {
            val readShorts = ShortArray(FRAME_SHORTS)
            val preRollFrames = ArrayDeque<ByteArray>(PRE_ROLL_MAX_FRAMES)
            val pcmBuffer = ByteArrayOutputStream(SAMPLE_RATE * 2 * 4)
            var speechDetectedInSegment = false
            var consecutiveSilenceMs = 0L
            var segmentDurationMs = 0L

            try {
                while (isActive && record.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    val readCount = record.read(readShorts, 0, readShorts.size)
                    if (readCount <= 0) continue

                    val gain = sensitivityMultiplier
                    var sumSquares = 0.0
                    val byteFrame = ByteArray(readCount * 2)

                    for (i in 0 until readCount) {
                        val amplified = (readShorts[i] * gain).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        sumSquares += amplified.toDouble() * amplified.toDouble()
                        byteFrame[i * 2] = (amplified and 0xFF).toByte()
                        byteFrame[i * 2 + 1] = ((amplified shr 8) and 0xFF).toByte()
                    }

                    val rms = sqrt(sumSquares / readCount)
                    val normalizedLevel = (rms / 7500.0).toFloat().coerceIn(0f, 1f)
                    _amplitude.value = normalizedLevel

                    val frameMs = (readCount * 1000L) / SAMPLE_RATE
                    val isSpeechFrame = rms >= VAD_RMS_THRESHOLD

                    if (!speechDetectedInSegment) {
                        if (isSpeechFrame) {
                            speechDetectedInSegment = true
                            consecutiveSilenceMs = 0L
                            // Flush rolling pre-roll so the first syllable is preserved cleanly
                            while (preRollFrames.isNotEmpty()) {
                                pcmBuffer.write(preRollFrames.removeFirst())
                            }
                            pcmBuffer.write(byteFrame)
                            segmentDurationMs += frameMs
                        } else {
                            if (preRollFrames.size >= PRE_ROLL_MAX_FRAMES) {
                                preRollFrames.removeFirst()
                            }
                            preRollFrames.addLast(byteFrame)
                        }
                    } else {
                        pcmBuffer.write(byteFrame)
                        segmentDurationMs += frameMs
                        if (isSpeechFrame) {
                            consecutiveSilenceMs = 0L
                        } else {
                            consecutiveSilenceMs += frameMs
                        }
                    }

                    val naturalPauseReady = speechDetectedInSegment &&
                        segmentDurationMs >= MIN_SEGMENT_WITH_PAUSE_MS &&
                        consecutiveSilenceMs >= PAUSE_FLUSH_MS

                    val maxSegmentReached = speechDetectedInSegment &&
                        segmentDurationMs >= MAX_SEGMENT_MS

                    if (naturalPauseReady || maxSegmentReached) {
                        val rawPcm = pcmBuffer.toByteArray()
                        pcmBuffer.reset()
                        preRollFrames.clear()
                        speechDetectedInSegment = false
                        consecutiveSilenceMs = 0L
                        segmentDurationMs = 0L
                        if (rawPcm.isNotEmpty()) {
                            segmentChannel.trySend(WavEncoder.pcm16ToWav(rawPcm, SAMPLE_RATE))
                        }
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Audio capture loop error", e)
            } finally {
                val remaining = pcmBuffer.toByteArray()
                if (speechDetectedInSegment && remaining.size >= MIN_FINAL_FLUSH_BYTES) {
                    segmentChannel.trySend(WavEncoder.pcm16ToWav(remaining, SAMPLE_RATE))
                }
                _amplitude.value = 0f
                releaseAudioHardware()
            }
        }
    }

    suspend fun stop() {
        runCatching { audioRecord?.stop() }
        captureJob?.cancelAndJoin()
        captureJob = null
        releaseAudioHardware()
        _amplitude.value = 0f
    }

    private fun releaseAudioHardware() {
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null
        runCatching { agc?.release() }
        agc = null
        runCatching { audioRecord?.release() }
        audioRecord = null
    }

    companion object {
        private const val TAG = "AudioRecorderEngine"
        private const val SAMPLE_RATE = 16000
        private const val FRAME_SHORTS = 800 // 50ms frames
        private const val VAD_RMS_THRESHOLD = 280.0
        private const val MIN_SEGMENT_WITH_PAUSE_MS = 1200L
        private const val PAUSE_FLUSH_MS = 650L
        private const val MAX_SEGMENT_MS = 4000L
        private const val PRE_ROLL_MAX_FRAMES = 8 // ~400ms rolling pre-roll
        private const val MIN_FINAL_FLUSH_BYTES = SAMPLE_RATE * 2 / 4 // 0.25s minimum flush
    }
}
