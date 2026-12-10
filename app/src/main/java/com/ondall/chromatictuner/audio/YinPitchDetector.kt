package com.ondall.chromatictuner.audio

import kotlin.math.abs
import kotlin.math.sqrt

data class PitchEstimate(
    val frequencyHz: Double,
    val clarity: Double,
    val rms: Double
)

/**
 * YIN fundamental-frequency detector for mono PCM samples in [-1, 1].
 * The analysis copy is decimated 2:1, keeping the useful guitar range while
 * reducing the amount of work on the real-time audio thread.
 */
class YinPitchDetector(
    private val sampleRate: Int = 44_100,
    private val minFrequency: Double = 38.0,
    private val maxFrequency: Double = 1_200.0,
    private val threshold: Double = 0.14
) {
    private val analysisRate = sampleRate / 2
    private val analysis = FloatArray(2_048)
    private val difference = DoubleArray(analysis.size / 2 + 1)
    private val normalized = DoubleArray(analysis.size / 2 + 1)

    fun detect(samples: FloatArray): PitchEstimate? {
        if (samples.size < analysis.size * 2) return null

        var energy = 0.0
        for (sample in samples) energy += sample * sample
        val rms = sqrt(energy / samples.size)
        if (rms < 0.0025) return null

        // Pair averaging is a simple anti-alias low-pass before 2:1 decimation.
        for (i in analysis.indices) {
            analysis[i] = (samples[i * 2] + samples[i * 2 + 1]) * 0.5f
        }

        val minTau = (analysisRate / maxFrequency).toInt().coerceAtLeast(2)
        val maxTau = (analysisRate / minFrequency).toInt()
            .coerceAtMost(analysis.size / 2)
        if (maxTau <= minTau) return null

        val compareLength = analysis.size - maxTau
        difference[0] = 0.0
        for (tau in minTau..maxTau) {
            var sum = 0.0
            var i = 0
            while (i < compareLength) {
                val delta = analysis[i].toDouble() - analysis[i + tau].toDouble()
                sum += delta * delta
                i++
            }
            difference[tau] = sum
        }

        normalized[0] = 1.0
        var runningSum = 0.0
        for (tau in 1..maxTau) {
            runningSum += difference[tau]
            normalized[tau] = if (runningSum > 0.0) {
                difference[tau] * tau / runningSum
            } else 1.0
        }

        var candidate = -1
        var tau = minTau
        while (tau <= maxTau) {
            if (normalized[tau] < threshold) {
                while (tau + 1 <= maxTau && normalized[tau + 1] < normalized[tau]) tau++
                candidate = tau
                break
            }
            tau++
        }

        if (candidate == -1) {
            var best = Double.POSITIVE_INFINITY
            for (index in minTau..maxTau) {
                if (normalized[index] < best) {
                    best = normalized[index]
                    candidate = index
                }
            }
            if (candidate == -1 || normalized[candidate] > 0.32) return null
        }

        val left = normalized[(candidate - 1).coerceAtLeast(minTau)]
        val center = normalized[candidate]
        val right = normalized[(candidate + 1).coerceAtMost(maxTau)]
        val denominator = 2.0 * (2.0 * center - right - left)
        val correction = if (abs(denominator) > 1e-12) {
            (right - left) / denominator
        } else 0.0
        val refinedTau = candidate + correction.coerceIn(-0.5, 0.5)
        val frequency = analysisRate / refinedTau
        if (!frequency.isFinite() || frequency !in minFrequency..maxFrequency) return null

        return PitchEstimate(
            frequencyHz = frequency,
            clarity = (1.0 - center).coerceIn(0.0, 1.0),
            rms = rms
        )
    }
}
