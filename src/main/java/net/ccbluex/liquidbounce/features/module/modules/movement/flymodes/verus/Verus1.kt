/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.verus

import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import kotlin.math.cos
import kotlin.math.sin

/**
 * Verus hop-fly: jump on ground, then re-boost Y every ~0.76 rise with a 45° strafe offset.
 */
object Verus1 : FlyMode("Verus1") {
    private var lastJumpY = 0.0

    override fun onEnable() {
        lastJumpY = mc.thePlayer?.posY ?: 0.0
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (player.onGround) {
            lastJumpY = player.posY
            player.tryJump()
        }

        if (player.posY > lastJumpY + 0.76) {
            if (player.movementInput.moveForward > 0f) {
                val yaw = direction + Math.toRadians(45.0)
                player.motionX = -sin(yaw) * 0.35
                player.motionZ = cos(yaw) * 0.35
            }
            player.motionY = 0.42
            lastJumpY = player.posY
        }
    }
}
