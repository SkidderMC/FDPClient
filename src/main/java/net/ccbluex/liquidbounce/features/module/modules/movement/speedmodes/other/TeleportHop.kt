/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import kotlin.math.cos
import kotlin.math.sin

object TeleportHop : SpeedMode("TeleportHop") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.onGround) {
            nudge(0.2)
            player.motionY = 0.0
            player.setPosition(player.posX, player.posY + 0.42, player.posZ)
        } else {
            player.motionY *= 1.3
            if (player.ticksExisted % 5 == 0) nudge(0.02)
        }
    }

    private fun nudge(amount: Double) {
        val player = mc.thePlayer ?: return
        player.motionX += -sin(direction) * amount
        player.motionZ += cos(direction) * amount
    }
}
