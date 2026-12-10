/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles
import net.ccbluex.liquidbounce.utils.rotation.math.IntervalSignal
import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.VarianceSignal
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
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

class Shot {
    var vertical = false
    var current = 0.0
    var lastGoal = 0.0
    var silencedGoal = 0.0
    var eyes: Vec3 = Vec3(0.0, 0.0, 0.0)
    var closest: Vec3 = Vec3(0.0, 0.0, 0.0)
    var box: AxisAlignedBB = AxisAlignedBB(0.0, 0.0, 0.0, 0.0, 0.0, 0.0)
    var target: EntityLivingBase? = null
    var expanded = doubleArrayOf(0.0, 0.0)
    var exact = doubleArrayOf(0.0, 0.0)
    var hittable = doubleArrayOf(0.0, 0.0)
    var clear = doubleArrayOf(0.0, 0.0)
    var delayedPitch = 0.0
    var delayedBounds = doubleArrayOf(-90.0, 90.0)
    var delayedNoob = 0.0
    var firstTick = false
    var distance = 0.0
}

abstract class AimRule(val limit: AimLimit, val vertical: Boolean) {
    var restrictSurface = false
    val strength = IntervalSignal(0.0, 0.0)

    open fun weight(shot: Shot): Double {
        strength.step()
        return strength.sample()
    }

    abstract fun angle(shot: Shot): Double

    open fun advance() = Unit

    fun bounds(shot: Shot, expandedBox: Boolean): DoubleArray {
        val base = if (expandedBox) shot.expanded else shot.exact
        if (limit == AimLimit.NONE || !restrictSurface) return base
        return base
    }

    fun clampClear(shot: Shot, value: Double): Double {
        return if (shot.vertical) {
            MathHelper.clamp_double(value, shot.clear[0], shot.clear[1])
        } else {
            val span = shot.expanded
            val normalized = YawSpan.position(span[0], span[1], value)
            val low = YawSpan.position(span[0], span[1], shot.clear[0])
            val high = YawSpan.position(span[0], span[1], shot.clear[1])
            MathHelper.wrapAngleTo180_double(HitboxAngles.lerpRange(span, MathHelper.clamp_double(normalized, low, high)))
        }
    }
}

class BestVecRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    var onlyOffCorner = false

    override fun weight(shot: Shot): Double {
        val sampled = super.weight(shot)
        return if (angle(shot).isFinite()) sampled else 0.0
    }

    override fun angle(shot: Shot): Double {
        val delta = shot.closest.subtract(shot.eyes)
        val raw = if (shot.vertical) {
            -Math.toDegrees(atan2(delta.yCoord, hypot(delta.xCoord, delta.zCoord)))
        } else {
            Math.toDegrees(atan2(delta.zCoord, delta.xCoord)) - 90.0
        }
        val aimed = if (restrictSurface) clampClear(shot, raw) else raw
        if (!onlyOffCorner) return aimed
        val corner = if (shot.vertical) aimed == 0.0 else YawSpan.shortest(aimed, 90.0) <= 1.0E-4
        return if (corner) Double.NaN else aimed
    }
}

class NearestRule(vertical: Boolean, private val useGoal: Boolean) : AimRule(AimLimit.SURFACE, vertical) {
    var expandBox = false
    var disableNearEdge = false
    val edge = RandomizedSpan(0.1, 0.2)

    override fun weight(shot: Shot): Double {
        val sampled = super.weight(shot)
        return if (angle(shot).isFinite()) sampled else 0.0
    }

    override fun angle(shot: Shot): Double {
        val span = bounds(shot, expandBox)
        val probe = if (useGoal) shot.lastGoal else shot.current
        val position = if (shot.vertical) HitboxAngles.inverseLerp(span, probe) else YawSpan.position(span[0], span[1], probe)
        val outside = position < 0.0 || position > 1.0
        val closeToEdge = position < edge.last || position > 1.0 - edge.last
        if (disableNearEdge && (outside || closeToEdge)) {
            edge.next()
            return Double.NaN
        }
        if (position in 0.0..1.0) return probe
        return nearer(span, probe, shot.vertical)
    }

    private fun nearer(span: DoubleArray, probe: Double, vertical: Boolean): Double {
        val toLow = if (vertical) abs(span[0] - probe) else YawSpan.shortest(MathHelper.wrapAngleTo180_double(span[0]), probe)
        val toHigh = if (vertical) abs(span[1] - probe) else YawSpan.shortest(MathHelper.wrapAngleTo180_double(span[1]), probe)
        return if (toLow > toHigh) span[1] else span[0]
    }
}

class PointRule(vertical: Boolean) : AimRule(AimLimit.NONE, vertical) {
    val x = VarianceSignal()
    val z = VarianceSignal()

    override fun advance() {
        x.step()
        z.step()
    }

    override fun angle(shot: Shot): Double {
        val px = HitboxAngles.lerp(shot.box.minX, shot.box.maxX, x.sampleAround(0.5, 0.5))
        val pz = HitboxAngles.lerp(shot.box.minZ, shot.box.maxZ, z.sampleAround(0.5, 0.5))
        val delta = Vec3(px, 0.0, pz).subtract(shot.eyes)
        return Math.toDegrees(atan2(delta.zCoord, delta.xCoord)) - 90.0
    }
}

class NoiseRule(vertical: Boolean) : AimRule(AimLimit.SURFACE, vertical) {
    val noise = VarianceSignal()

    override fun advance() = noise.step()

    override fun angle(shot: Shot) = HitboxAngles.lerpRange(bounds(shot, true), noise.sampleAround(0.5, 0.5))
}

class CircleRule(vertical: Boolean) : AimRule(AimLimit.SURFACE, vertical) {
    val radius = IntervalSignal(0.15, 0.4)
    val turn = IntervalSignal(0.2, 0.4)
    val center = VarianceSignal(0.0, 100.0)
    var phase = Random.nextDouble(-Math.PI, Math.PI)

    override fun advance() {
        radius.step()
        turn.step()
        center.step()
        phase += Math.toRadians(turn.sample())
    }

    override fun angle(shot: Shot): Double {
        val wave = if (shot.vertical) sin(phase) else cos(phase)
        val along = HitboxAngles.lerp(0.5 - radius.sample(), 0.5 + radius.sample(), wave * 0.5 + 0.5)
        return HitboxAngles.lerpRange(bounds(shot, true), along - center.sampleAround(0.0, 0.5))
    }
}

class RandomPointRule(vertical: Boolean, private val shared: ForceTicker) : AimRule(AimLimit.SURFACE, vertical) {
    var synchronize = false
    private val local = ForceTicker()
    private var nextTick = 0
    private var from = 0.0
    private var to = Random.nextDouble()

    override fun angle(shot: Shot): Double {
        val player = shot.target?.let { net.minecraft.client.Minecraft.getMinecraft().thePlayer }
        val tick = player?.ticksExisted ?: 0
        local.tick(tick)
        val ticker = if (synchronize) shared else local
        if (nextTick <= ticker.lastRegenTick || nextTick > tick) {
            from = to
            to = Random.nextDouble()
            nextTick = ticker.lastRegenTick + 1
        }
        val blend = (ticker.elapsedTicks.toDouble() / ticker.interpolationDuration).coerceAtMost(1.0)
        return HitboxAngles.lerpRange(bounds(shot, true), from + (to - from) * blend)
    }
}

class MidRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    override fun angle(shot: Shot): Double {
        val mid = HitboxAngles.lerpRange(shot.expanded, 0.5)
        return if (restrictSurface) clampClear(shot, mid) else mid
    }
}

class FutureRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    val delay = RandomizedSpan(0.0, 0.0)

    override fun angle(shot: Shot) = if (restrictSurface) clampClear(shot, shot.delayedPitch) else shot.delayedPitch
}

class FutureBandRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    val delay = RandomizedSpan(0.0, 0.0)
    val noise = VarianceSignal()

    override fun advance() = noise.step()

    override fun angle(shot: Shot): Double {
        val aimed = HitboxAngles.lerpRange(shot.delayedBounds, noise.sampleAround(0.5, 0.5))
        return if (restrictSurface) clampClear(shot, aimed) else aimed
    }
}

class NoobRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    val delay = RandomizedSpan(0.0, 0.0)

    override fun angle(shot: Shot) = if (restrictSurface) clampClear(shot, shot.delayedNoob) else shot.delayedNoob
}

class RangePitchRule(vertical: Boolean) : AimRule(AimLimit.POINT, vertical) {
    val distance = RandomizedSpan(2.9, 3.1)
    val tickOffset = RandomizedSpan(0.0, 2.0)
    val ticksOff = RandomizedSpan(3.0, 5.0)
    val reaim = RandomizedSpan(15.0, 30.0)
    val offset = RandomizedSpan(-3.0, 3.0)
    private var untilReaim = 0
    private var offTarget = 0
    private var lastDistance = 0.0
    private var cached = 0.0

    override fun angle(shot: Shot): Double {
        val gap = shot.eyes.distanceTo(shot.closest)
        var refresh = shot.firstTick || untilReaim <= 0
        if (untilReaim > 0) untilReaim--
        if (!refresh && distance.last < lastDistance && distance.last > gap) {
            untilReaim = tickOffset.nextInt()
            refresh = true
        }
        offTarget = if (!refresh && gap <= 3.0 && misses(shot)) offTarget + 1 else 0
        if (offTarget >= ticksOff.last) refresh = true
        if (refresh) {
            offTarget = 0
            untilReaim = reaim.nextInt()
            cached = pitchTo(shot) + offset.next()
        }
        lastDistance = gap
        return cached
    }

    private fun misses(shot: Shot): Boolean {
        val delta = shot.closest.subtract(shot.eyes)
        val yaw = Math.toDegrees(atan2(delta.zCoord, delta.xCoord)) - 90.0
        val look = lookVector(yaw, shot.current)
        val end = shot.eyes.addVector(look.xCoord * 3.0, look.yCoord * 3.0, look.zCoord * 3.0)
        return shot.box.calculateIntercept(shot.eyes, end) == null && !shot.box.isVecInside(shot.eyes)
    }

    private fun pitchTo(shot: Shot): Double {
        val delta = shot.closest.subtract(shot.eyes)
        val horizontal = hypot(delta.xCoord, delta.zCoord)
        return -Math.toDegrees(atan2(delta.yCoord, horizontal))
    }
}

private class EdgeAxis {
    var offset = 0.5
    var locked = false
    var start = 0.0
    var goal = 0.0
    var step = 0
    var since = 0
    var every = 1003
    var duration = 6
}

class EdgeRule(vertical: Boolean) : AimRule(AimLimit.SURFACE, vertical) {
    var tolerance = 1.5
    private val horizontal = EdgeAxis()
    private val verticalAxis = EdgeAxis()

    override fun advance() {
        horizontal.since++
        verticalAxis.since++
    }

    override fun angle(shot: Shot): Double {
        val axis = if (shot.vertical) verticalAxis else horizontal
        val span = bounds(shot, true)
        retarget(shot, axis, span)
        if (axis.locked) return shot.current
        axis.goal = goal(shot, span, axis.offset)
        val aimed = HitboxAngles.lerpRange(shot.expanded, axis.offset)
        val distance = if (shot.vertical) abs(shot.current - aimed) else YawSpan.shortest(shot.current, aimed)
        if (distance <= tolerance || axis.since > axis.duration + 2) {
            axis.locked = true
            axis.since = 1000
            return shot.current
        }
        if (axis.step >= axis.duration) return axis.goal
        return interpolate(axis, shot.vertical)
    }

    private fun retarget(shot: Shot, axis: EdgeAxis, span: DoubleArray) {
        val position = if (shot.vertical) HitboxAngles.inverseLerp(span, shot.current) else YawSpan.position(span[0], span[1], shot.current)
        val outside = position < 0.0 || position > 1.0
        if ((outside && axis.locked) || axis.since > axis.every) {
            axis.offset = sampleOffset(shot, span)
            axis.locked = false
            axis.start = shot.current
            axis.step = 0
            axis.since = 0
            axis.every = Random.nextInt(1003, 1006)
            axis.duration = Random.nextInt(4, 8)
        }
    }

    private fun goal(shot: Shot, span: DoubleArray, offset: Double): Double {
        if (!shot.vertical) return HitboxAngles.lerpRange(span, offset)
        val delta = shot.closest.subtract(shot.eyes)
        val pitch = -Math.toDegrees(atan2(delta.yCoord, hypot(delta.xCoord, delta.zCoord)))
        return HitboxAngles.lerpRange(span, HitboxAngles.inverseLerp(span, pitch) + offset)
    }

    private fun sampleOffset(shot: Shot, span: DoubleArray): Double {
        if (shot.vertical) return Random.nextDouble(-0.1, 0.1)
        val position = YawSpan.position(span[0], span[1], shot.current)
        return when {
            position < 0.1 -> 0.7 + Random.nextDouble(0.0, 0.15)
            position > 0.9 -> 0.15 + Random.nextDouble(0.0, 0.15)
            else -> 0.5 + Random.nextDouble(-0.35, 0.35)
        }
    }

    private fun interpolate(axis: EdgeAxis, vertical: Boolean): Double {
        val t = (axis.step + 1).toDouble() / axis.duration
        axis.step++
        if (vertical) return axis.start + (axis.goal - axis.start) * t
        var delta = MathHelper.wrapAngleTo180_double(axis.goal) - MathHelper.wrapAngleTo180_double(axis.start)
        if (delta > 180.0) delta -= 360.0
        if (delta < -180.0) delta += 360.0
        return MathHelper.wrapAngleTo180_double(axis.start + delta * t)
    }
}

fun lookVector(yaw: Double, pitch: Double): Vec3 {
    val yawRadians = Math.toRadians(yaw)
    val pitchRadians = Math.toRadians(pitch)
    val flat = cos(pitchRadians)
    return Vec3(-sin(yawRadians) * flat, -sin(pitchRadians), cos(yawRadians) * flat)
}

fun weightedSamples(samples: List<Pair<Double, Double>>, circular: Boolean): Double {
    if (samples.isEmpty()) return 0.0
    var weighted = 0.0
    var weight = 0.0
    var previous = Double.NaN
    for ((angle, sampleWeight) in samples) {
        val value = if (circular && previous.isFinite()) continueAngle(angle, previous) else angle
        weighted += value * sampleWeight
        weight += sampleWeight
        previous = value
    }
    return if (weight == 0.0) 0.0 else weighted / weight
}

private fun continueAngle(angle: Double, previous: Double): Double {
    var value = angle
    var delta = value - previous
    val wraps = delta > 180.0 || delta < -180.0
    if (!wraps) return value
    while (delta > 180.0) {
        value -= 360.0
        delta = value - previous
    }
    while (delta < -180.0) {
        value += 360.0
        delta = value - previous
    }
    return value
}
