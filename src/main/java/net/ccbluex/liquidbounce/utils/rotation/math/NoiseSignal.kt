/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/** One oscillator layer. Noise reads the simplex field; sinus reads a wrapped phase. */
class NoiseLayer {
    var type: String = "Noise"
    var strength: Double = 1.0
    var rate: Double = 1.0
    var frequency: Double = 1.0
    var stepMillis: Float = 50f
    var phaseOffset: Float = Random.nextFloat()
    var phase: Float = 0f
    fun step() {
        phase += if (type == "Noise") {
            rate.toFloat() * stepMillis / 4000f
        } else {
            frequency.toFloat() * stepMillis / 1000f
        }
        if (type != "Noise") {
            phase %= 1f
        }
    }

    fun sampleAt(offset: Float): Double {
        return if (type == "Noise") {
            SimplexField.noise(phase.toDouble(), offset.toDouble()).toDouble()
        } else {
            sin(phase * 2.0 * Math.PI + offset)
        }
    }
}

/** Maps layered noise into a closed interval. */
class IntervalSignal(
    var min: Double,
    var max: Double,
    var sharpness: Double? = null,
) {
    val layers = mutableListOf(NoiseLayer())

    fun step() = layers.forEach { it.step() }

    fun sample(offset: Float = 0f): Double {
        var weighted = 0.0
        var weight = 0.0
        for (layer in layers) {
            if (layer.strength == 0.0) continue
            weighted += layer.sampleAt(layer.phaseOffset + offset) * layer.strength
            weight += layer.strength
        }
        if (weight == 0.0) return 0.0
        var unit = weighted / weight * 0.5 + 0.5
        sharpness?.let { unit = unit.pow(it) }
        return min + (max - min) * unit
    }
}

/** Noise centered on zero, then shifted by a variance around a base value. */
class VarianceSignal(var variance: Double = 100.0, var varianceMax: Double = 100.0) {
    val layers = mutableListOf(NoiseLayer())

    fun step() = layers.forEach { it.step() }

    fun sample(offset: Float = 0f): Double {
        var weighted = 0.0
        var weight = 0.0
        for (layer in layers) {
            if (layer.strength == 0.0) continue
            weighted += layer.sampleAt(layer.phaseOffset + offset) * layer.strength
            weight += layer.strength
        }
        if (weight == 0.0) weight = 1.0
        return weighted / weight
    }

    fun sampleAround(center: Double, spread: Double) = sample() * spread * variance / varianceMax + center
}

class RandomizedSpan(var min: Double, var max: Double) {
    var last: Double = (min + max) / 2.0

    fun next(random: Random = Random.Default): Double {
        last = min + random.nextDouble() * (max - min)
        return last
    }

    fun nextInt(random: Random = Random.Default) = next(random).toInt()
}
