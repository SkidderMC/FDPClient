/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.curve

import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.VarianceSignal
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.random.Random

data class MouseTrajectory(
    var targetDistance: Double,
    var currentVelocity: Double,
    var targetVelocity: Double,
    var deceleration: Double,
    var maxAcceleration: Double,
    var reverseDeceleration: Double,
    var stepSize: Double = 1.0,
)

data class MouseStep(val velocity: Double, val position: Double, val acceleration: Double)

data class MouseDelta(val noisy: Vec2, val base: Vec2, val reachedGoal: Boolean = false)

class BrakeLimits {
    var pre = 1.0
    var post = 1.0
    var postHigh = 1.0
    var highSpeedDegrees = 10.0
    var degreesPerStep = 0.15
}

fun simulateTrajectory(config: MouseTrajectory, limits: BrakeLimits): ArrayList<MouseStep> {
    val steps = ArrayList<MouseStep>()
    var travelled = 0.0
    val target = config.targetDistance
    var remaining = target
    var guard = 0
    while (remaining != 0.0 && guard < 1000) {
        guard++
        val moved = advanceTrajectory(config, limits, remaining, travelled, target)
        remaining = moved.remaining
        travelled = moved.travelled
        steps.add(moved.step)
    }
    return steps
}

private data class TrajectoryMove(val remaining: Double, val travelled: Double, val step: MouseStep)

private fun advanceTrajectory(
    config: MouseTrajectory,
    limits: BrakeLimits,
    remaining: Double,
    travelled: Double,
    target: Double,
): TrajectoryMove {
    val desired = (config.targetVelocity + sqrt(2.0 * config.deceleration * limits.pre * abs(remaining))) * sign(remaining) - config.currentVelocity
    val cap = accelerationCap(config, limits, remaining, desired)
    val accel = MathHelper.clamp_double(desired, -cap, cap)
    config.currentVelocity += accel * config.stepSize
    var nextRemaining = remaining - config.currentVelocity * config.stepSize
    var nextTravelled = travelled + config.currentVelocity * config.stepSize
    if (sign(nextRemaining) != sign(target)) {
        config.currentVelocity = config.targetVelocity * sign(target)
        nextRemaining = 0.0
        nextTravelled = target
    }
    val step = MouseStep(config.currentVelocity, nextTravelled, accel)
    if (abs(nextRemaining) > 180.0 / limits.degreesPerStep) {
        nextRemaining = (abs(nextRemaining) - 180.0 / limits.degreesPerStep) * -sign(nextRemaining)
    }
    return TrajectoryMove(nextRemaining, nextTravelled, step)
}

private fun accelerationCap(config: MouseTrajectory, limits: BrakeLimits, remaining: Double, desired: Double): Double {
    if (sign(remaining) != sign(config.currentVelocity)) {
        val fast = abs(config.currentVelocity) > limits.highSpeedDegrees / limits.degreesPerStep / 3.0
        val post = if (fast) limits.postHigh else limits.post
        return config.reverseDeceleration * post
    }
    if (sign(desired) != sign(remaining)) return Double.POSITIVE_INFINITY
    return config.maxAcceleration
}

fun solveAcceleration(steps: Int, config: MouseTrajectory, limits: BrakeLimits): MouseTrajectory {
    var low = 0.001
    var high = config.maxAcceleration
    var guard = 0
    while (guard < 100) {
        guard++
        val mid = 0.5 * (low + high)
        val size = simulateTrajectory(config.copy(maxAcceleration = mid, deceleration = mid), limits).size
        if (size < steps) high = mid else if (size > steps) low = mid else return config.copy(maxAcceleration = mid, deceleration = mid)
        if (abs(high - low) < 1.0E-9) break
    }
    val mid = 0.5 * (low + high)
    return config.copy(maxAcceleration = mid, deceleration = mid)
}

private fun stepAt(steps: List<MouseStep>, index: Int): MouseStep {
    if (steps.isEmpty() || index < 0) return MouseStep(0.0, 0.0, 0.0)
    if (index >= steps.size) return steps.last()
    return steps[index]
}

/** Mouse acceleration solved per axis, then mixed with a small cross-axis disturbance. */
@Suppress("TooManyFunctions")
class MouseSimulator {
    var velocity = Vec2.ZERO
    var baseAcceleration = 3.0
    val limits = BrakeLimits()
    var resyncStepThreshold = -1
    var disableNoiseNearTarget = false
    var onGoalReached: (() -> Unit)? = null
    var onResync: (() -> Unit)? = null
    private var capped = false
    private var cappedAcceleration = baseAcceleration
    private var previousYaw = 0.0
    private var previousPitch = 0.0
    private var lastYaw = 0.0
    private var lastPitch = 0.0
    private var resyncRate = 0.5
    private val resyncSpan = RandomizedSpan(0.4, 0.6)
    private val disturbance = VarianceSignal(0.2, 1.0)
    private val verticalOffset = Random.nextDouble(-200.0, 200.0).toFloat()
    private val horizontalOvershoot = Overshoot()
    private val verticalOvershoot = Overshoot()
    var extraSmoothing = false
    private val horizontalSmooth = RandomizedSpan(50.0, 50.0)
    private val verticalSmooth = RandomizedSpan(50.0, 50.0)

    fun effectiveAcceleration() = if (capped) minOf(baseAcceleration, cappedAcceleration) else baseAcceleration

    fun clearCap() {
        capped = false
    }

    fun setAcceleration(value: Double, cap: Boolean) {
        if (cap) {
            cappedAcceleration = value
            capped = true
        } else {
            baseAcceleration = value
        }
    }

    fun tick(yawError: () -> Double, pitchError: () -> Double, targetSpeed: Double, substeps: Int, onSubstep: (Int, Double, Double) -> Unit): MouseDelta {
        var noisy = Vec2.ZERO
        var base = Vec2.ZERO
        var reached = false
        for (index in 0 until substeps) {
            val delta = single(yawError() / limits.degreesPerStep - base.x, pitchError() / limits.degreesPerStep - base.y, targetSpeed, substeps - index)
            noisy = noisy.add(delta.noisy)
            base = base.add(delta.base)
            reached = reached || delta.reachedGoal
            onSubstep(index, noisy.x, noisy.y)
        }
        if (reached) {
            onGoalReached?.invoke()
            resyncStepThreshold = -1
        }
        return MouseDelta(noisy, base, reached)
    }

    fun single(yawDistance: Double, pitchDistance: Double, targetSpeed: Double, stepsLeft: Int): MouseDelta {
        val yawSpeed = if (sign(targetSpeed) != sign(yawDistance) && yawDistance != 0.0) 0.0 else abs(targetSpeed)
        val planned = planAxes(yawDistance, pitchDistance, yawSpeed)
        noteResync(planned.first.size, planned.second.size)
        val smoothed = smoothVelocities(planned.first, planned.second)
        return mix(planned.first, planned.second, smoothed, stepsLeft)
    }

    private fun planAxes(yawDistance: Double, pitchDistance: Double, yawSpeed: Double): Pair<ArrayList<MouseStep>, ArrayList<MouseStep>> {
        val accel = baseAcceleration
        var pitchSteps = simulateTrajectory(axisConfig(pitchDistance, velocity.y, 0.0, accel), limits)
        var yawConfig = solveAcceleration(pitchSteps.size, axisConfig(yawDistance, velocity.x, yawSpeed, accel), limits)
        var yawSteps = simulateTrajectory(yawConfig, limits)
        if (yawSteps.size > pitchSteps.size || yawConfig.maxAcceleration > accel) {
            yawSteps = simulateTrajectory(axisConfig(yawDistance, velocity.x, yawSpeed, accel), limits)
            pitchSteps = simulateTrajectory(solveAcceleration(yawSteps.size, axisConfig(pitchDistance, velocity.y, 0.0, accel), limits), limits)
        }
        return yawSteps to pitchSteps
    }

    private fun axisConfig(distance: Double, speed: Double, target: Double, accel: Double) =
        MouseTrajectory(distance, speed, target, accel, accel, accel)

    private fun noteResync(yawSteps: Int, pitchSteps: Int) {
        if (resyncStepThreshold >= yawSteps || resyncStepThreshold >= pitchSteps) {
            onResync?.invoke()
            resyncStepThreshold = -1
        }
        if (resyncStepThreshold == -1) {
            resyncStepThreshold = (maxOf(yawSteps, pitchSteps) * resyncRate).toInt()
            resyncRate = resyncSpan.next()
        }
    }

    private fun smoothVelocities(yawSteps: List<MouseStep>, pitchSteps: List<MouseStep>): Vec2 {
        var yaw = stepAt(yawSteps, 0).velocity
        var pitch = stepAt(pitchSteps, 0).velocity
        if (extraSmoothing) {
            yaw = damp(previousYaw, lastYaw, yaw, horizontalSmooth)
            pitch = damp(previousPitch, lastPitch, pitch, verticalSmooth)
        }
        previousYaw = lastYaw
        previousPitch = lastPitch
        lastYaw = yaw
        lastPitch = pitch
        return Vec2(yaw, pitch)
    }

    private fun damp(previous: Double, last: Double, next: Double, span: RandomizedSpan): Double {
        val sameWay = sign(previous) == sign(last) && sign(last) == sign(next)
        if (!sameWay || abs(previous) <= abs(last) || abs(next) <= abs(last)) return next
        return last + (next - last) * (1.0 - span.next() / 100.0)
    }

    private fun mix(yawSteps: List<MouseStep>, pitchSteps: List<MouseStep>, smoothed: Vec2, stepsLeft: Int): MouseDelta {
        disturbance.step()
        val scale = disturbance.variance / disturbance.varianceMax
        var yawNoise = disturbance.sample() * scale
        var pitchNoise = disturbance.sample(verticalOffset) * scale
        val raw = Vec2(stepAt(yawSteps, 0).position, stepAt(pitchSteps, 0).position)
        var yawScale = horizontalOvershoot.multiplier(raw.x)
        var pitchScale = verticalOvershoot.multiplier(raw.y)
        var yawVelocity = smoothed.x
        var pitchVelocity = smoothed.y
        if (horizontalOvershoot.applyToMouseSpeed) yawVelocity = (yawVelocity - velocity.x) * yawScale + velocity.x
        if (verticalOvershoot.applyToMouseSpeed) pitchVelocity = (pitchVelocity - velocity.y) * pitchScale + velocity.y
        val reached = yawSteps.size < 2 && pitchSteps.size < 2
        if (stepsLeft >= yawSteps.size && stepsLeft >= pitchSteps.size && disableNoiseNearTarget) {
            yawNoise = 0.0
            pitchNoise = 0.0
            yawScale = 1.0
            pitchScale = 1.0
        }
        velocity = Vec2(yawVelocity, pitchVelocity)
        val noisy = Vec2(raw.x * yawScale + raw.y * yawNoise, raw.y * pitchScale + raw.x * pitchNoise)
        return MouseDelta(noisy, raw, reached)
    }
}
