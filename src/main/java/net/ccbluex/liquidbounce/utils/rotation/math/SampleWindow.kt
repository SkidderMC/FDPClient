/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import kotlin.math.pow
import kotlin.math.sqrt

/** Fixed-size window of samples used by angle regression and overshoot accumulation. */
class SampleWindow(val maxSize: Int) {
    val samples = ArrayList<Double>(maxSize)

    fun add(value: Double) {
        samples.add(value)
        if (samples.size > maxSize) {
            samples.removeAt(0)
        }
    }

    fun clear() = samples.clear()

    fun isFull() = samples.size == maxSize

    fun sum() = samples.sum()

    fun mean() = if (samples.isEmpty()) Double.NaN else sum() / samples.size

    fun stdDev(): Double {
        if (samples.isEmpty()) return Double.NaN
        val center = mean()
        val variance = samples.sumOf { (it - center).pow(2) } / samples.size
        return sqrt(variance)
    }

    fun min() = samples.minOrNull() ?: Double.NaN

    fun max() = samples.maxOrNull() ?: Double.NaN

    fun covariance(other: SampleWindow): Double {
        if (other.samples.size != samples.size || samples.isEmpty()) return Double.NaN
        val otherMean = other.mean()
        val center = mean()
        var total = 0.0
        for (index in samples.indices) {
            total += (samples[index] - center) * (other.samples[index] - otherMean)
        }
        return total / samples.size
    }

    /** Ordinary least squares against the sample index, centered on the window. */
    fun linearRegression(): DoubleArray {
        val centerIndex = samples.size / 2.0 - 0.5
        val center = mean()
        var numerator = 0.0
        var denominator = 0.0
        for (index in samples.indices) {
            val offset = index - centerIndex
            numerator += offset * (samples[index] - center)
            denominator += offset * offset
        }
        val slope = if (denominator == 0.0) 0.0 else numerator / denominator
        return doubleArrayOf(slope, center - slope * centerIndex)
    }
}

fun SampleWindow.sumExcludingLast(count: Int): Double {
    if (samples.isEmpty()) return 0.0
    return samples.take((samples.size - count).coerceAtLeast(0)).sum()
}

fun SampleWindow.meanExcludingLast(count: Int) = sumExcludingLast(count) / (samples.size - count).coerceAtLeast(1)

fun SampleWindow.subWindow(from: Int, to: Int): SampleWindow {
    val window = SampleWindow(to - from + 1)
    for (index in from..to) window.add(samples[index])
    return window
}

fun SampleWindow.pearson(other: SampleWindow): Double {
    val deviation = stdDev() * other.stdDev()
    return if (deviation == 0.0) Double.NaN else covariance(other) / deviation
}
