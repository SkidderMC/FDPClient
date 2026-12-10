/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.curve.MousePath
import net.ccbluex.liquidbounce.utils.rotation.curve.Overshoot
import net.ccbluex.liquidbounce.utils.rotation.curve.Silence
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.ccbluex.liquidbounce.utils.rotation.math.IntervalSignal
import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.VarianceSignal
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

enum class AimLimit { NONE, SURFACE, POINT }

data class AimFrame(
    val vertical: Boolean,
    val current: Double,
    val lastGoal: Double,
    val eyes: Vec3,
    val closest: Vec3,
    val box: AxisAlignedBB,
    val expanded: DoubleArray,
    val exact: DoubleArray,
    val hittable: DoubleArray,
    val unoccluded: DoubleArray,
    val target: EntityLivingBase,
    val firstTick: Boolean,
    val delayedPitch: Double,
    val delayedPitchBounds: DoubleArray,
)

abstract class AimMode(val name: String, val limit: AimLimit, val vertical: Boolean) {
    var restrictSurface = false
    var minSurface = 1.0
    var minSurfaceBlocks = 1.0
    var restriction = 1.0
    var restrictionBlocks = 1.0
    var unrestricted = 0.0
    var limitToBox = false
    val strength = IntervalSignal(0.0, 100.0)

    fun weight(frame: AimFrame): Double {
        strength.step()
        val sampled = strength.sample() / 100.0
        return if (target(frame).isFinite()) sampled else 0.0
    }

    abstract fun target(frame: AimFrame): Double

    open fun advance() {
        strength.step()
    }

    protected fun bounds(frame: AimFrame, expanded: Boolean): DoubleArray {
        val base = if (expanded) frame.expanded else frame.exact
        if (limit == AimLimit.NONE || !restrictSurface) return base
        val limited = blend(frame.hittable, base, minSurface, restriction, frame.vertical)
        val blocks = blend(frame.unoccluded, base, minSurfaceBlocks, restrictionBlocks, frame.vertical)
        val low = weightedAngle(listOf(base[0] to unrestricted, limited[0] to restriction, blocks[0] to restrictionBlocks), !frame.vertical)
        val high = weightedAngle(listOf(base[1] to unrestricted, limited[1] to restriction, blocks[1] to restrictionBlocks), !frame.vertical)
        return if (frame.vertical) HitboxAngles.minMax(doubleArrayOf(low, high)) else YawSpan.interval(low, high)
    }

    protected fun clampVisible(frame: AimFrame, angle: Double): Double {
        val visible = frame.unoccluded
        return if (frame.vertical) {
            MathHelper.clamp_double(angle, visible[0], visible[1])
        } else {
            val span = frame.expanded
            val normalized = YawSpan.position(span[0], span[1], angle)
            val low = YawSpan.position(span[0], span[1], visible[0])
            val high = YawSpan.position(span[0], span[1], visible[1])
            val clamped = MathHelper.clamp_double(normalized, low, high)
            MathHelper.wrapAngleTo180_double(HitboxAngles.lerpRange(span, clamped))
        }
    }

    private fun blend(hittable: DoubleArray, full: DoubleArray, minimum: Double, strength: Double, vertical: Boolean): DoubleArray {
        val mixed = doubleArrayOf(
            if (vertical) HitboxAngles.lerp(full[0], hittable[0], strength) else lerpYaw(full[0], hittable[0], strength),
            if (vertical) HitboxAngles.lerp(full[1], hittable[1], strength) else lerpYaw(full[1], hittable[1], strength),
        )
        return if (vertical) widenPitch(mixed, full, minimum) else widenYaw(mixed, minimum)
    }

    private fun widenPitch(mixed: DoubleArray, full: DoubleArray, minimum: Double): DoubleArray {
        if (abs(mixed[0] - mixed[1]) >= minimum) return HitboxAngles.minMax(mixed)
        val center = (mixed[0] + mixed[1]) / 2.0
        mixed[0] = center - minimum
        mixed[1] = center + minimum
        if (limitToBox) {
            mixed[0] = maxOf(mixed[0], full[0])
            mixed[1] = minOf(mixed[1], full[1])
        }
        return HitboxAngles.minMax(mixed)
    }

    private fun widenYaw(mixed: DoubleArray, minimum: Double): DoubleArray {
        val interval = YawSpan.interval(mixed[0], mixed[1])
        if (YawSpan.shortest(interval[0], interval[1]) >= minimum) return interval
        val center = HitboxAngles.lerpRange(interval, 0.5)
        return doubleArrayOf(center - minimum, center + minimum)
    }

    private fun lerpYaw(from: Double, to: Double, t: Double): Double {
        val start = MathHelper.wrapAngleTo180_double(from)
        val delta = EntityBounds.signedDelta(start, MathHelper.wrapAngleTo180_double(to))
        return MathHelper.wrapAngleTo180_double(start + delta * t)
    }
}

class BestPointAim(vertical: Boolean) : AimMode("Best", AimLimit.POINT, vertical) {
    var onlyAwayFromCorner = false

    override fun target(frame: AimFrame): Double {
        val delta = frame.closest.subtract(frame.eyes)
        val angle = if (frame.vertical) {
            -Math.toDegrees(atan2(delta.yCoord, hypot(delta.xCoord, delta.zCoord)))
        } else {
            Math.toDegrees(atan2(delta.zCoord, delta.xCoord)) - 90.0
        }
        val limited = if (restrictSurface) clampVisible(frame, angle) else angle
        if (!onlyAwayFromCorner) return limited
        val onCorner = if (frame.vertical) limited == 0.0 else modularDistance(limited, 90.0) <= 1.0E-4
        return if (onCorner) Double.NaN else limited
    }

    private fun modularDistance(angle: Double, modulus: Double): Double {
        val wrapped = abs(angle % modulus)
        return minOf(wrapped, modulus - wrapped)
    }
}

class CenterAim(vertical: Boolean) : AimMode("Center", AimLimit.POINT, vertical) {
    override fun target(frame: AimFrame): Double {
        val angle = HitboxAngles.lerpRange(frame.expanded, 0.5)
        return if (restrictSurface) clampVisible(frame, angle) else angle
    }
}

class CircleAim(vertical: Boolean) : AimMode("Circle", AimLimit.SURFACE, vertical) {
    val radius = IntervalSignal(0.01, 0.5)
    val turn = IntervalSignal(0.01, 180.0)
    val center = VarianceSignal()
    var phase = 0.0

    override fun advance() {
        super.advance()
        radius.step()
        turn.step()
        center.step()
        phase += Math.toRadians(turn.sample())
    }

    override fun target(frame: AimFrame): Double {
        val wave = if (frame.vertical) sin(phase) else cos(phase)
        val along = HitboxAngles.lerp(0.5 - radius.sample(), 0.5 + radius.sample(), wave * 0.5 + 0.5)
        return HitboxAngles.lerpRange(bounds(frame, true), along - center.sampleAround(0.0, 0.5))
    }
}

class NearestAim(vertical: Boolean) : AimMode("Nearest", AimLimit.SURFACE, vertical) {
    var expand = false
    var disableNearEdge = false
    val edge = RandomizedSpan(0.1, 0.2)

    override fun target(frame: AimFrame): Double {
        val span = bounds(frame, expand)
        val position = position(frame, span)
        if (disableNearEdge && outsideEdge(position)) return Double.NaN
        if (position in 0.0..1.0) return frame.current
        return closerEdge(frame, span)
    }

    private fun position(frame: AimFrame, span: DoubleArray) =
        if (frame.vertical) HitboxAngles.inverseLerp(span, frame.current)
        else YawSpan.position(span[0], span[1], frame.current)

    private fun outsideEdge(position: Double): Boolean {
        val threshold = edge.last
        val outside = position < 0.0 || position > 1.0 || position < threshold || position > 1.0 - threshold
        if (outside) edge.next()
        return outside
    }

    private fun closerEdge(frame: AimFrame, span: DoubleArray): Double {
        val toLow = if (frame.vertical) abs(span[0] - frame.current) else YawSpan.shortest(span[0], frame.current)
        val toHigh = if (frame.vertical) abs(span[1] - frame.current) else YawSpan.shortest(span[1], frame.current)
        return if (toLow > toHigh) span[1] else span[0]
    }
}

class GoalAim(vertical: Boolean) : AimMode("Goal", AimLimit.SURFACE, vertical) {
    var expand = false

    override fun target(frame: AimFrame): Double {
        val span = bounds(frame, expand)
        val position = if (frame.vertical) HitboxAngles.inverseLerp(span, frame.lastGoal) else YawSpan.position(span[0], span[1], frame.lastGoal)
        if (position in 0.0..1.0) return frame.lastGoal
        val toLow = if (frame.vertical) abs(span[0] - frame.lastGoal) else YawSpan.shortest(span[0], frame.lastGoal)
        val toHigh = if (frame.vertical) abs(span[1] - frame.lastGoal) else YawSpan.shortest(span[1], frame.lastGoal)
        return if (toLow > toHigh) span[1] else span[0]
    }
}

class SpreadAim(vertical: Boolean) : AimMode("Spread", AimLimit.SURFACE, vertical) {
    val noise = VarianceSignal()

    override fun advance() {
        super.advance()
        noise.step()
    }

    override fun target(frame: AimFrame) = HitboxAngles.lerpRange(bounds(frame, true), noise.sampleAround(0.5, 0.5))
}

class BoxPointAim(vertical: Boolean) : AimMode("Box", AimLimit.NONE, vertical) {
    val across = VarianceSignal()
    val depth = VarianceSignal()

    override fun advance() {
        super.advance()
        across.step()
        depth.step()
    }

    override fun target(frame: AimFrame): Double {
        val x = HitboxAngles.lerp(frame.box.minX, frame.box.maxX, across.sampleAround(0.5, 0.5))
        val z = HitboxAngles.lerp(frame.box.minZ, frame.box.maxZ, depth.sampleAround(0.5, 0.5))
        val delta = Vec3(x, 0.0, z).subtract(frame.eyes)
        return Math.toDegrees(atan2(delta.zCoord, delta.xCoord)) - 90.0
    }
}

class DelayedAim(name: String, vertical: Boolean) : AimMode(name, AimLimit.POINT, vertical) {
    override fun target(frame: AimFrame) =
        if (restrictSurface) clampVisible(frame, frame.delayedPitch) else frame.delayedPitch
}

class DelayedSpreadAim(vertical: Boolean) : AimMode("DelayedSpread", AimLimit.POINT, vertical) {
    val noise = VarianceSignal()

    override fun advance() {
        super.advance()
        noise.step()
    }

    override fun target(frame: AimFrame): Double {
        val angle = HitboxAngles.lerpRange(frame.delayedPitchBounds, noise.sampleAround(0.5, 0.5))
        return if (restrictSurface) clampVisible(frame, angle) else angle
    }
}

class RandomPointAim(vertical: Boolean) : AimMode("Random", AimLimit.SURFACE, vertical) {
    var previous = 0.5
    var next = 0.5
    var elapsed = 0
    var duration = 4

    override fun target(frame: AimFrame): Double {
        elapsed++
        if (elapsed > duration) {
            previous = next
            next = Random.nextDouble()
            elapsed = 0
            duration = Random.nextInt(1, 6)
        }
        val t = (elapsed.toDouble() / duration).coerceAtMost(1.0)
        return HitboxAngles.lerpRange(bounds(frame, true), HitboxAngles.lerp(previous, next, t))
    }
}

private class AxisLock {
    var locked = false
    var offset = 0.5
    var start = 0.0
    var goal = 0.0
    var step = 0
    var duration = 5
    var sinceRetarget = 0
    var retargetEvery = 1004
}

class EdgeLockAim(vertical: Boolean) : AimMode("Edge", AimLimit.SURFACE, vertical) {
    var tolerance = 1.5
    private val horizontal = AxisLock()
    private val verticalAxis = AxisLock()

    override fun advance() {
        super.advance()
        horizontal.sinceRetarget++
        verticalAxis.sinceRetarget++
    }

    override fun target(frame: AimFrame): Double {
        val axis = if (frame.vertical) verticalAxis else horizontal
        val span = bounds(frame, true)
        val position = if (frame.vertical) HitboxAngles.inverseLerp(span, frame.current) else YawSpan.position(span[0], span[1], frame.current)
        val outside = position < 0.0 || position > 1.0
        if ((outside && axis.locked) || axis.sinceRetarget > axis.retargetEvery) {
            axis.offset = sampleOffset(frame, span)
            axis.locked = false
            axis.start = frame.current
            axis.step = 0
            axis.sinceRetarget = 0
            axis.retargetEvery = Random.nextInt(1003, 1006)
            axis.duration = Random.nextInt(4, 8)
        }
        if (axis.locked) return frame.current
        axis.goal = if (frame.vertical) verticalGoal(frame, span, axis.offset) else HitboxAngles.lerpRange(span, axis.offset)
        val lockDistance = if (frame.vertical) abs(frame.current - HitboxAngles.lerpRange(frame.expanded, axis.offset))
        else YawSpan.shortest(frame.current, HitboxAngles.lerpRange(frame.expanded, axis.offset))
        if (lockDistance <= tolerance || axis.sinceRetarget > axis.duration + 2) {
            axis.locked = true
            return frame.current
        }
        if (axis.step >= axis.duration) return axis.goal
        val t = (axis.step + 1).toDouble() / axis.duration
        axis.step++
        return if (frame.vertical) axis.start + (axis.goal - axis.start) * t else lerpYaw(axis.start, axis.goal, t)
    }

    private fun verticalGoal(frame: AimFrame, span: DoubleArray, offset: Double): Double {
        val delta = frame.closest.subtract(frame.eyes)
        val pitch = -Math.toDegrees(atan2(delta.yCoord, hypot(delta.xCoord, delta.zCoord)))
        return HitboxAngles.lerpRange(span, HitboxAngles.inverseLerp(span, pitch) + offset)
    }

    private fun sampleOffset(frame: AimFrame, span: DoubleArray): Double {
        if (frame.vertical) return Random.nextDouble(-0.1, 0.1)
        val position = YawSpan.position(span[0], span[1], frame.current)
        return when {
            position < 0.1 -> 0.7 + Random.nextDouble(0.0, 0.15)
            position > 0.9 -> 0.15 + Random.nextDouble(0.0, 0.15)
            else -> 0.5 + Random.nextDouble(-0.35, 0.35)
        }
    }

    private fun lerpYaw(from: Double, to: Double, t: Double): Double {
        var delta = MathHelper.wrapAngleTo180_float(to.toFloat()) - MathHelper.wrapAngleTo180_float(from.toFloat())
        if (delta > 180f) delta -= 360f
        if (delta < -180f) delta += 360f
        return MathHelper.wrapAngleTo180_double(from + delta * t)
    }
}

object TrackAim {
    private val mouse = MousePath()
    private val overshoot = Overshoot()
    private val silence = Silence()
    private val modes = listOf(
        BestPointAim(false), CenterAim(false), CircleAim(false), NearestAim(false), GoalAim(false),
        SpreadAim(false), BoxPointAim(false), DelayedAim("Delay", true), DelayedSpreadAim(true),
        RandomPointAim(false), EdgeLockAim(false),
        BestPointAim(true), CenterAim(true), CircleAim(true), NearestAim(true),
    )
    private var lastGoal = Rotation(0f, 0f)
    private var primed = false

    fun reset() {
        mouse.reset()
        silence.reset()
        primed = false
    }

    data class Snapshot(val velocityX: Double, val velocityY: Double, val primed: Boolean, val yaw: Float, val pitch: Float)

    fun capture() = Snapshot(mouse.velocity.x, mouse.velocity.y, primed, lastGoal.yaw, lastGoal.pitch)

    fun restore(snapshot: Snapshot) {
        mouse.velocity = net.ccbluex.liquidbounce.utils.rotation.math.Vec2(snapshot.velocityX, snapshot.velocityY)
        primed = snapshot.primed
        lastGoal = Rotation(snapshot.yaw, snapshot.pitch)
    }

    data class Subject(val target: EntityLivingBase?, val eyes: Vec3?, val box: AxisAlignedBB?)

    fun step(current: Rotation, goal: Rotation, subject: Subject, speed: Double, largeAngle: Double): Rotation {
        val aimed = if (subject.target != null && subject.eyes != null && subject.box != null) {
            blend(current, subject.target, subject.eyes, subject.box)
        } else {
            goal
        }
        val distance = hypot(
            EntityBounds.signedDelta(current.yaw.toDouble(), aimed.yaw.toDouble()),
            (aimed.pitch - current.pitch).toDouble(),
        )
        val scaled = if (distance > largeAngle) speed.coerceAtLeast(0.4) else speed
        val silenceFactor = silence.factor(if (distance < 2.0) 1.0 else 0.0)
        val slowed = scaled * (1.0 - silenceFactor.coerceIn(0.0, 0.85))
        val overshot = overshoot.multiplier(distance)
        val moved = mouse.step(current.yaw.toDouble(), current.pitch.toDouble(), aimed.yaw.toDouble(), aimed.pitch.toDouble(), slowed * overshot)
        lastGoal = aimed
        primed = true
        return moved
    }

    private fun blend(current: Rotation, target: EntityLivingBase, eyes: Vec3, box: AxisAlignedBB): Rotation {
        val frameYaw = frame(current, target, eyes, box, false)
        val framePitch = frame(current, target, eyes, box, true)
        modes.forEach { it.advance() }
        val yaw = average(modes.filter { !it.vertical }.map { it.weight(frameYaw) to it.target(frameYaw) }, true, current.yaw.toDouble())
        val pitch = average(modes.filter { it.vertical }.map { it.weight(framePitch) to it.target(framePitch) }, false, current.pitch.toDouble())
        return Rotation(
            MathHelper.wrapAngleTo180_float(yaw.toFloat()),
            MathHelper.clamp_float(pitch.toFloat(), -90f, 90f),
        )
    }

    private fun frame(current: Rotation, target: EntityLivingBase, eyes: Vec3, box: AxisAlignedBB, vertical: Boolean): AimFrame {
        val yaw = YawSpan.range(eyes, box)
        val pitch = HitboxAngles.pitchRange(eyes, box)
        val closest = clamp(eyes, box)
        return AimFrame(
            vertical = vertical,
            current = if (vertical) current.pitch.toDouble() else current.yaw.toDouble(),
            lastGoal = if (vertical) lastGoal.pitch.toDouble() else lastGoal.yaw.toDouble(),
            eyes = eyes,
            closest = closest,
            box = box,
            expanded = if (vertical) pitch else yaw,
            exact = if (vertical) pitch else yaw,
            hittable = if (vertical) pitch else yaw,
            unoccluded = if (vertical) pitch else yaw,
            target = target,
            firstTick = !primed,
            delayedPitch = current.pitch.toDouble(),
            delayedPitchBounds = pitch,
        )
    }

    private fun average(samples: List<Pair<Double, Double>>, circular: Boolean, fallback: Double): Double {
        val finite = samples.filter { it.second.isFinite() && it.first > 0.0 }
        if (finite.isEmpty()) return fallback
        val base = finite.first().second
        var weighted = 0.0
        var weight = 0.0
        for ((sampleWeight, angle) in finite) {
            val value = if (circular) EntityBounds.signedDelta(base, angle) else angle
            weighted += value * sampleWeight
            weight += sampleWeight
        }
        if (weight == 0.0) return fallback
        val mean = weighted / weight
        return if (circular) MathHelper.wrapAngleTo180_double(base + mean) else mean
    }

    private fun clamp(point: Vec3, box: AxisAlignedBB) = Vec3(
        MathHelper.clamp_double(point.xCoord, box.minX, box.maxX),
        MathHelper.clamp_double(point.yCoord, box.minY, box.maxY),
        MathHelper.clamp_double(point.zCoord, box.minZ, box.maxZ),
    )
}

fun weightedAngle(samples: List<Pair<Double, Double>>, circular: Boolean): Double {
    if (samples.isEmpty()) return 0.0
    val base = samples.first().first
    var weighted = 0.0
    var weight = 0.0
    for ((angle, sampleWeight) in samples) {
        val value = if (circular) EntityBounds.signedDelta(base, angle) else angle
        weighted += value * sampleWeight
        weight += sampleWeight
    }
    if (weight == 0.0) return base
    val mean = weighted / weight
    return if (circular) MathHelper.wrapAngleTo180_double(base + mean) else mean
}
