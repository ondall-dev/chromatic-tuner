package com.ondall.chromatictuner.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Captures mono PCM from AudioRecord and feeds a 4096-sample Double window
 * to the YIN detector. Capture and analysis run on a dedicated audio thread.
 */
class MicrophonePitchEngine(
    private val onPitch: (PitchEstimate?) -> Unit,
    private val onError: (String) -> Unit
) {
    companion object {
        const val SAMPLE_RATE = 44_100
        private const val WINDOW_SIZE = 4_096
        private const val HOP_SIZE = 1_024
    }

    private val running = AtomicBoolean(false)

    @Volatile
    var noiseGate: Float = 0.006f

    @Volatile
    private var recorder: AudioRecord? = null

    @Volatile
    private var worker: Thread? = null

    @Synchronized
    fun start(): Boolean {
        if (running.get() || worker?.isAlive == true) return false
        running.set(true)
        return try {
            worker = Thread({ captureLoop() }, "ChromaticAudio").apply { start() }
            true
        } catch (error: Exception) {
            running.set(false)
            worker = null
            onError(error.message ?: "Не удалось запустить аудиопоток")
            false
        }
    }

    private fun captureLoop() {
        var localRecorder: AudioRecord? = null
        try {
            Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO)
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) {
                throw IllegalStateException("Микрофон не поддерживает нужный формат аудио")
            }

            localRecorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, WINDOW_SIZE * 4)
            )
            if (localRecorder.state != AudioRecord.STATE_INITIALIZED) {
                throw IllegalStateException("Не удалось инициализировать микрофон")
            }

            // Read back the configured rate from the actual AudioRecord object.
            val actualSampleRate = localRecorder.sampleRate
            if (actualSampleRate <= 0) {
                throw IllegalStateException("Не удалось определить частоту дискретизации микрофона")
            }
            val detector = YinPitchDetector(
                sampleRate = actualSampleRate,
                windowSize = WINDOW_SIZE
            )

            recorder = localRecorder
            val input = ShortArray(HOP_SIZE)
            val window = DoubleArray(WINDOW_SIZE)
            var filled = 0

            localRecorder.startRecording()
            if (localRecorder.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                throw IllegalStateException("Аудиовход не перешёл в режим записи")
            }

            while (running.get()) {
                val count = localRecorder.read(input, 0, input.size, AudioRecord.READ_BLOCKING)
                if (count < 0) {
                    if (running.get()) onError("Ошибка чтения аудиосигнала ($count)")
                    break
                }
                if (count == 0) continue

                var energy = 0.0
                for (i in 0 until count) {
                    val sample = input[i].toDouble() / 32768.0
                    energy += sample * sample
                }
                val blockRms = sqrt(energy / count)

                val shift = minOf(count, WINDOW_SIZE)
                System.arraycopy(window, shift, window, 0, WINDOW_SIZE - shift)
                val sourceStart = count - shift
                val destinationStart = WINDOW_SIZE - shift
                for (i in 0 until shift) {
                    window[destinationStart + i] = input[sourceStart + i].toDouble() / 32768.0
                }
                filled = (filled + shift).coerceAtMost(WINDOW_SIZE)

                if (filled == WINDOW_SIZE) {
                    if (blockRms < noiseGate.toDouble()) {
                        onPitch(null)
                    } else {
                        onPitch(detector.detect(window))
                    }
                }
            }
        } catch (_: SecurityException) {
            onError("Нет разрешения на использование микрофона")
        } catch (error: Exception) {
            if (running.get()) onError(error.message ?: "Неизвестная ошибка аудиовхода")
        } finally {
            running.set(false)
            try {
                if (localRecorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    localRecorder.stop()
                }
            } catch (_: Exception) {
            }
            try {
                localRecorder?.release()
            } catch (_: Exception) {
            }
            if (recorder === localRecorder) recorder = null
            if (worker === Thread.currentThread()) worker = null
        }
    }

    @Synchronized
    fun stop() {
        running.set(false)
        val activeRecorder = recorder
        try {
            if (activeRecorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                activeRecorder.stop()
            }
        } catch (_: Exception) {
        }

        val activeWorker = worker
        if (activeWorker != null && activeWorker !== Thread.currentThread()) {
            try {
                activeWorker.join(350)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
    }
}
