/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.curve.DeltaCandidate
import net.ccbluex.liquidbounce.utils.rotation.curve.MouseSimulator
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.IntervalSignal
import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3

/** Mouse-solved aim. The point picker supplies the goal; three substeps move toward it. */
@Suppress("TooManyFunctions")
object AimStack {
    private val mouse = MouseSimulator()
    private val clock = ForecastClock()
    private val picker = PointPicker(clock)
    private val advanced = AdvancedTurn()
    private val aimSpeed = IntervalSignal(15.0, 20.0)
    private val initialSpeed = IntervalSignal(30.0, 40.0)
    private val largeSpeedSignal = IntervalSignal(30.0, 40.0)
    private val preDecel = IntervalSignal(1.0, 1.0)
    private val postDecel = IntervalSignal(1.0, 1.0)
    private val postHigh = IntervalSignal(2.0, 2.0)
    private val resyncRecalc = RandomizedSpan(1.0, 1.0)
    private val noiseRecalc = RandomizedSpan(1.0, 5.0)
    private var actualYaw = 0.0
    private var actualPitch = 0.0
    private var baseYaw = 0.0
    private var basePitch = 0.0
    private var lastId = Int.MIN_VALUE
    private var lastTick = -1
    private var resyncCooldown = 0
    private var resyncQueued = false
    private var resyncPending = false
    private var lookaheadLeft = 0
    private var cached: Vec2? = null
    private var largeSpeed = 600.0
    private var largeAngle = 30.0
    private var speedScale = 1.0
    private var resyncAtGoal = false
    private var resyncChanceTicks = 0
    private var noiseTicks = 0
    private var primed = false

    init {
        mouse.onGoalReached = { reached() }
        mouse.onResync = { queueResync() }
    }

    fun reset() {
        primed = false
        cached = null
        lastId = Int.MIN_VALUE
        lastTick = -1
        mouse.velocity = Vec2.ZERO
        mouse.resyncStepThreshold = -1
        picker.reset(0.0, 0.0)
        advanced.generate(0f, 0)
    }

    fun capture(): AimMemory {
        val memory = AimMemory()
        memory.velocityX = mouse.velocity.x
        memory.velocityY = mouse.velocity.y
        memory.acceleration = mouse.baseAcceleration
        memory.actualYaw = actualYaw
        memory.actualPitch = actualPitch
        memory.baseYaw = baseYaw
        memory.basePitch = basePitch
        memory.lastYaw = picker.lastYaw
        memory.lastPitch = picker.lastPitch
        memory.plainYaw = picker.plainYaw
        memory.plainPitch = picker.plainPitch
        memory.lastId = lastId
        memory.lastTick = lastTick
        memory.resyncCooldown = resyncCooldown
        memory.resyncQueued = resyncQueued
        memory.resyncPending = resyncPending
        memory.lookaheadLeft = lookaheadLeft
        memory.cachedYaw = cached?.x ?: 0.0
        memory.cachedPitch = cached?.y ?: 0.0
        memory.cacheValid = cached != null
        memory.largeSpeed = largeSpeed
        memory.primed = primed
        memory.firstTick = picker.firstTick
        memory.baseTick = clock.baseTick
        memory.lookaheadTicks = clock.lookaheadTicks
        memory.lookaheadEnd = clock.lookaheadEnd
        memory.candidates = advanced.capture()
        return memory
    }

    fun restore(memory: AimMemory) {
        mouse.velocity = Vec2(memory.velocityX, memory.velocityY)
        mouse.baseAcceleration = memory.acceleration
        actualYaw = memory.actualYaw
        actualPitch = memory.actualPitch
        baseYaw = memory.baseYaw
        basePitch = memory.basePitch
        picker.lastYaw = memory.lastYaw
        picker.lastPitch = memory.lastPitch
        picker.plainYaw = memory.plainYaw
        picker.plainPitch = memory.plainPitch
        lastId = memory.lastId
        lastTick = memory.lastTick
        resyncCooldown = memory.resyncCooldown
        resyncQueued = memory.resyncQueued
        resyncPending = memory.resyncPending
        lookaheadLeft = memory.lookaheadLeft
        cached = if (memory.cacheValid) Vec2(memory.cachedYaw, memory.cachedPitch) else null
        largeSpeed = memory.largeSpeed
        primed = memory.primed
        picker.firstTick = memory.firstTick
        clock.baseTick = memory.baseTick
        clock.lookaheadTicks = memory.lookaheadTicks
        clock.lookaheadEnd = memory.lookaheadEnd
        advanced.restore(memory.candidates)
    }

    fun turn(player: EntityLivingBase, target: EntityLivingBase, current: Rotation, goal: Rotation, settings: RotationSettings): Rotation {
        speedScale = settings.trackSpeed.toDouble() / 0.35
        largeAngle = settings.trackLargeAngle.toDouble()
        val switched = !primed || lastId != target.entityId || lastTick + 1 != player.ticksExisted || diverged(current)
        if (switched) prime(current)
        lastId = target.entityId
        lastTick = player.ticksExisted
        primed = true
        if (!actualYaw.isFinite()) actualYaw = current.yaw.toDouble()
        if (!actualPitch.isFinite()) actualPitch = current.pitch.toDouble()
        refreshChances()
        clock.update(player, target)
        val aim = resolve(player, target, current, goal)
        return integrate(aim)
    }

    private fun diverged(current: Rotation): Boolean {
        val yawGap = net.ccbluex.liquidbounce.utils.rotation.math.YawSpan.shortest(current.yaw.toDouble(), actualYaw)
        return yawGap > 1.0 || kotlin.math.abs(actualPitch - current.pitch) > 1.0
    }

    private fun prime(current: Rotation) {
        val yaw = MathHelper.wrapAngleTo180_double(current.yaw.toDouble())
        val pitch = current.pitch.toDouble()
        baseYaw = yaw
        basePitch = pitch
        actualYaw = yaw
        actualPitch = pitch
        picker.reset(yaw, pitch)
        mouse.velocity = Vec2.ZERO
        mouse.resyncStepThreshold = -1
        advanced.generate(1.2f, 12)
        mouse.setAcceleration(initialSpeed.sample() * 20.0 * speedScale, false)
        applyBrakes()
        largeSpeed = largeSpeedSignal.sample() * 20.0 * speedScale
        cached = null
    }

    private fun refreshChances() {
        if (resyncChanceTicks == 0) {
            resyncAtGoal = false
            resyncChanceTicks = resyncRecalc.nextInt().coerceAtLeast(1)
        } else {
            resyncChanceTicks--
        }
        if (noiseTicks == 0) {
            mouse.disableNoiseNearTarget = false
            noiseTicks = noiseRecalc.nextInt().coerceAtLeast(1)
        } else {
            noiseTicks--
        }
    }

    private fun resolve(player: EntityLivingBase, target: EntityLivingBase, current: Rotation, goal: Rotation): Vec2 {
        val held = cached
        if (held != null && clock.lookaheadEnd >= player.ticksExisted && lookaheadLeft > 0) {
            lookaheadLeft--
            return held
        }
        val yawForecast = clock.yaw
        val pitchForecast = clock.pitch
        val playerPos = yawForecast?.get(0)?.playerPos ?: EntityBounds.interpolated(player, 1f)
        val targetPos = yawForecast?.get(0)?.targetPos ?: EntityBounds.interpolated(target, 1f)
        val pitchPlayer = pitchForecast?.get(0)?.playerPos ?: playerPos
        val pitchTarget = pitchForecast?.get(0)?.targetPos ?: targetPos
        val yawSpeed = ((yawForecast?.get(0)?.angularVelocity ?: 0.0) + (yawForecast?.get(1)?.angularVelocity ?: 0.0)) / 2.0
        val pitchSpeed = ((pitchForecast?.get(0)?.angularVelocity ?: 0.0) + (pitchForecast?.get(1)?.angularVelocity ?: 0.0)) / 2.0
        val query = AimQuery()
        query.player = player
        query.target = target
        query.leadPlayer = playerPos
        query.leadTarget = targetPos
        query.pitchPlayer = pitchPlayer
        query.pitchTarget = pitchTarget
        query.yaw = current.yaw.toDouble()
        query.pitch = current.pitch.toDouble()
        query.goalYaw = goal.yaw.toDouble()
        query.goalPitch = goal.pitch.toDouble()
        query.gap = clock.lead.minDistance(player, target, 4)
        query.yawSpeed = yawSpeed
        query.pitchSpeed = pitchSpeed
        val selected = picker.select(query)
        val picked = advanced.refine(selected.x, selected.y, player.getPositionEyes(1f), EntityBounds.currentBox(target, true))
        cached = picked
        lookaheadLeft = clock.lookaheadTicks
        mouse.clearCap()
        return picked
    }

    private fun integrate(aim: Vec2): Rotation {
        val yawError = doubleArrayOf(EntityBounds.signedDelta(baseYaw, MathHelper.wrapAngleTo180_double(aim.x)))
        val pitchError = doubleArrayOf(aim.y - basePitch)
        val distance = Math.sqrt(yawError[0] * yawError[0] + pitchError[0] * pitchError[0])
        if (distance > largeAngle) mouse.setAcceleration(largeSpeed, false)
        capForLookahead(yawError[0], pitchError[0])
        val yawSpeed = ((clock.yaw?.get(0)?.angularVelocity ?: 0.0) + (clock.yaw?.get(1)?.angularVelocity ?: 0.0)) / 2.0
        val delta = mouse.tick({ yawError[0] }, { pitchError[0] }, yawSpeed / 0.15, 3) { _, _, _ ->
            tickCooldown()
            if (resyncQueued && resyncCooldown == 0) fireResync()
            if (resyncPending) {
                baseYaw = actualYaw
                basePitch = actualPitch
                yawError[0] = EntityBounds.signedDelta(baseYaw, MathHelper.wrapAngleTo180_double(aim.x))
                pitchError[0] = aim.y - basePitch
                resyncPending = false
            }
        }
        stepSignals()
        baseYaw = MathHelper.wrapAngleTo180_double(baseYaw + delta.base.x * 0.15)
        basePitch = MathHelper.clamp_double(basePitch + delta.base.y * 0.15, -90.0, 90.0)
        actualYaw = MathHelper.wrapAngleTo180_double(actualYaw + delta.noisy.x * 0.15)
        actualPitch = MathHelper.clamp_double(actualPitch + delta.noisy.y * 0.15, -90.0, 90.0)
        return Rotation(actualYaw.toFloat(), actualPitch.toFloat())
    }

    private fun capForLookahead(yawError: Double, pitchError: Double) {
        if (mouse.effectiveAcceleration() == 0.0 || clock.lookaheadTicks <= 0 || lookaheadLeft < 0) return
        val accel = mouse.effectiveAcceleration()
        val steps = lookaheadLeft * 3 + 3
        val yawAccel = solveLookahead(yawError / 0.15, mouse.velocity.x, accel, steps)
        val pitchAccel = solveLookahead(pitchError / 0.15, mouse.velocity.y, accel, steps)
        mouse.setAcceleration(maxOf(yawAccel, pitchAccel), true)
    }

    private fun solveLookahead(distance: Double, velocity: Double, accel: Double, steps: Int): Double {
        val config = net.ccbluex.liquidbounce.utils.rotation.curve.MouseTrajectory(distance, velocity, 0.0, accel, accel, accel)
        return net.ccbluex.liquidbounce.utils.rotation.curve.solveAcceleration(steps, config, mouse.limits).maxAcceleration
    }

    private fun stepSignals() {
        aimSpeed.step()
        largeSpeedSignal.step()
        initialSpeed.step()
        preDecel.step()
        postDecel.step()
        postHigh.step()
    }

    private fun tickCooldown() {
        if (resyncCooldown > 0) resyncCooldown--
    }

    private fun queueResync() {
        if (resyncCooldown > 0) resyncQueued = true else fireResync()
    }

    private fun fireResync() {
        resyncCooldown = 0
        resyncQueued = false
        resyncPending = true
    }

    private fun reached() {
        if (resyncAtGoal) queueResync()
        mouse.setAcceleration(aimSpeed.sample() * 20.0 * speedScale, false)
        mouse.clearCap()
        applyBrakes()
        largeSpeed = largeSpeedSignal.sample() * 20.0 * speedScale
        if (lookaheadLeft > 0) clock.forceRecompute = true
        lookaheadLeft = 0
        cached = null
    }

    private fun applyBrakes() {
        mouse.limits.pre = preDecel.sample()
        mouse.limits.post = postDecel.sample()
        mouse.limits.postHigh = postHigh.sample()
        mouse.limits.highSpeedDegrees = 10.0
    }
}

class AimMemory {
    var velocityX = 0.0
    var velocityY = 0.0
    var acceleration = 0.0
    var actualYaw = 0.0
    var actualPitch = 0.0
    var baseYaw = 0.0
    var basePitch = 0.0
    var lastYaw = 0.0
    var lastPitch = 0.0
    var plainYaw = 0.0
    var plainPitch = 0.0
    var lastId = 0
    var lastTick = 0
    var resyncCooldown = 0
    var resyncQueued = false
    var resyncPending = false
    var lookaheadLeft = 0
    var cachedYaw = 0.0
    var cachedPitch = 0.0
    var cacheValid = false
    var largeSpeed = 0.0
    var primed = false
    var firstTick = true
    var baseTick = 0
    var lookaheadTicks = 0
    var lookaheadEnd = 0
    var candidates: List<DeltaCandidate> = emptyList()
}
