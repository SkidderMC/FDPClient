/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.curve

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.SimplexField
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.perpendicular
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.min
import kotlin.math.sign
import kotlin.random.Random

class StepPose(val velocity: Vec2, val yaw: Double, val pitch: Double, val focus: Vec2, val end: Vec2)

class KinematicState(velocity: Vec2, yaw: Double, pitch: Double) {
    var angularVelocity = velocity
    var yaw = MathHelper.wrapAngleTo180_double(yaw)
    var pitch = MathHelper.clamp_double(pitch, -90.0, 90.0)
    var createdTick = 0
    var targetYawBounds: DoubleArray? = null

    fun setAngles(nextYaw: Double, nextPitch: Double) {
        yaw = MathHelper.wrapAngleTo180_double(nextYaw)
        pitch = nextPitch
    }
}

class BezierStepper {
    var adaptCurve = false
    var aimSpeed = 8.0
    var preDeceleration = 1.0
    var postDeceleration = 1.0
    private val random = Random.Default

    fun step(state: KinematicState, curve: BezierPath, lead: Double): KinematicState {
        val nearest = nearestPoint(state, curve)
        if (adaptCurve) curve.setProgress((nearest.second + 1.0 / (curve.durationTicks + 1)).coerceIn(0.0, 1.0))
        return integrate(state, nearest.first, curve.evaluate(1.0), curve, lead)
    }

    private fun nearestPoint(state: KinematicState, curve: BezierPath): Pair<Vec2, Double> {
        var best = curve.evaluate(curve.progress.coerceIn(0.0, 1.0))
        var bestDistance = Double.POSITIVE_INFINITY
        var progress = curve.progress
        var cursor = curve.progress
        while (cursor <= 1.0) {
            val point = curve.evaluate(cursor)
            val yaw = EntityBounds.signedDelta(state.yaw, point.x)
            val pitch = state.pitch - point.y
            val distance = yaw * yaw + pitch * pitch
            if (distance < bestDistance) {
                best = point
                bestDistance = distance
                progress = cursor
            }
            cursor += 0.01
        }
        return best to progress
    }

    private fun integrate(state: KinematicState, focus: Vec2, end: Vec2, curve: BezierPath, lead: Double): KinematicState {
        var velocity = state.angularVelocity
        var yaw = state.yaw
        var pitch = state.pitch
        val yawSign = sign(EntityBounds.signedDelta(yaw, MathHelper.wrapAngleTo180_double(focus.x)))
        val pitchSign = sign(MathHelper.clamp_double(focus.y, -90.0, 90.0) - pitch)
        var yawLocked = false
        var pitchLocked = false
        repeat(3) {
            val moved = substep(StepPose(velocity, yaw, pitch, focus, end), curve, lead, yawLocked, pitchLocked)
            velocity = moved.angularVelocity
            if (!yawLocked) yaw = moved.yaw
            if (!pitchLocked) pitch = moved.pitch
            if (!yawLocked && sign(EntityBounds.signedDelta(yaw, MathHelper.wrapAngleTo180_double(focus.x))) != yawSign && !curve.stationary) {
                yaw = MathHelper.wrapAngleTo180_double(focus.x)
                yawLocked = true
            }
            if (!pitchLocked && sign(MathHelper.clamp_double(focus.y, -90.0, 90.0) - pitch) != pitchSign && !curve.stationary) {
                pitch = MathHelper.clamp_double(focus.y, -90.0, 90.0)
                pitchLocked = true
            }
        }
        return KinematicState(velocity, yaw, pitch)
    }

    private fun substep(pose: StepPose, curve: BezierPath, lead: Double, yawLocked: Boolean, pitchLocked: Boolean): KinematicState {
        val focusYaw = MathHelper.wrapAngleTo180_double(pose.focus.x)
        val focusPitch = MathHelper.clamp_double(pose.focus.y, -90.0, 90.0)
        var yawDelta = EntityBounds.signedDelta(pose.yaw, focusYaw) / 0.15
        var pitchDelta = (focusPitch - pose.pitch) / 0.15
        if (curve.stationary) {
            yawDelta = 0.0
            pitchDelta = 0.0
        }
        val yawCap = (if (sign(yawDelta) != sign(pose.velocity.x)) aimSpeed * postDeceleration else aimSpeed) * (random.nextDouble() * 0.2 + 0.8)
        val pitchCap = (if (sign(pitchDelta) != sign(pose.velocity.y)) aimSpeed * postDeceleration else aimSpeed) * (random.nextDouble() * 0.2 + 0.8)
        val leadSpeed = if (sign(lead) == sign(yawDelta)) abs(lead) / 0.15 / 3.0 else 0.0
        val yawChange = MathHelper.clamp_double(leadSpeed * sign(yawDelta) - pose.velocity.x, -yawCap, yawCap)
        val pitchLimit = min(abs(pitchDelta), abs(pose.end.y))
        val pitchChange = MathHelper.clamp_double(sign(pitchDelta) * pitchLimit - pose.velocity.y, -pitchCap, pitchCap)
        val next = Vec2(pose.velocity.x + if (yawLocked) 0.0 else yawChange, pose.velocity.y + if (pitchLocked) 0.0 else pitchChange)
        val nextYaw = MathHelper.wrapAngleTo180_double(pose.yaw + next.x * 0.15)
        val nextPitch = MathHelper.clamp_double(pose.pitch + next.y * 0.15, -90.0, 90.0)
        return KinematicState(next, nextYaw, nextPitch)
    }
}

class CurveAim {
    var minLookahead = 4
    var orthogonal = 0.35
    private val random = Random.Default
    private var active: BezierPath? = null
    private val stepper = BezierStepper()

    fun curve(yawBounds: DoubleArray, pitchBounds: DoubleArray, state: KinematicState): KinematicState {
        active = build(state, yawBounds, pitchBounds)
        return stepper.step(state, active!!, 0.0)
    }

    private fun build(state: KinematicState, yawBounds: DoubleArray, pitchBounds: DoubleArray): BezierPath {
        val start = Vec2(state.yaw, state.pitch)
        val center = Vec2(
            MathHelper.wrapAngleTo180_double(yawBounds[0] + (yawBounds[1] - yawBounds[0]) * 0.5),
            pitchBounds[0] + (pitchBounds[1] - pitchBounds[0]) * 0.5,
        )
        val delta = Vec2(EntityBounds.signedDelta(start.x, center.x), center.y - start.y)
        val side = delta.perpendicular().normalize().scale(random.nextDouble() * orthogonal * delta.length())
        val path = BezierPath()
        path.points.add(start)
        path.points.add(start.add(delta.scale(0.5).add(side)))
        path.points.add(start.add(delta))
        path.durationTicks = minLookahead
        path.setProgress(1.0 / (minLookahead + 1))
        return path
    }
}

class DynamicAim {
    var minReaction = 2
    var maxReaction = 3
    var aimSpeed = 6.0
    var preDeceleration = 1.0
    var postDeceleration = 1.0
    var applyJitter = false
    private var state: KinematicState? = null
    private var reactionTick = 0
    private var lastTick = -1

    fun turn(playerTick: Int, current: Rotation, yawBounds: DoubleArray, pitch: Double): Rotation {
        if (lastTick != playerTick - 1 || state == null) {
            reactionTick = playerTick - minReaction
            state = KinematicState(Vec2.ZERO, current.yaw.toDouble(), current.pitch.toDouble())
        }
        if (playerTick - reactionTick > maxReaction) reactionTick = playerTick - minReaction
        lastTick = playerTick
        val center = yawBounds[0] + (yawBounds[1] - yawBounds[0]) * 0.5
        val goalYaw = MathHelper.wrapAngleTo180_double(center + simplexJitter(playerTick * 0.07f) * 0.8)
        val stepped = chase(state!!, goalYaw, pitch)
        state = stepped
        val jitter = if (applyJitter) Random.nextDouble(-2.0, 2.0) else 0.0
        return Rotation(MathHelper.wrapAngleTo180_float((stepped.yaw + jitter).toFloat()), (stepped.pitch + jitter).toFloat())
    }

    private fun chase(current: KinematicState, goalYaw: Double, goalPitch: Double): KinematicState {
        var velocity = current.angularVelocity
        var yaw = current.yaw
        var pitch = current.pitch
        val yawCap = aimSpeed * preDeceleration
        val pitchCap = aimSpeed * postDeceleration
        repeat(3) {
            val yawError = EntityBounds.signedDelta(yaw, goalYaw) / 0.15
            val pitchError = (goalPitch - pitch) / 0.15
            velocity = Vec2(
                velocity.x + MathHelper.clamp_double(yawError - velocity.x, -yawCap, yawCap),
                velocity.y + MathHelper.clamp_double(pitchError - velocity.y, -pitchCap, pitchCap),
            )
            yaw = MathHelper.wrapAngleTo180_double(yaw + velocity.x * 0.15)
            pitch = MathHelper.clamp_double(pitch + velocity.y * 0.15, -90.0, 90.0)
        }
        return KinematicState(velocity, yaw, pitch)
    }
}

class PatternCurve(val yaw: List<Double>, val pitch: List<Double>, val name: String) {
    var yawIndex = 0.0
    var pitchIndex = 0.0

    fun sampleYaw(index: Double) = blend(yaw, index)

    fun samplePitch(index: Double) = blend(pitch, index)

    fun randomize() {
        yawIndex = if (yaw.size < 2) 0.0 else Random.nextDouble(0.0, (yaw.size - 1).toDouble())
        pitchIndex = if (pitch.size < 2) 0.0 else Random.nextDouble(0.0, (pitch.size - 1).toDouble())
    }

    private fun blend(samples: List<Double>, index: Double): Double {
        if (samples.isEmpty()) return 0.0
        val low = index.toInt().coerceIn(0, samples.lastIndex)
        val high = (low + 1).coerceAtMost(samples.lastIndex)
        val fraction = index - index.toInt()
        return samples[low] + (samples[high] - samples[low]) * fraction
    }
}

class PatternBank {
    private val patterns = HashMap<String, PatternCurve>()

    fun add(curve: PatternCurve) {
        patterns[curve.name.lowercase()] = curve
    }

    fun get(name: String) = patterns[name.lowercase()]

    fun recorded(name: String, count: Int): PatternCurve {
        val yaw = List(count) { kotlin.math.sin(it / 6.0) * 8.0 }
        val pitch = List(count) { kotlin.math.cos(it / 7.0) * 3.0 }
        val curve = PatternCurve(yaw, pitch, name)
        add(curve)
        return curve
    }
}

class DeltaCandidate(val yawDelta: Float, val pitchDelta: Float, val deviation: Float) {
    var hits = 0

    fun distance(from: Rotation, to: Rotation): Double {
        val yaw = from.yaw - to.yaw
        val pitch = from.pitch - to.pitch
        return Math.sqrt((yaw * yaw + pitch * pitch).toDouble())
    }

    fun exceeds(yaw: Double, pitch: Double) = abs(yawDelta) > yaw && abs(pitchDelta) > pitch
}

class DeltaWatch {
    private var cooldown = 8
    private var wait = 0
    private var yawTotal = 0.0
    private var pitchTotal = 0.0

    fun filter(previous: Rotation, current: Rotation, target: Rotation): Rotation {
        if (wait < cooldown) {
            wait++
            yawTotal = 0.0
            pitchTotal = 0.0
            return current
        }
        val step = Vec2((current.yaw - previous.yaw).toDouble(), (current.pitch - previous.pitch).toDouble())
        if (step.length() < 1.0) return current
        yawTotal += step.x
        pitchTotal += step.y
        val reset = abs(yawTotal) > 360.0 || abs(pitchTotal) > 180.0 || abs(yawTotal) > 90.0 && abs(target.yaw - current.yaw) < 90.0
        if (reset) {
            wait = 0
            cooldown = Random.nextInt(6, 10)
        }
        return Rotation(0f, 0f)
    }
}

fun simplexJitter(phase: Float): Double = abs(SimplexField.noise(phase.toDouble(), 1.1).toDouble())

class MouseTarget(val x: Int, val y: Int, val elapsedMs: Int, val tickMs: Long)

class MouseAccum(val appliedX: Int, val appliedY: Int, val accumulatedX: Double, val accumulatedY: Double)

fun mouseFrame(target: MouseTarget, accum: MouseAccum): IntArray {
    if (target.tickMs <= 10L || target.x == 0 && target.y == 0) return intArrayOf(0, 0, 0, 0)
    val nextX = accum.accumulatedX + target.x.toDouble() / target.tickMs * target.elapsedMs
    val nextY = accum.accumulatedY + target.y.toDouble() / target.tickMs * target.elapsedMs
    val stepX = Math.round(nextX - accum.appliedX).toInt()
    val stepY = Math.round(nextY - accum.appliedY).toInt()
    return intArrayOf(stepX, stepY, accum.appliedX + stepX, accum.appliedY + stepY)
}

enum class MoveFix { NONE, DEFAULT, ADVANCED }

class TurnKeeper {
    var currentYaw = 0f
    var currentPitch = 0f
    var previousYaw = 0f
    var previousPitch = 0f
    var priority = 0
    var owner: String? = null

    fun request(yaw: Float, pitch: Float, nextPriority: Int, nextOwner: String) {
        if (nextPriority < priority && owner != null && owner != nextOwner) return
        previousYaw = currentYaw
        previousPitch = currentPitch
        currentYaw = MathHelper.wrapAngleTo180_float(yaw)
        currentPitch = pitch.coerceIn(-90f, 90f)
        priority = nextPriority
        owner = nextOwner
    }

    fun clear() {
        owner = null
        priority = 0
    }
}

class SpotTrack(private val entity: EntityLivingBase) {
    var x = entity.posX
    var y = entity.posY
    var z = entity.posZ
    var lastX = x
    var lastY = y
    var lastZ = z

    fun update(partial: Double) {
        val previous = EntityBounds.interpolated(entity, 0f)
        val now = EntityBounds.interpolated(entity, 1f)
        val spanX = now.xCoord - previous.xCoord
        val spanY = now.yCoord - previous.yCoord
        val spanZ = now.zCoord - previous.zCoord
        var lead = partial
        if (spanX != 0.0) lead = maxOf(lead, ((x - previous.xCoord) / spanX).finiteOr(0.0))
        lastX = x
        lastY = y
        lastZ = z
        x = MathHelper.clamp_double(previous.xCoord + spanX * lead, now.xCoord - 1.0, now.xCoord + 1.0)
        y = MathHelper.clamp_double(previous.yCoord + spanY * lead, now.yCoord - 1.0, now.yCoord + 1.0)
        z = MathHelper.clamp_double(previous.zCoord + spanZ * lead, now.zCoord - 1.0, now.zCoord + 1.0)
    }

    fun position() = net.minecraft.util.Vec3(x, y, z)

    private fun Double.finiteOr(fallback: Double) = if (isFinite()) this else fallback
}

class LeadSolver {
    var minTicks = 4
    var maxTicks = 5
    var minSpeed = 20.0
    var maxSpeed = 30.0

    fun aim(target: EntityLivingBase, current: Rotation): Rotation {
        val lead = averageLead(target, minTicks, maxTicks)
        val eyes = EntityBounds.interpolated(target, 1f)
        val box = EntityBounds.boxAt(target, lead, true)
        val point = net.ccbluex.liquidbounce.utils.rotation.aim.clampToBox(eyes, box).subtract(eyes)
        val yaw = Math.toDegrees(atan2(point.zCoord, point.xCoord)) - 90.0
        val horizontal = kotlin.math.hypot(point.xCoord, point.zCoord)
        val pitch = -Math.toDegrees(atan2(point.yCoord, horizontal))
        val speed = minSpeed + Random.nextDouble() * (maxSpeed - minSpeed)
        var steppedYaw = stepAxis(current.yaw.toDouble(), yaw, speed)
        val steppedPitch = stepAxis(current.pitch.toDouble(), pitch, speed)
        val yawDelta = steppedYaw - current.yaw
        val pitchDelta = steppedPitch - current.pitch
        if (abs(yawDelta) < 0.05 && abs(pitchDelta) > 1.0) steppedYaw += if (pitchDelta > 0.0) 0.4 else -0.4
        return Rotation(MathHelper.wrapAngleTo180_float(steppedYaw.toFloat()), steppedPitch.toFloat().coerceIn(-90f, 90f))
    }

    private fun averageLead(target: EntityLivingBase, from: Int, to: Int): net.minecraft.util.Vec3 {
        var sum = net.minecraft.util.Vec3(0.0, 0.0, 0.0)
        val count = (to - from + 1).coerceAtLeast(1)
        for (tick in from..to) {
            val point = net.ccbluex.liquidbounce.utils.rotation.aim.clampedPoint(
                net.ccbluex.liquidbounce.utils.rotation.aim.extrapolate(EntityBounds.interpolated(target, 1f), net.minecraft.util.Vec3(target.motionX, target.motionY, target.motionZ), tick.coerceAtLeast(1)),
                tick - 1,
            )
            sum = sum.addVector(point.xCoord / count, point.yCoord / count, point.zCoord / count)
        }
        return sum
    }

    private fun stepAxis(from: Double, to: Double, speed: Double): Double {
        val delta = EntityBounds.signedDelta(from, to)
        return from + MathHelper.clamp_double(delta, -speed, speed)
    }
}

fun searchSpeed(samples: List<Double>, speeds: List<Double>): Double {
    var best = speeds.firstOrNull() ?: 0.0
    var bestError = Double.POSITIVE_INFINITY
    for (speed in speeds) {
        var cursor = samples.firstOrNull() ?: 0.0
        var error = 0.0
        for (sample in samples) {
            val delta = sample - cursor
            cursor += MathHelper.clamp_double(delta, -speed, speed)
            error += abs(sample - cursor)
        }
        if (error < bestError) {
            bestError = error
            best = speed
        }
    }
    return best
}

fun searchPair(samples: List<Double>, speeds: List<Double>, biases: List<Double>): Pair<Double, Double> {
    var bestSpeed = speeds.firstOrNull() ?: 0.0
    var bestBias = biases.firstOrNull() ?: 0.0
    var bestError = Double.POSITIVE_INFINITY
    for (speed in speeds) {
        for (bias in biases) {
            var cursor = samples.firstOrNull() ?: 0.0
            var error = 0.0
            for (sample in samples) {
                cursor += MathHelper.clamp_double(sample + bias - cursor, -speed, speed)
                error += abs(sample - cursor)
            }
            if (error < bestError) {
                bestError = error
                bestSpeed = speed
                bestBias = bias
            }
        }
    }
    return bestSpeed to bestBias
}

class KinematicMouse {
    var velocity = Vec2.ZERO

    fun step(yaw: Double, pitch: Double, goalYaw: Double, goalPitch: Double, speed: Double): Vec2 {
        var currentYaw = yaw
        var currentPitch = pitch
        var mouse = velocity
        repeat(3) {
            val error = Vec2(EntityBounds.signedDelta(currentYaw, goalYaw) / 0.15, (goalPitch - currentPitch) / 0.15)
            val length = error.length()
            val scale = if (length == 0.0) 0.0 else min(length, speed * 8.0) / length
            val push = Vec2((error.x - mouse.x) * scale, (error.y - mouse.y) * scale)
            val safe = Vec2(if (push.x.isNaN()) 0.0 else push.x, if (push.y.isNaN()) 0.0 else push.y)
            mouse = mouse.add(safe)
            currentYaw = MathHelper.wrapAngleTo180_double(currentYaw + mouse.x * 0.15)
            currentPitch = MathHelper.clamp_double(currentPitch + mouse.y * 0.15, -90.0, 90.0)
        }
        velocity = mouse
        return Vec2(currentYaw, currentPitch)
    }
}
