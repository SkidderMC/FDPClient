/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.intave

import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

// Ported for FDPClient (community port)
object Intave : SpeedMode("Intave") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isMoving) return
        if (player.isInLiquid) return
        if (player.isInWeb) return
        if (player.isOnLadder) return

        if (player.onGround) {
            if (player.hurtTime == 0) {
                strafe(speed + 0.22f)
            }
            player.motionY = 0.35
        }
    }
}