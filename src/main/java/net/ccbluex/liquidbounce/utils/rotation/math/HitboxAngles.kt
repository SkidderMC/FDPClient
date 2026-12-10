/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.sqrt

object HitboxAngles {
    fun pitchRange(origin: Vec3, box: AxisAlignedBB): DoubleArray {
        val pitches = corners(box).map { corner ->
            val delta = corner.subtract(origin)
            val horizontal = sqrt(delta.xCoord * delta.xCoord + delta.zCoord * delta.zCoord)
            MathHelper.clamp_double(-Math.toDegrees(atan2(delta.yCoord, horizontal)), -90.0, 90.0)
        }
        return minMax(pitches.toDoubleArray())
    }

    fun lerp(from: Double, to: Double, t: Double) = from + (to - from) * t

    fun lerpRange(bounds: DoubleArray, t: Double) = bounds[0] + (bounds[1] - bounds[0]) * t

    fun inverseLerp(bounds: DoubleArray, value: Double): Double {
        val span = bounds[1] - bounds[0]
        return if (span == 0.0) 0.5 else (value - bounds[0]) / span
    }

    fun normalizedPitch(box: AxisAlignedBB, origin: Vec3, pitch: Double): Double {
        val range = pitchRange(origin, box)
        return inverseLerp(range, pitch)
    }

    fun minMax(values: DoubleArray): DoubleArray {
        var low = 1000.0
        var high = -1000.0
        var lowIndex = 0
        var highIndex = 0
        values.forEachIndexed { index, value ->
            if (value < low) {
                low = value
                lowIndex = index
            }
            if (value > high) {
                high = value
                highIndex = index
            }
        }
        return doubleArrayOf(low, high, lowIndex.toDouble(), highIndex.toDouble())
    }

    internal fun corners(box: AxisAlignedBB) = listOf(
        Vec3(box.minX, box.minY, box.minZ), Vec3(box.minX, box.minY, box.maxZ),
        Vec3(box.maxX, box.minY, box.maxZ), Vec3(box.maxX, box.minY, box.minZ),
        Vec3(box.minX, box.maxY, box.minZ), Vec3(box.minX, box.maxY, box.maxZ),
        Vec3(box.maxX, box.maxY, box.maxZ), Vec3(box.maxX, box.maxY, box.minZ),
    )
}
