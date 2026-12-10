/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.curve.Silence
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles
import net.ccbluex.liquidbounce.utils.rotation.math.VarianceSignal
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3

class AimQuery {
    lateinit var player: EntityLivingBase
    lateinit var target: EntityLivingBase
    lateinit var leadPlayer: Vec3
    lateinit var leadTarget: Vec3
    lateinit var pitchPlayer: Vec3
    lateinit var pitchTarget: Vec3
    var yaw = 0.0
    var pitch = 0.0
    var goalYaw = 0.0
    var goalPitch = 0.0
    var gap = 0.0
    var yawSpeed = 0.0
    var pitchSpeed = 0.0
}

class PointPicker(val clock: ForecastClock) {
    val ticker = ForceTicker()
    val horizontal = horizontalRules(ticker)
    val horizontalLead = horizontalRules(ticker)
    val vertical = verticalRules(ticker)
    val verticalLead = verticalLeadRules(ticker)
    val future = vertical.filterIsInstance<FutureRule>().first()
    val futureBand = vertical.filterIsInstance<FutureBandRule>().first()
    val noob = vertical.filterIsInstance<NoobRule>().first()
    var lastYaw = 0.0
    var lastPitch = 0.0
    var plainYaw = 0.0
    var plainPitch = 0.0
    var leadYaw = 0.0
    var leadPitch = 0.0
    var firstTick = true
    var fastYaw = 2.0
    var fastPitch = 3.0
    var fixedYaw = false
    var fixedYawSize = 20.0
    var fixedYawOut = true
    var fixedYawOutSize = 20.0
    var fixedPitch = false
    var fixedPitchSize = 20.0
    var fixedPitchOut = true
    var fixedPitchOutSize = 20.0
    var surface: HitboxGrid? = null
    val yawOffset = VarianceSignal(0.0, 20.0).also { it.layers[0].strength = 0.0 }
    val pitchOffset = VarianceSignal(0.0, 20.0).also { it.layers[0].strength = 0.0 }
    val yawSilence = silentAxis()
    val yawLeadSilence = silentAxis()
    val pitchSilence = silentAxis()
    val pitchLeadSilence = silentAxis()
    val globalSilence = Silence()
    val futurePitch = DelayedCache { future.delay.next() }
    val futureBounds = DelayedCache { futureBand.delay.next() }
    val noobPitch = DelayedCache { noob.delay.next() }

    fun reset(yaw: Double, pitch: Double) {
        lastYaw = yaw
        plainYaw = yaw
        leadYaw = yaw
        lastPitch = pitch
        plainPitch = pitch
        leadPitch = pitch
        noobPitch.reset()
        futureBounds.reset()
        futurePitch.reset()
        globalSilence.reset()
        yawSilence.reset()
        pitchSilence.reset()
        yawLeadSilence.reset()
        pitchLeadSilence.reset()
        firstTick = true
    }

    fun select(query: AimQuery): Vec2 {
        refreshDelayed(this, query)
        val shot = liveShot(this, query)
        val fast = absSpeed(query)
        val global = globalSilence.factor(0.0)
        ticker.tick(query.player.ticksExisted)
        val yawFactor = axisSilence(yawSilence, shot, global, fast, false)
        val currentYaw = evaluate(shot, horizontal, yawFactor, false, yawSilence.keepTicking(globalSilence.keepTicking(false)))
        shot.silencedGoal = leadYaw
        val leadYawSamples = evaluate(leadShot(shot, query, true), horizontalLead, axisSilence(yawLeadSilence, shot, global, fast, false), false, yawLeadSilence.keepTicking(globalSilence.keepTicking(false)))
        val pitchShot = pitchShot(this, shot, query)
        val pitchFactor = axisSilence(pitchSilence, pitchShot, global, fast, true)
        val currentPitch = evaluate(pitchShot, vertical, pitchFactor, true, pitchSilence.keepTicking(globalSilence.keepTicking(false)))
        pitchShot.silencedGoal = leadPitch
        val leadPitchSamples = evaluate(leadShot(pitchShot, query, false), verticalLead, axisSilence(pitchLeadSilence, pitchShot, global, fast, true), true, pitchLeadSilence.keepTicking(globalSilence.keepTicking(false)))
        val blend = SampleBlend(currentYaw, leadYawSamples, currentPitch, leadPitchSamples, yawFactor, pitchFactor)
        return finish(this, query, blend)
    }
}

private fun silentAxis() = Silence().also { it.enabled = false }

private fun horizontalRules(ticker: ForceTicker) = listOf(
    BestVecRule(false), MidRule(false), NearestRule(false, false), NearestRule(false, true),
    PointRule(false), NoiseRule(false), EdgeRule(false), CircleRule(false), RandomPointRule(false, ticker),
)

private fun verticalRules(ticker: ForceTicker) = listOf(
    BestVecRule(true), MidRule(true), NearestRule(true, false), NearestRule(true, true), NoiseRule(true),
    FutureRule(true), FutureBandRule(true), NoobRule(true), EdgeRule(true), CircleRule(true),
    RandomPointRule(true, ticker), RangePitchRule(true),
)

private fun verticalLeadRules(ticker: ForceTicker) = listOf(
    BestVecRule(true), MidRule(true), NearestRule(true, false), NearestRule(true, true), NoiseRule(true),
    CircleRule(true), RandomPointRule(true, ticker), RangePitchRule(true),
)

private fun refreshDelayed(picker: PointPicker, query: AimQuery) {
    val playerPath = picker.clock.lead.positions(query.player, 5)
    val targetPath = picker.clock.lead.positions(query.target, playerPath.size.coerceAtLeast(1))
    playerPath.add(EntityBounds.interpolated(query.player, 1f))
    targetPath.add(EntityBounds.interpolated(query.target, 1f))
    var range = overlapPitch(playerPath, targetPath, query.target, query.player.eyeHeight.toDouble(), query.pitch)
    var noob = MathHelper.clamp_double(query.pitch, range[0], range[1])
    if (query.gap < 3.1 && query.player.onGround) {
        val live = HitboxAngles.pitchRange(query.player.getPositionEyes(1f), EntityBounds.currentBox(query.target, true))
        range = doubleArrayOf(range[0].coerceIn(live[0], live[1]), range[1].coerceIn(live[0], live[1]))
        noob = MathHelper.clamp_double(query.pitch, range[0], range[1])
    }
    picker.futureBounds.update(range)
    picker.futurePitch.update(MathHelper.clamp_double(query.pitch, range[0], range[1]))
    picker.noobPitch.update(noob)
}

private fun liveShot(picker: PointPicker, query: AimQuery): Shot {
    val shot = Shot()
    val eyes = query.player.getPositionEyes(1f)
    val targetPos = EntityBounds.interpolated(query.target, 1f)
    val box = EntityBounds.boxAt(query.target, targetPos, true)
    shot.playerFill(query, eyes, box)
    shot.current = query.yaw
    shot.lastGoal = picker.lastYaw
    shot.silencedGoal = picker.plainYaw
    shot.vertical = false
    shot.expanded = YawSpan.range(eyes, box)
    shot.exact = YawSpan.range(eyes, EntityBounds.boxAt(query.target, targetPos, false))
    picker.surface = surfaceBounds(eyes, box, shot.expanded, HitboxAngles.pitchRange(eyes, box))
    shot.hittable = picker.surface?.tightYaw ?: shot.expanded
    shot.clear = picker.surface?.wideYaw ?: shot.expanded
    shot.delayedPitch = picker.futurePitch.value as? Double ?: query.pitch
    shot.delayedBounds = picker.futureBounds.value as? DoubleArray ?: shot.exact
    shot.delayedNoob = picker.noobPitch.value as? Double ?: query.pitch
    shot.firstTick = picker.firstTick
    picker.firstTick = false
    applyFixedYaw(picker, shot, query.gap)
    return shot
}

private fun Shot.playerFill(query: AimQuery, eyes: Vec3, box: net.minecraft.util.AxisAlignedBB) {
    target = query.target
    this.eyes = eyes
    this.box = box
    closest = clampToBox(eyes, box)
    distance = query.gap
    hittable = doubleArrayOf(box.minY, box.maxY)
    clear = hittable
}

private fun applyFixedYaw(picker: PointPicker, shot: Shot, gap: Double) {
    val half = when {
        gap > 3.1 && picker.fixedYawOut -> picker.fixedYawOutSize / 2.0
        picker.fixedYaw -> picker.fixedYawSize / 2.0
        else -> Double.NaN
    }
    if (!half.isFinite()) return
    val center = HitboxAngles.lerpRange(shot.expanded, 0.5)
    val span = YawSpan.interval(MathHelper.wrapAngleTo180_double(center - half), MathHelper.wrapAngleTo180_double(center + half))
    shot.expanded = span
    shot.exact = span
}

private fun leadShot(shot: Shot, query: AimQuery, yaw: Boolean): Shot {
    val eyes = (if (yaw) query.leadPlayer else query.pitchPlayer).addVector(0.0, query.player.eyeHeight.toDouble(), 0.0)
    val targetPos = if (yaw) query.leadTarget else query.pitchTarget
    shot.eyes = eyes
    shot.closest = clampToBox(eyes, EntityBounds.boxAt(query.target, targetPos, true))
    shot.box = EntityBounds.boxAt(query.target, targetPos, true)
    shot.expanded = if (yaw) YawSpan.range(eyes, shot.box) else HitboxAngles.pitchRange(eyes, shot.box)
    shot.exact = shot.expanded.copyOf()
    return shot
}

private fun pitchShot(picker: PointPicker, shot: Shot, query: AimQuery): Shot {
    val eyes = query.player.getPositionEyes(1f)
    val targetPos = EntityBounds.interpolated(query.target, 1f)
    shot.eyes = eyes
    shot.box = EntityBounds.boxAt(query.target, targetPos, true)
    shot.closest = clampToBox(eyes, shot.box)
    shot.expanded = HitboxAngles.pitchRange(eyes, shot.box)
    shot.exact = HitboxAngles.pitchRange(eyes, EntityBounds.boxAt(query.target, targetPos, false))
    shot.current = query.pitch
    shot.lastGoal = picker.lastPitch
    shot.silencedGoal = picker.plainPitch
    shot.vertical = true
    shot.hittable = picker.surface?.tightPitch ?: shot.expanded
    shot.clear = picker.surface?.widePitch ?: shot.expanded
    applyFixedPitch(picker, shot, query.gap)
    return shot
}

private fun applyFixedPitch(picker: PointPicker, shot: Shot, gap: Double) {
    val half = when {
        gap > 3.1 && picker.fixedPitchOut -> picker.fixedPitchOutSize / 2.0
        picker.fixedPitch -> picker.fixedPitchSize / 2.0
        else -> Double.NaN
    }
    if (!half.isFinite()) return
    val center = HitboxAngles.lerpRange(shot.expanded, 0.5)
    val span = doubleArrayOf(center - half, center + half)
    shot.expanded = span
    shot.exact = span
}

private fun absSpeed(query: AimQuery) = abs(query.yawSpeed) > 2.0 || abs(query.pitchSpeed) > 3.0

private fun axisSilence(silence: Silence, shot: Shot, global: Double, fast: Boolean, vertical: Boolean): Double {
    var factor = silence.factor(global)
    if (fast) return 0.0
    if (factor <= 0.0 || silence.silenceOffTarget(false)) return factor
    val onGoal = inside(shot.expanded, shot.lastGoal, vertical) && inside(shot.expanded, shot.silencedGoal, vertical)
    return if (onGoal) factor else 0.0
}

private fun inside(span: DoubleArray, angle: Double, vertical: Boolean): Boolean {
    val position = if (vertical) HitboxAngles.inverseLerp(span, angle) else YawSpan.position(span[0], span[1], angle)
    return position in 0.0..1.0
}

private fun evaluate(shot: Shot, rules: List<AimRule>, silence: Double, vertical: Boolean, keep: Boolean): List<Pair<Double, Double>> {
    val samples = ArrayList<Pair<Double, Double>>()
    for (rule in rules) {
        val weight = rule.weight(shot)
        if (weight != 0.0) {
            if (silence == 0.0 || keep) rule.advance()
            val raw = rule.angle(shot)
            val angle = if (vertical) raw else MathHelper.wrapAngleTo180_double(raw)
            if (silence > 0.0) {
                samples.add(angle to weight * (1.0 - silence))
                samples.add(shot.silencedGoal to weight * silence)
            } else {
                samples.add(angle to weight)
            }
        }
    }
    return samples
}

private data class SampleBlend(
    val yaw: List<Pair<Double, Double>>,
    val leadYaw: List<Pair<Double, Double>>,
    val pitch: List<Pair<Double, Double>>,
    val leadPitch: List<Pair<Double, Double>>,
    val yawFactor: Double,
    val pitchFactor: Double,
)

private fun finish(picker: PointPicker, query: AimQuery, blend: SampleBlend): Vec2 {
    var yaw = if (blend.yaw.isEmpty() && blend.leadYaw.isEmpty()) query.goalYaw else weightedSamples(blend.yaw + blend.leadYaw, true)
    var pitch = if (blend.pitch.isEmpty() && blend.leadPitch.isEmpty()) query.goalPitch else weightedSamples(blend.pitch + blend.leadPitch, false)
    if (!yaw.isFinite()) yaw = query.yaw
    if (!pitch.isFinite()) pitch = query.pitch
    picker.yawOffset.step()
    picker.pitchOffset.step()
    yaw = MathHelper.wrapAngleTo180_double(yaw + picker.yawOffset.sample())
    pitch = MathHelper.clamp_double(pitch + picker.pitchOffset.sample(), -90.0, 90.0)
    picker.lastYaw = yaw
    picker.lastPitch = pitch
    if (blend.yawFactor == 0.0) picker.plainYaw = yaw
    picker.leadYaw = yaw
    if (blend.pitchFactor == 0.0) picker.plainPitch = pitch
    picker.leadPitch = pitch
    return Vec2(yaw, pitch)
}

private fun abs(value: Double) = kotlin.math.abs(value)
