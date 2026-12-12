/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3

/** Keeps a short position history and turns it into yaw and pitch forecasts. */
@Suppress("TooManyFunctions")
class MotionLead {
    var minInaccuracy = 20.0
    var momentInaccuracy = 20.0
    var timeOffset = 1
    var targetOffset = 0
    var playerOffset = 0
    var targetTickOffset = 0
    var playerTickOffset = 0
    private val history = HashMap<Int, ArrayList<Vec3>>()

    fun remember(entity: EntityLivingBase) {
        val track = history.getOrPut(entity.entityId) { ArrayList() }
        track.add(EntityBounds.interpolated(entity, 1f))
        while (track.size > 40) track.removeAt(0)
    }

    fun historical(entity: EntityLivingBase, ticksAgo: Int): Vec3 {
        val track = history[entity.entityId]
        if (track.isNullOrEmpty()) return EntityBounds.interpolated(entity, 1f)
        return track[(track.lastIndex - ticksAgo).coerceIn(0, track.lastIndex)]
    }

    fun positions(entity: EntityLivingBase, ticks: Int): ArrayList<Vec3> {
        val forecast = net.ccbluex.liquidbounce.utils.simulation.PathForecast.positions(entity, ticks.coerceAtLeast(1))
        if (forecast.isNotEmpty()) return forecast
        val motion = Vec3(entity.motionX, entity.motionY, entity.motionZ)
        return extrapolate(EntityBounds.interpolated(entity, 1f), motion, ticks.coerceAtLeast(1))
    }

    fun minDistance(player: EntityLivingBase, target: EntityLivingBase, ticks: Int): Double {
        val playerPath = positions(player, ticks)
        val targetPath = positions(target, ticks)
        var best = Double.POSITIVE_INFINITY
        val count = maxOf(playerPath.size, targetPath.size)
        for (index in 0 until count) {
            val eyes = clampedPoint(playerPath, index).addVector(0.0, player.eyeHeight.toDouble(), 0.0)
            val box = EntityBounds.boxAt(target, clampedPoint(targetPath, index), true)
            val gap = clampToBox(eyes, box).subtract(eyes).lengthVector()
            if (gap < best) best = gap
        }
        return best
    }

    fun pitchForecast(player: EntityLivingBase, target: EntityLivingBase, untilTick: Int): Array<ForecastSample> {
        val targetPath = positions(target, (untilTick + targetTickOffset).coerceAtLeast(1))
        val playerPath = positions(player, (untilTick + playerTickOffset).coerceAtLeast(1))
        val stopped = stoppedEarly(targetPath, playerPath, false)
        val index = approachIndex(targetPath, playerPath, false)
        val ends = SpanEnds(
            clampedPoint(playerPath, index),
            clampedPoint(targetPath, index),
            clampedPoint(playerPath, index - 1),
            clampedPoint(targetPath, index - 1),
        )
        return pitchPair(ends, target, stopped).also { mark(it, stopped, tooClose(targetPath, playerPath, false)) }
    }

    fun yawForecast(player: EntityLivingBase, target: EntityLivingBase, untilTick: Int): Array<ForecastSample> {
        val filtered = directionDrift(player, target, untilTick)
        val horizon = if (filtered) (untilTick + timeOffset).coerceAtMost(untilTick) else untilTick
        val targetPath = positions(target, (horizon + targetTickOffset + targetOffset).coerceAtLeast(1))
        val playerPath = positions(player, (horizon + playerTickOffset + playerOffset).coerceAtLeast(1))
        val stopped = filtered || stoppedEarly(targetPath, playerPath, true)
        val index = approachIndex(targetPath, playerPath, true)
        val previousTarget = positions(target, (horizon + targetTickOffset + targetOffset - 1).coerceAtLeast(1))
        val previousPlayer = positions(player, (horizon + playerTickOffset + playerOffset - 1).coerceAtLeast(1))
        val ends = SpanEnds(
            clampedPoint(playerPath, index),
            clampedPoint(targetPath, index),
            clampedPoint(previousPlayer, index - 1),
            clampedPoint(previousTarget, index - 1),
        )
        return yawPair(ends, target, stopped).also { mark(it, stopped, tooClose(targetPath, playerPath, true)) }
    }

    private fun directionDrift(player: EntityLivingBase, target: EntityLivingBase, untilTick: Int): Boolean {
        val liveBox = EntityBounds.boxAt(target, EntityBounds.interpolated(target, 1f), false)
        val live = MathHelper.wrapAngleTo180_double(net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles.lerpRange(net.ccbluex.liquidbounce.utils.rotation.math.YawSpan.range(player.getPositionEyes(1f), liveBox), 0.5))
        val predictedBox = EntityBounds.boxAt(target, clampedPoint(positions(target, untilTick.coerceAtLeast(1)), untilTick), false)
        val predicted = MathHelper.wrapAngleTo180_double(net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles.lerpRange(net.ccbluex.liquidbounce.utils.rotation.math.YawSpan.range(clampedPoint(positions(player, untilTick.coerceAtLeast(1)), untilTick), predictedBox), 0.5))
        if (net.ccbluex.liquidbounce.utils.rotation.math.YawSpan.shortest(live, predicted) <= minInaccuracy) return false
        var drifted = false
        for (tick in 0..untilTick) {
            val planned = horizontal(clampedPoint(positions(player, untilTick + 1), tick), clampedPoint(positions(target, untilTick + 1), tick))
            val seen = horizontal(historical(player, untilTick - tick), historical(target, untilTick - tick))
            if (angleBetween(planned, seen) > momentInaccuracy) drifted = true
        }
        return drifted
    }

    private fun approachIndex(targetPath: List<Vec3>, playerPath: List<Vec3>, horizontal: Boolean): Int {
        var index = 0
        val count = maxOf(targetPath.size, playerPath.size)
        for (cursor in 0 until count) {
            val gap = gap(clampedPoint(targetPath, cursor), clampedPoint(playerPath, cursor), horizontal)
            if (gap < 1.0) return index
            index = cursor
        }
        return index
    }

    private fun stoppedEarly(targetPath: List<Vec3>, playerPath: List<Vec3>, horizontal: Boolean): Boolean {
        val count = maxOf(targetPath.size, playerPath.size)
        for (cursor in 0 until count) {
            if (gap(clampedPoint(targetPath, cursor), clampedPoint(playerPath, cursor), horizontal) < 1.0) return true
        }
        return false
    }

    private fun tooClose(targetPath: List<Vec3>, playerPath: List<Vec3>, horizontal: Boolean): Boolean {
        var best = Double.POSITIVE_INFINITY
        val count = maxOf(targetPath.size, playerPath.size)
        for (cursor in 0 until count) {
            val gap = gap(clampedPoint(targetPath, cursor), clampedPoint(playerPath, cursor), horizontal)
            if (gap < best) best = gap
        }
        return best < 1.0
    }

    private fun mark(samples: Array<ForecastSample>, filtered: Boolean, close: Boolean) {
        samples[0].filtered = filtered
        samples[1].filtered = filtered
        samples[0].tooClose = close
        samples[1].tooClose = close
    }

    private fun gap(target: Vec3, player: Vec3, horizontal: Boolean): Double {
        val delta = target.subtract(player)
        val horizontalGap = MathHelper.sqrt_double(delta.xCoord * delta.xCoord + delta.zCoord * delta.zCoord).toDouble()
        val fullGap = delta.lengthVector().toDouble()
        return if (horizontal) horizontalGap else fullGap
    }

    private fun horizontal(from: Vec3, to: Vec3) = Vec2(to.xCoord - from.xCoord, to.zCoord - from.zCoord)

    private fun angleBetween(first: Vec2, second: Vec2): Double {
        val dot = first.dot(second)
        val lengths = first.length() * second.length()
        if (lengths == 0.0) return 0.0
        return Math.toDegrees(kotlin.math.acos(MathHelper.clamp_double(dot / lengths, -1.0, 1.0)))
    }
}

class ForecastClock {
    val lead = MotionLead()
    var lookaheadTicks = 0
    var lookaheadEnd = 0
    var forceRecompute = false
    var baseTick = 0
    private var reaction = 0
    private var fail = 0
    private var playerFail = 0
    private var targetFail = 0
    val reactionTime = RandomizedSpan(3.0, 5.0)
    val timeOffset = RandomizedSpan(0.0, 0.0)
    val failTicks = RandomizedSpan(0.0, 0.0)
    val playerFailTicks = RandomizedSpan(0.0, 0.0)
    val targetFailTicks = RandomizedSpan(0.0, 0.0)
    val inputKnowledge = RandomizedSpan(0.0, 0.0)
    val inputOffset = RandomizedSpan(0.0, 0.0)
    val lookahead = RandomizedSpan(0.0, 0.0)
    var yaw: Array<ForecastSample>? = null
    var pitch: Array<ForecastSample>? = null

    fun reset(tick: Int) {
        baseTick = tick - timeOffset.nextInt()
    }

    fun update(player: EntityLivingBase, target: EntityLivingBase) {
        lead.remember(player)
        lead.remember(target)
        val reactionDue = player.ticksExisted - baseTick >= reaction
        val lookaheadDue = lookaheadTicks > 0 && lookaheadEnd <= player.ticksExisted
        if (reactionDue || lookaheadDue || forceRecompute) {
            baseTick = player.ticksExisted - timeOffset.nextInt()
            reaction = reactionTime.nextInt()
            fail = failTicks.nextInt()
            playerFail = playerFailTicks.nextInt()
            targetFail = targetFailTicks.nextInt()
            lookaheadTicks = lookahead.nextInt()
            lookaheadEnd = if (lookaheadTicks > 0) player.ticksExisted + lookaheadTicks else 0
            forceRecompute = false
        }
        val horizon = if (lookaheadTicks > 0) lookaheadEnd else player.ticksExisted + fail
        val span = (horizon - baseTick).coerceAtLeast(1)
        yaw = lead.yawForecast(player, target, span)
        pitch = lead.pitchForecast(player, target, span)
        fail = towardZero(fail)
        playerFail = towardZero(playerFail)
        targetFail = towardZero(targetFail)
    }
}
