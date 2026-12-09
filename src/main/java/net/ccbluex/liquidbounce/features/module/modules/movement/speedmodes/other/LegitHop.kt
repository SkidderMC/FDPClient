/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving

object LegitHop : SpeedMode("LegitHop") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isMoving) mc.gameSettings.keyBindJump.pressed = true
    }
}
