/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

object VBhop : SpeedMode("VBhop") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isMoving) return
        if (player.onGround) {
            player.motionY = 0.42 * Speed.vBhopHeight
            strafe()
        } else {
            strafe((0.1f * Speed.vSpeed).coerceAtLeast(0.05f))
        }
    }
}
