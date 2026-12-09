/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object VClipGlide : FlyMode("VClipGlide") {
    override fun onEnable() {
        val player = mc.thePlayer ?: return
        if (player.onGround) player.setPosition(player.posX, player.posY + 10.0, player.posZ)
    }

    override fun onMotion(event: MotionEvent) {
        val player = mc.thePlayer ?: return
        val input = player.movementInput
        if (input.moveForward == 0f && input.moveStrafe == 0f) {
            player.motionX = 0.0
            player.motionY = 0.0
            player.motionZ = 0.0
            return
        }

        val tick = player.ticksExisted
        if (tick % 40 > 30) {
            if (tick % 40 == 35) {
                player.motionY *= if (tick % 80 == 70) 0.5 else 0.2
            }
            return
        }

        if (tick % 4 == 0) player.motionY = 0.0
        player.motionY *= 0.5
        val horizontal = sqrt(player.motionX * player.motionX + player.motionZ * player.motionZ)
        if (horizontal < 0.4 && horizontal > 0.0 && input.moveForward != 0f) {
            val boost = 0.0199 + Math.random() * 0.01
            player.motionX += -sin(direction) * boost
            player.motionZ += cos(direction) * boost
        }
    }
}
