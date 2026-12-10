package com.ondall.chromatictuner.audio

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Process
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Owns the microphone capture thread. Call start only after RECORD_AUDIO is granted.
 * The callback is invoked from the capture thread and must not touch Android UI directly.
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
    private val detector = YinPitchDetector(SAMPLE_RATE)
    @Volatile var noiseGate: Float = 0.006f

    private var recorder: AudioRecord? = null
    private var worker: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        worker = Thread({ captureLoop() }, "ChromaticAudio").apply {
            priority = Process.THREAD_PRIORITY_AUDIO
            start()
        }
    }

    private fun captureLoop() {
        var localRecorder: AudioRecord? = null
        try {
            val minBuffer = AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuffer <= 0) {
                onError("Микрофон недоступен на этом устройстве")
                running.set(false)
                return
            }

            localRecorder = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                maxOf(minBuffer * 2, WINDOW_SIZE * 4)
            )
            if (localRecorder.state != AudioRecord.STATE_INITIALIZED) {
                onError("Не удалось запустить аудиовход")
                running.set(false)
                return
            }

            recorder = localRecorder
            val input = ShortArray(HOP_SIZE)
            val window = FloatArray(WINDOW_SIZE)
            var filled = 0
            localRecorder.startRecording()

            while (running.get()) {
                val count = localRecorder.read(input, 0, input.size, AudioRecord.READ_BLOCKING)
                if (count < 0) {
                    onError("Ошибка чтения аудиосигнала ($count)")
                    break
                }
                if (count == 0) continue

                val converted = FloatArray(count)
                var energy = 0.0
                for (i in 0 until count) {
                    val value = input[i] / 32768f
                    converted[i] = value
                    energy += value * value
                }
                val blockRms = sqrt(energy / count).toFloat()

                if (count >= WINDOW_SIZE) {
                    converted.copyInto(window, 0, count - WINDOW_SIZE, count)
                    filled = WINDOW_SIZE
                } else {
                    val shift = minOf(count, WINDOW_SIZE)
                    System.arraycopy(window, shift, window, 0, WINDOW_SIZE - shift)
                    converted.copyInto(window, WINDOW_SIZE - shift, 0, shift)
                    filled = (filled + shift).coerceAtMost(WINDOW_SIZE)
                }

                if (filled == WINDOW_SIZE) {
                    if (blockRms < noiseGate) {
                        onPitch(null)
                    } else {
                        onPitch(detector.detect(window))
                    }
                }
            }
        } catch (_: SecurityException) {
            onError("Нет разрешения на использование микрофона")
        } catch (error: Exception) {
            onError(error.message ?: "Неизвестная ошибка аудиовхода")
        } finally {
            try {
                if (localRecorder?.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    localRecorder.stop()
                }
            } catch (_: Exception) {
            }
            localRecorder?.release()
            if (recorder === localRecorder) recorder = null
            running.set(false)
        }
    }

    fun stop() {
        running.set(false)
        try {
            recorder?.let {
                if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
            }
        } catch (_: Exception) {
        }
        worker?.join(350)
        worker = null
    }
}
