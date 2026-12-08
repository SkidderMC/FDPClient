/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.timing

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.config.FloatValue
import net.ccbluex.liquidbounce.config.RefreshableRangeValue
import kotlin.random.Random

class ClickDensitySpike(
    parent: Configurable,
    namePrefix: String,
    isSupported: () -> Boolean,
) {
    private val strength: FloatValue = parent.float("${namePrefix}Strength", 50f, 0f..100f) { isSupported() }
    private val time: RefreshableRangeValue = parent.refreshableRange("${namePrefix}Time", 50f..100f, 0f..200f) { isSupported() }

    fun strengthValue(): Double = strength.get().toDouble()

    fun sampleTimeMs(random: Random = Random.Default): Int {
        time.refresh(random)
        return time.sample.toInt().coerceAtLeast(0)
    }

    fun randomize(random: Random = Random.Default) {
        val range = strength.range
        strength.set(range.start + random.nextFloat() * (range.endInclusive - range.start))
        time.refresh(random)
    }
}

class ClickDensitySpikeBank(
    pressedGroup: Configurable,
    unpressedGroup: Configurable,
    isSupported: () -> Boolean,
    spikesPerGroup: Int = 4,
) {
    val pressed = (1..spikesPerGroup).map {
        ClickDensitySpike(pressedGroup, "Pressed$it", isSupported)
    }
    val unpressed = (1..spikesPerGroup).map {
        ClickDensitySpike(unpressedGroup, "Unpressed$it", isSupported)
    }

    fun sampleTotalAndPressedDelay(random: Random = Random.Default): Pair<Int, Int> {
        val pressedMs = sampleWeighted(pressed, random)
        val unpressedMs = sampleWeighted(unpressed, random)
        return (pressedMs + unpressedMs) to pressedMs
    }

    fun randomizeAll(random: Random = Random.Default) {
        pressed.forEach { it.randomize(random) }
        unpressed.forEach { it.randomize(random) }
    }

    private fun sampleWeighted(spikes: List<ClickDensitySpike>, random: Random): Int {
        val weight = spikes.sumOf { it.strengthValue() }
        if (weight <= 0.0) return 0
        var pick = random.nextDouble(weight)
        for (spike in spikes) {
            pick -= spike.strengthValue()
            if (pick <= 0.0) return spike.sampleTimeMs(random)
        }
        return spikes.last().sampleTimeMs(random)
    }
}