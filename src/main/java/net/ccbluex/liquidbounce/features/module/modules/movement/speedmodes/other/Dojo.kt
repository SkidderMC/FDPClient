/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed

// Ported for FDPClient (community port)
object Dojo : SpeedMode("Dojo") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isMoving) return
        if (player.isInLiquid) return
        if (player.isInWeb) return
        if (player.isOnLadder) return

        if (player.onGround) {
            player.tryJump()
            speed = Speed.dojoMultiplier * speed
        }
    }
}