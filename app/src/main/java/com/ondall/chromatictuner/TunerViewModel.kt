package com.ondall.chromatictuner

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ondall.chromatictuner.audio.MicrophonePitchEngine
import com.ondall.chromatictuner.audio.PitchEstimate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.ln
import kotlin.math.roundToInt

data class TunerState(
    val isListening: Boolean = false,
    val note: String = "—",
    val octave: Int = 0,
    val frequencyHz: Double? = null,
    val targetHz: Double? = null,
    val cents: Double = 0.0,
    val clarity: Double = 0.0,
    val signalLevel: Double = 0.0,
    val a4Reference: Float = 440f,
    val locked: Boolean = false,
    val message: String = "Нажмите, чтобы начать",
    val error: String? = null
)

class TunerViewModel : ViewModel() {
    private val mutableState = MutableStateFlow(TunerState())
    val state: StateFlow<TunerState> = mutableState.asStateFlow()

    private val engine = MicrophonePitchEngine(
        onPitch = { estimate -> onPitch(estimate) },
        onError = { message ->
            viewModelScope.launch(Dispatchers.Main) {
                mutableState.value = mutableState.value.copy(
                    isListening = false,
                    error = message,
                    message = message
                )
            }
        }
    )

    private var smoothedFrequency: Double? = null
    private val recentCents = ArrayDeque<Double>()

    fun start() {
        if (mutableState.value.isListening) return
        smoothedFrequency = null
        recentCents.clear()
        val started = engine.start()
        mutableState.value = mutableState.value.copy(
            isListening = started,
            error = if (started) null else "Аудиовход ещё завершает предыдущий запуск",
            message = if (started) "Слушаю входящий сигнал" else "Подождите завершения аудиовхода"
        )
    }

    fun stop() {
        engine.stop()
        mutableState.value = mutableState.value.copy(
            isListening = false,
            message = "Ожидание сигнала"
        )
    }

    fun setA4(value: Float) {
        val calibrated = value.coerceIn(430f, 450f)
        mutableState.value = mutableState.value.copy(a4Reference = calibrated)
        smoothedFrequency?.let { updatePitch(it, mutableState.value.clarity, mutableState.value.signalLevel) }
    }

    fun setNoiseGate(value: Float) {
        engine.noiseGate = value.coerceIn(0.001f, 0.04f)
    }

    fun toggleLock() {
        mutableState.value = mutableState.value.copy(locked = !mutableState.value.locked)
    }

    private fun onPitch(estimate: PitchEstimate?) {
        viewModelScope.launch(Dispatchers.Main) {
            val current = mutableState.value
            if (estimate == null) {
                if (!current.locked) {
                    smoothedFrequency = null
                    mutableState.value = current.copy(
                        note = "—",
                        octave = 0,
                        frequencyHz = null,
                        targetHz = null,
                        cents = 0.0,
                        clarity = 0.0,
                        signalLevel = 0.0,
                        message = "Слушаю входящий сигнал"
                    )
                }
                return@launch
            }

            val previous = smoothedFrequency
            val smoothed = if (previous == null || kotlin.math.abs(estimate.frequencyHz - previous) / previous > 0.08) {
                estimate.frequencyHz
            } else {
                previous * 0.68 + estimate.frequencyHz * 0.32
            }
            smoothedFrequency = smoothed
            updatePitch(smoothed, estimate.clarity, estimate.rms.toDouble())
        }
    }

    private fun updatePitch(frequency: Double, clarity: Double, level: Double) {
        val a4 = mutableState.value.a4Reference.toDouble()
        val midi = (69.0 + 12.0 * ln(frequency / a4) / ln(2.0)).roundToInt()
        val target = a4 * Math.pow(2.0, (midi - 69) / 12.0)
        val cents = 1200.0 * ln(frequency / target) / ln(2.0)
        val names = arrayOf("C", "C♯", "D", "D♯", "E", "F", "F♯", "G", "G♯", "A", "A♯", "B")
        val note = names[Math.floorMod(midi, 12)]
        recentCents.addLast(cents)
        while (recentCents.size > 5) recentCents.removeFirst()
        val stableCents = recentCents.average()

        mutableState.value = mutableState.value.copy(
            note = note,
            octave = Math.floorDiv(midi, 12) - 1,
            frequencyHz = frequency,
            targetHz = target,
            cents = stableCents,
            clarity = clarity,
            signalLevel = level,
            message = when {
                clarity < 0.55 -> "Слабая уверенность — сыграйте чище"
                kotlin.math.abs(stableCents) <= 5.0 -> "Настроено"
                stableCents < 0 -> "Ниже ноты"
                else -> "Выше ноты"
            }
        )
    }

    override fun onCleared() {
        engine.stop()
        super.onCleared()
    }
}
