/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("MatchingDeclarationName")

package net.ccbluex.liquidbounce.utils.rotation.math

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.curve.DeltaCandidate
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

fun updateAngle(current: Float, target: Float, limit: Float): Float {
    val delta = MathHelper.wrapAngleTo180_float(target - current)
    return current + delta.coerceIn(-abs(limit), abs(limit))
}

class AccelSpan(val boost: Float, val slow: Float, val fast: Float, val carry: Float, val useCarry: Boolean)

fun accelerateAngle(current: Float, target: Float, limit: Float, speed: Float, span: AccelSpan): Float {
    val step = abs(speed)
    val middle = span.slow + (span.fast - span.slow) / 2f
    val remaining = updateAngle(current, target, 180f) - current
    val carried = if (span.useCarry) abs(span.carry) else 0f
    val ratio = abs(remaining / step.coerceAtLeast(1f))
    val gate = abs((step - carried) / middle)
    val next = step + if (ratio > gate) span.boost else -span.boost
    return updateAngle(current, target, next.coerceIn(0f, limit))
}

fun quantizeDelta(base: Float, delta: Float, sensitivity: Float): Float {
    val scaled = sensitivity * 0.6f + 0.2f
    val step = scaled * scaled * scaled * 8f
    if (step == 0f) return base + delta
    return (delta / 0.15f / step).toInt() * step * 0.15f + base
}

fun lerpYaw(from: Double, to: Double, t: Double): Double {
    var delta = MathHelper.wrapAngleTo180_double(to - from)
    if (delta > 180.0) delta -= 360.0
    if (delta < -180.0) delta += 360.0
    return MathHelper.wrapAngleTo180_double(from + delta * t)
}

fun lerpPitch(from: Double, to: Double, t: Double) = MathHelper.clamp_double(from + (to - from) * t, -90.0, 90.0)

fun angleBetween(first: Rotation, second: Rotation, third: Rotation): Double {
    val a = rotationDistance(second, third)
    val b = rotationDistance(first, second)
    val c = rotationDistance(first, third)
    if (a < 0.25 || b < 0.25 || c < 0.25) return 0.0
    val raw = acos(((a * a + b * b - c * c) / (2.0 * a * b)).coerceIn(-1.0, 1.0))
    return Math.toDegrees(raw)
}

fun diskCandidates(radius: Float, count: Int, random: Random = Random.Default): List<DeltaCandidate> {
    val samples = ArrayList<DeltaCandidate>(count + 1)
    samples.add(DeltaCandidate(0f, 0f, 0f))
    repeat(count) {
        val angle = random.nextDouble() * Math.PI * 2.0
        val reach = sqrt(random.nextDouble()) * radius
        val yaw = (cos(angle) * reach).toFloat()
        val pitch = (sin(angle) * reach).toFloat()
        samples.add(DeltaCandidate(yaw, pitch, sqrt(yaw * yaw + pitch * pitch.toDouble()).toFloat()))
    }
    return samples
}

private fun rotationDistance(from: Rotation, to: Rotation): Double {
    val yaw = from.yaw - to.yaw
    val pitch = from.pitch - to.pitch
    return sqrt(yaw * yaw + pitch * pitch.toDouble())
}
