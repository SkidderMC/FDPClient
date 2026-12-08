/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.timerrange

import net.ccbluex.liquidbounce.features.module.modules.player.Reach
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import net.ccbluex.liquidbounce.utils.client.minecraft

object TimerRangeSimulation {

    data class AdvantageConstraints(
        val maxTargetHurtTime: Int = 10,
        val onlyOnGround: Boolean = false,
        val notInLiquid: Boolean = false,
    )

    fun combatReach(): Double {
        val reach = if (Reach.handleEvents()) Reach.combatReach else 3f
        return reach.toDouble()
    }

    fun canTimerAdvantage(
        entity: EntityLivingBase,
        timerTicks: Int,
        connectionLagTicks: Int = 0,
        constraints: AdvantageConstraints = AdvantageConstraints(),
    ): Boolean {
        val player = minecraft.thePlayer ?: return false
        if (constraints.onlyOnGround && !player.onGround) return false
        if (constraints.notInLiquid && player.isInLiquid) return false
        if (entity.ticksExisted < 20) return false
        if (entity.hurtTime > constraints.maxTargetHurtTime) return false
        if (player.getDistanceToEntityBox(entity) <= 3f) return false

        val lookahead = (timerTicks + connectionLagTicks).coerceAtLeast(1)
        val sim = SimulatedPlayer.fromClientPlayer(player.movementInput)
        sim.rotationYaw = RotationUtils.currentRotation?.yaw ?: player.rotationYaw
        repeat(lookahead) { sim.tick() }

        val futureEyes = sim.pos.addVector(0.0, player.eyeHeight.toDouble(), 0.0)
        val delta = entity.currPos.subtract(entity.prevPos) *
            (connectionLagTicks.coerceAtLeast(1) / 2.0).coerceAtLeast(1.0)
        val targetBox = entity.hitBox.offset(delta)

        val nearestOnTarget = getNearestPointBB(futureEyes, targetBox)
        if (futureEyes.distanceTo(nearestOnTarget) <= 3.0) return false

        val attackReach = combatReach()

        val eyesNow = player.eyes
        val aimPoint = getNearestPointBB(eyesNow, targetBox)
        return eyesNow.distanceTo(aimPoint) < attackReach
    }
}
