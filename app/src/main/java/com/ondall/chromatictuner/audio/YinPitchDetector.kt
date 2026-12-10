package com.ondall.chromatictuner.audio

import kotlin.math.abs
import kotlin.math.sqrt

data class PitchEstimate(
    val frequencyHz: Double,
    val clarity: Double,
    val rms: Double
)

/**
 * YIN fundamental-frequency detector.
 * Works on mono floating-point PCM samples in the range [-1, 1].
 */
class YinPitchDetector(
    private val sampleRate: Int = 44_100,
    private val minFrequency: Double = 38.0,
    private val maxFrequency: Double = 1_200.0,
    private val threshold: Double = 0.14
) {
    fun detect(samples: FloatArray): PitchEstimate? {
        if (samples.size < 2_048) return null

        var energy = 0.0
        for (sample in samples) energy += sample * sample
        val rms = sqrt(energy / samples.size)
        if (rms < 0.0025) return null

        val minTau = (sampleRate / maxFrequency).toInt().coerceAtLeast(2)
        val maxTau = (sampleRate / minFrequency).toInt()
            .coerceAtMost(samples.size / 2)
        if (maxTau <= minTau) return null

        val difference = DoubleArray(maxTau + 1)
        val compareLength = samples.size - maxTau
        for (tau in minTau..maxTau) {
            var sum = 0.0
            var i = 0
            while (i < compareLength) {
                val delta = samples[i].toDouble() - samples[i + tau].toDouble()
                sum += delta * delta
                i++
            }
            difference[tau] = sum
        }

        val normalized = DoubleArray(maxTau + 1)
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
                while (tau + 1 <= maxTau && normalized[tau + 1] < normalized[tau]) {
                    tau++
                }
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
        val frequency = sampleRate / refinedTau
        if (!frequency.isFinite() || frequency !in minFrequency..maxFrequency) return null

        return PitchEstimate(
            frequencyHz = frequency,
            clarity = (1.0 - center).coerceIn(0.0, 1.0),
            rms = rms
        )
    }
}
