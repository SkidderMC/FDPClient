/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min

object YawSpan {
    fun range(origin: Vec3, box: AxisAlignedBB) = expanded(origin, box, 0.0, Double.NaN)

    fun expanded(origin: Vec3, box: AxisAlignedBB, padding: Double, halfWidth: Double): DoubleArray {
        val extremes = extremes(origin, box)
        val interval = interval(extremes[0], extremes[1])
        val low = interval[0]
        val high = interval[1]
        return if (halfWidth.isFinite()) {
            val center = (high + low) / 2.0
            doubleArrayOf(center - halfWidth, center + halfWidth, extremes[2])
        } else {
            doubleArrayOf(low - padding, high + padding, extremes[2])
        }
    }

    fun interval(first: Double, second: Double): DoubleArray {
        var start = normalize(first)
        var end = normalize(second)
        if (abs(start - end) > 180.0) {
            if (start < end) start += 360.0 else end += 360.0
        }
        return doubleArrayOf(min(start, end), maxOf(start, end))
    }

    fun shortest(first: Double, second: Double): Double {
        val delta = abs(first - second) % 360.0
        return min(delta, 360.0 - delta)
    }

    fun position(start: Double, end: Double, angle: Double): Double {
        val wrapped = normalize(angle)
        val toStart = shortest(wrapped, normalize(start))
        val span = shortest(normalize(start), normalize(end))
        val toEnd = shortest(normalize(end), wrapped)
        var ratio = toStart / (end - start)
        if (!ratio.isFinite()) ratio = 0.5
        if (toEnd > span) ratio = -ratio
        return ratio
    }

    fun positionInBox(box: AxisAlignedBB, origin: Vec3, yaw: Double): Double {
        val span = range(origin, box)
        return position(span[0], span[1], yaw)
    }

    private fun normalize(angle: Double): Double {
        var wrapped = angle % 360.0
        if (wrapped < 0.0) wrapped += 360.0
        if (wrapped >= 360.0) wrapped -= 360.0
        return wrapped
    }

    private fun extremes(origin: Vec3, box: AxisAlignedBB): DoubleArray {
        val yaws = HitboxAngles.corners(box).take(4).map { corner ->
            val delta = corner.subtract(origin)
            Math.toDegrees(atan2(delta.zCoord, delta.xCoord))
        }.toDoubleArray()
        var widest = 0.0
        var first = Double.NaN
        var second = Double.NaN
        var packed = -1
        for (left in yaws.indices) {
            for (right in yaws.indices) {
                if (left == right) continue
                val span = shortest(yaws[left], yaws[right])
                if (span > widest) {
                    widest = span
                    first = yaws[left]
                    second = yaws[right]
                    packed = (left shl 4) or right
                }
            }
        }
        return doubleArrayOf(first - 90.0, second - 90.0, packed.toDouble())
    }
}
