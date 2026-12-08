/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.vulcan

import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import kotlin.math.sqrt

// Ported for FDPClient (community port)
object VulcanYPort : SpeedMode("VulcanYPort") {
    private var activeMoveTicks = 0

    override fun onMotion() {
        val player = mc.thePlayer ?: return
        val previousTicks = activeMoveTicks
        activeMoveTicks = 0

        val slipperiness = mc.theWorld.getBlockState(
            player.position.add(0, -1, 0)
        ).block.slipperiness
        if (slipperiness > 0.601f) return
        if (player.movementInput.jump) return
        if (player.fallDistance > 0.42f) return
        if (player.hurtTime > 0) return

        val forward = player.movementInput.moveForward
        val strafe = player.movementInput.moveStrafe
        if (forward == 0f && strafe == 0f) {
            return
        }

        activeMoveTicks = previousTicks + 1
        player.motionY = if (player.ticksExisted % 3 == 2) {
            0.41999998688697815
        } else {
            -0.0784000015258789
        }
    }

    override fun onMove(event: MoveEvent) {
        if (activeMoveTicks < 6) {
            return
        }

        val player = mc.thePlayer ?: return
        val slipperiness = mc.theWorld.getBlockState(
            player.position.add(0, -1, 0)
        ).block.slipperiness
        if (slipperiness > 0.601f) return
        if (player.hurtTime > 0) return
        if (player.movementInput.jump) return
        if (player.fallDistance > 0.42f) return

        val forward = player.movementInput.moveForward
        val strafe = player.movementInput.moveStrafe
        if (forward == 0f && strafe == 0f) {
            return
        }

        val scale = when (player.ticksExisted % 3) {
            0 -> 0.54121
            1 -> 0.30113
            else -> 0.4041
        }

        val yaw = MovementUtils.getMovementDirection(forward, strafe, player.rotationYaw)
        val radians = Math.toRadians(yaw.toDouble())
        var motionX = -kotlin.math.sin(radians) * scale
        var motionZ = kotlin.math.cos(radians) * scale
        val length = sqrt(motionX * motionX + motionZ * motionZ)
        if (length > 0.0) {
            motionX = motionX / length * scale
            motionZ = motionZ / length * scale
            event.x = motionX
            event.z = motionZ
        }
    }
}