package com.ondall.chromatictuner.audio

import kotlin.math.abs
import kotlin.math.sqrt

data class PitchEstimate(
    val frequencyHz: Double,
    val clarity: Double,
    val rms: Double
)

/** YIN detector using Double precision and the active recorder sample rate. */
class YinPitchDetector(
    private val sampleRate: Int,
    private val minFrequency: Double = 38.0,
    private val maxFrequency: Double = 1_200.0,
    private val threshold: Double = 0.12,
    windowSize: Int = 4_096
) {
    private val analysis = DoubleArray(windowSize)
    private val difference = DoubleArray(windowSize / 2 + 1)
    private val normalized = DoubleArray(windowSize / 2 + 1)

    init {
        require(sampleRate > 0) { "Sample rate must be positive" }
        require(windowSize >= 2_048) { "Analysis window must contain at least 2048 samples" }
    }

    fun detect(samples: DoubleArray): PitchEstimate? {
        if (samples.size < analysis.size) return null

        var energy = 0.0
        for (i in analysis.indices) {
            val value = samples[i]
            analysis[i] = value
            energy += value * value
        }
        val rms = sqrt(energy / analysis.size)
        if (rms < 0.0025) return null

        val minTau = (sampleRate / maxFrequency).toInt().coerceAtLeast(2)
        val maxTau = (sampleRate / minFrequency).toInt().coerceAtMost(analysis.size / 2)
        if (maxTau <= minTau + 1) return null

        val compareLength = analysis.size - maxTau
        difference[0] = 0.0
        for (tau in 1..maxTau) {
            var sum = 0.0
            var i = 0
            while (i < compareLength) {
                val delta = analysis[i] - analysis[i + tau]
                sum += delta * delta
                i++
            }
            difference[tau] = sum
        }

        normalized[0] = 1.0
        var runningSum = 0.0
        for (tau in 1..maxTau) {
            runningSum += difference[tau]
            normalized[tau] = if (runningSum > 1e-20) {
                difference[tau] * tau / runningSum
            } else 1.0
        }

        var candidate = -1
        var tau = minTau
        while (tau <= maxTau) {
            if (normalized[tau] < threshold) {
                while (tau < maxTau && normalized[tau + 1] < normalized[tau]) tau++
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
            if (candidate == -1 || normalized[candidate] > 0.30) return null
        }

        // Parabolic vertex offset around the local minimum of the YIN curve.
        val leftIndex = (candidate - 1).coerceAtLeast(minTau)
        val rightIndex = (candidate + 1).coerceAtMost(maxTau)
        val left = normalized[leftIndex]
        val center = normalized[candidate]
        val right = normalized[rightIndex]
        val curvature = left - 2.0 * center + right
        val correction = if (leftIndex != candidate && rightIndex != candidate &&
            abs(curvature) > 1e-12
        ) {
            (0.5 * (left - right) / curvature).coerceIn(-0.5, 0.5)
        } else 0.0

        val refinedTau = candidate.toDouble() + correction
        if (refinedTau <= 0.0) return null
        val frequency = sampleRate.toDouble() / refinedTau
        if (!frequency.isFinite() || frequency !in minFrequency..maxFrequency) return null

        return PitchEstimate(
            frequencyHz = frequency,
            clarity = (1.0 - center).coerceIn(0.0, 1.0),
            rms = rms
        )
    }
}
