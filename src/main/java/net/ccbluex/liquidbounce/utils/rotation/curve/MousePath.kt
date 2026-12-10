/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.curve

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/**
 * Three mouse substeps per tick. Speed is a fraction of a full turn, matching the
 * sensitivity scale used when a mouse delta becomes degrees (delta * 0.15).
 */
class MousePath {
    var velocity: Vec2 = Vec2.ZERO

    fun reset() {
        velocity = Vec2.ZERO
    }

    fun step(yaw: Double, pitch: Double, goalYaw: Double, goalPitch: Double, speed: Double): Rotation {
        var currentYaw = yaw
        var currentPitch = pitch
        val capped = MathHelper.clamp_double(speed, 0.0, 1.0) * 8.0
        repeat(3) {
            val moved = advance(currentYaw, currentPitch, goalYaw, goalPitch, capped)
            currentYaw = moved.yaw.toDouble()
            currentPitch = moved.pitch.toDouble()
        }
        return Rotation(currentYaw.toFloat(), currentPitch.toFloat())
    }

    private fun advance(yaw: Double, pitch: Double, goalYaw: Double, goalPitch: Double, cap: Double): Rotation {
        val yawDelta = EntityDelta.yaw(yaw, goalYaw) / 0.15
        val pitchDelta = (goalPitch - pitch) / 0.15
        val desired = Vec2(yawDelta, pitchDelta)
        val length = desired.length()
        var change = if (length == 0.0) {
            Vec2.ZERO
        } else {
            val scale = min(length, cap) / length
            Vec2((desired.x - velocity.x) * scale, (desired.y - velocity.y) * scale)
        }
        if (!change.x.isFinite() || !change.y.isFinite()) {
            change = Vec2(0.01, 0.01)
        }
        change = flipIfOvershoot(velocity.x, change.x, desired.x, change)
        change = flipPitchIfOvershoot(velocity.y, change.y, desired.y, change)
        velocity = velocity.add(change)
        val nextYaw = MathHelper.wrapAngleTo180_double(yaw + velocity.x * 0.15)
        val nextPitch = MathHelper.clamp_double(pitch + velocity.y * 0.15, -90.0, 90.0)
        return Rotation(nextYaw.toFloat(), nextPitch.toFloat())
    }

    private fun flipIfOvershoot(speed: Double, step: Double, desired: Double, change: Vec2): Vec2 {
        if (sign(speed) != sign(step) || step == 0.0) return change
        val overshoot = -0.5 * (speed * speed / (step * step)) + speed * speed / abs(step)
        return if (overshoot > abs(desired)) change.copy(x = -change.x) else change
    }

    private fun flipPitchIfOvershoot(speed: Double, step: Double, desired: Double, change: Vec2): Vec2 {
        if (sign(speed) != sign(step) || step == 0.0) return change
        val overshoot = -0.5 * (speed * speed / (step * step)) + speed * speed / abs(step)
        return if (overshoot > abs(desired)) change.copy(y = -change.y) else change
    }
}

object EntityDelta {
    fun yaw(from: Double, to: Double) =
        net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds.signedDelta(from, to)
}

class Overshoot {
    private val misses = SampleBuffer(10)
    var bufferSize = 10
    var maxMissDegrees = 5.5
    var suppressionTicks = 0
    var suppressionLength = 0
    var applyAbsolute = false
    var applyToMouseSpeed = false
    private val strength = net.ccbluex.liquidbounce.utils.rotation.math.IntervalSignal(-1.0, 1.0, 1.0)

    fun multiplier(delta: Double): Double {
        strength.step()
        if (misses.maxSize != bufferSize) misses.resize(bufferSize)
        if (suppressionTicks > 0) {
            suppressionTicks--
            return 1.0
        }
        val factor = strength.sample() + 1.0
        val error = (delta - factor * delta) * 0.15
        misses.add(error)
        val accumulated = if (applyAbsolute) abs(misses.sum()) else misses.sum()
        if (accumulated >= maxMissDegrees) {
            misses.clear()
            suppressionTicks = suppressionLength
            if (suppressionTicks > 0) return 1.0
        }
        return factor
    }
}

private class SampleBuffer(var maxSize: Int) {
    private val values = ArrayList<Double>()

    fun resize(size: Int) {
        maxSize = size
        values.clear()
    }

    fun add(value: Double) {
        values.add(value)
        if (values.size > maxSize) values.removeAt(0)
    }

    fun sum() = values.sum()

    fun clear() = values.clear()
}

class Silence {
    var enabled = true
    var synchronizedWithCaller = false
    var keepTicking = true
    var silentOffTarget = false
    var silentTicks = 1
    var loudTicks = 4
    var strength = 1.0
    var decrease = 0.0
    private var remaining = 2
    private var silent = false
    private var decreaseNow = 0.0

    fun reset() {
        remaining = loudTicks.coerceAtLeast(2)
        silent = false
    }

    fun silenceOffTarget(onTarget: Boolean) = if (synchronizedWithCaller) onTarget else silentOffTarget

    fun keepTicking(onTarget: Boolean) = if (synchronizedWithCaller) onTarget else keepTicking

    fun factor(callerFactor: Double): Double {
        if (!enabled) return 0.0
        if (synchronizedWithCaller) return callerFactor
        if (remaining > 0) remaining--
        if (remaining == 0) {
            silent = !silent
            remaining = if (silent) silentTicks else loudTicks
            if (!silent && remaining == 0) {
                silent = true
                remaining = silentTicks
            }
            if (silent) decreaseNow = decrease
        }
        if (!silent || silentTicks == 0) return 0.0
        return (1.0 - remaining.toDouble() / silentTicks * decreaseNow) * strength
    }
}
