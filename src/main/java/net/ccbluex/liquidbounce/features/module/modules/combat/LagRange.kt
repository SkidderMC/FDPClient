/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.EntityLookup
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawEntityBox
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import java.awt.Color
import kotlin.math.ceil

object LagRange : Module("LagRange", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private val predictTicks by int("PredictTicks", 5, 1..7)
    private val ticks by int("Ticks", 3, 1..7)
    private val correct by boolean("Correct", false)
    private val onlyOnGround by boolean("OnlyOnGround", false)
    private val notInLiquid by boolean("NotInLiquid", false)
    private val stop by boolean("Stop", false)
    private val sTap by boolean("STap", false) { stop }
    private val delayAfterAttack by int("DelayAfterAttack", 0, 0..10000, suffix = "ms")
    private val delayBetweenLags by int("DelayBetweenLags", 0, 0..10000, suffix = "ms")
    private val stopEarly by int("StopEarly", 0, 0..3)
    private val onlyWhileKillAura by boolean("OnlyWhileKillAura", true)
    private val preAimRange by float("PreAimRange", 4f, 0f..15f) { !onlyWhileKillAura }
    private val debug by boolean("Debug", false).subjective()

    private val generalGroup = Configurable("General")
    private val conditionsGroup = Configurable("Conditions")
    private val stopGroup = Configurable("Stop")
    private val targetsGroup = Configurable("Targets")

    init {
        moveValues(generalGroup, "PredictTicks", "Ticks", "Correct", "StopEarly", "Debug")
        moveValues(conditionsGroup, "OnlyOnGround", "NotInLiquid", "DelayAfterAttack", "DelayBetweenLags")
        moveValues(stopGroup, "Stop", "STap")
        moveValues(targetsGroup, "OnlyWhileKillAura", "PreAimRange")
        addValues(listOf(generalGroup, conditionsGroup, stopGroup, targetsGroup))
    }

    private enum class State { NOTHING, CHARGE1, CHARGE2, BURST1, BURST2 }

    private var lagState = State.NOTHING
    private var chargeTicks = 0
    private var charge2Ticks = 0
    private var chargeAmount = 0
    private var velocityReceived = true
    private var inHitRangeAfterCharge = false
    private var lastAttackTime = 0L
    private var lastLagTime = 0L
    private val betweenLagTimer = MSTimer()

    var duringModification = false
        private set

    private var debugStart: Vec3? = null

    override fun onEnable() {
        resetState()
        betweenLagTimer.reset()
    }

    override fun onDisable() {
        resetState()
        mc.skipRenderWorld = false
    }

    private fun resetState() {
        lagState = State.NOTHING
        chargeTicks = 0
        charge2Ticks = 0
        chargeAmount = 0
        duringModification = false
        debugStart = null
    }

    private val entities by EntityLookup<EntityLivingBase> {
        isSelected(it, true) && mc.thePlayer.getDistanceToEntityBox(it) <= preAimRange
    }

    val onPacket = handler<PacketEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        val packet = event.packet

        if (packet is C02PacketUseEntity && packet.action == C02PacketUseEntity.Action.ATTACK) {
            lastAttackTime = System.currentTimeMillis()
        }

        if (packet is S12PacketEntityVelocity && packet.entityID == player.entityId) {
            velocityReceived = true
        }
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        if (lagState != State.NOTHING) return@handler
        if (!inHitRangeAfterCharge || !stop || !sTap) return@handler
        if (velocityReceived) return@handler

        event.originalInput.moveForward = -1f
        event.originalInput.moveStrafe = 0f
    }

    val onPlayerTick = handler<PlayerTickEvent> { event ->
        if (!handleEvents() || event.state != EventState.PRE) return@handler
        if (lagState == State.CHARGE1 || lagState == State.CHARGE2) {
            event.cancelEvent()
            mc.skipRenderWorld = correct
        }
    }

    val onGameTick = handler<GameTickEvent> {
        if (!handleEvents()) return@handler
        val player = mc.thePlayer ?: return@handler

        when (lagState) {
            State.NOTHING -> {
                mc.skipRenderWorld = false
                inHitRangeAfterCharge = false

                if (!betweenLagTimer.hasTimePassed(delayBetweenLags.toLong())) return@handler

                val target = findTarget() ?: return@handler
                if (shouldStartCharge(predictTicks, target)) {
                    chargeTicks = 0
                    lagState = State.CHARGE1
                    velocityReceived = false
                    debugStart = player.currPos
                }
            }

            State.CHARGE1 -> {
                chargeTicks++
                lastLagTime = System.currentTimeMillis()

                val target = findTarget()
                val releaseEarly = shouldReleaseEarly(chargeTicks, target)
                if (chargeTicks >= ticks || releaseEarly || velocityReceived) {
                    inHitRangeAfterCharge = chargeTicks >= 1 && !velocityReceived &&
                        target != null && canHitTargetAfterTicks(target, chargeTicks)
                    chargeAmount = chargeTicks
                    lagState = if (inHitRangeAfterCharge && stop) State.CHARGE2 else State.BURST1
                    charge2Ticks = 0
                    if (lagState == State.BURST1) runBurst(chargeAmount)
                }
            }

            State.CHARGE2 -> {
                charge2Ticks++
                if (charge2Ticks >= chargeAmount || velocityReceived) {
                    lagState = State.BURST2
                    runBurst(charge2Ticks.coerceAtMost(chargeAmount))
                }
            }

            State.BURST1, State.BURST2 -> {
                // burst is applied instantly; return to idle on next tick
                lagState = State.NOTHING
                chargeTicks = 0
                betweenLagTimer.reset()
                mc.skipRenderWorld = false
                duringModification = false
            }
        }
    }

    val onRender3D = handler<Render3DEvent> {
        if (!debug) return@handler
        if (debugStart == null) return@handler
        val player = mc.thePlayer ?: return@handler
        drawEntityBox(player, Color.RED, outline = true)
        drawEntityBox(player, Color.BLUE, outline = true)
    }

    private fun runBurst(amount: Int) {
        val player = mc.thePlayer ?: return
        if (amount <= 0) return

        duringModification = true
        repeat(amount) {
            player.onUpdate()
        }
        lastLagTime = System.currentTimeMillis()
    }

    private fun findTarget(): EntityLivingBase? {
        if (onlyWhileKillAura) {
            return KillAura.target?.takeIf { KillAura.handleEvents() }
        }
        return entities.minByOrNull { mc.thePlayer.getDistanceToEntityBox(it) }
    }

    private fun shouldStartCharge(predict: Int, target: EntityLivingBase?): Boolean {
        val player = mc.thePlayer ?: return false
        if (target == null) return false
        if (onlyOnGround && !player.onGround) return false
        if (notInLiquid && player.isInLiquid) return false
        if (player.getDistanceToEntityBox(target) < 3f) return false
        if (target.ticksExisted < 20) return false

        for (i in predict downTo 1) {
            if (canHitTargetAfterTicks(target, i)) return true
        }
        return false
    }

    private fun shouldReleaseEarly(tick: Int, target: EntityLivingBase?): Boolean {
        val player = mc.thePlayer ?: return true
        if (target == null) return true
        if (target.ticksExisted < 20) return true

        val lookahead = tick + stopEarly
        val sim = SimulatedPlayer.fromClientPlayer(player.movementInput)
        sim.rotationYaw = RotationUtils.currentRotation?.yaw ?: player.rotationYaw
        repeat((lookahead - 1).coerceAtLeast(0)) { sim.tick() }

        val eyes = sim.pos.addVector(0.0, player.eyeHeight.toDouble(), 0.0)
        val targetPos = target.currPos
        val half = target.width / 2f
        val box = AxisAlignedBB(
            targetPos.xCoord - half, targetPos.yCoord, targetPos.zCoord - half,
            targetPos.xCoord + half, targetPos.yCoord + target.height, targetPos.zCoord + half,
        ).expand(target.collisionBorderSize.toDouble(), target.collisionBorderSize.toDouble(), target.collisionBorderSize.toDouble())

        val nearest = getNearestPointBB(eyes, box)
        return eyes.distanceTo(nearest) <= 3.0
    }

    private fun canHitTargetAfterTicks(target: EntityLivingBase, futureTicks: Int): Boolean {
        val player = mc.thePlayer ?: return false
        if (System.currentTimeMillis() - lastAttackTime < delayAfterAttack) return false
        if (onlyOnGround && !player.onGround) return false
        if (notInLiquid && player.isInLiquid) return false
        if (target.ticksExisted < 20) return false

        val eyesNow = player.eyes
        if (eyesNow.distanceTo(getNearestPointBB(eyesNow, target.hitBox)) <= 3.0) return false

        val sim = SimulatedPlayer.fromClientPlayer(player.movementInput)
        sim.rotationYaw = RotationUtils.currentRotation?.yaw ?: player.rotationYaw
        repeat(futureTicks) { sim.tick() }

        val futureEyes = sim.pos.addVector(0.0, player.eyeHeight.toDouble(), 0.0)
        val delta = target.currPos.subtract(target.prevPos) * ceil(futureTicks / 2.0).coerceAtLeast(1.0)
        val predictedBox = target.hitBox.offset(delta)
        return futureEyes.distanceTo(getNearestPointBB(futureEyes, predictedBox)) <= 3.0
    }
}
