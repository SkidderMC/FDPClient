/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.killaura

import kotlin.random.Random

object RandomizedFloatSampler {
    fun sample(range: ClosedFloatingPointRange<Float>): Double {
        if (range.start >= range.endInclusive) return range.start.toDouble()
        val value = Random.nextDouble(range.start.toDouble(), range.endInclusive.toDouble())
        return value
    }
}