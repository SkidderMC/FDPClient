/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

// Ported for FDPClient (community port)
object Sentry : SpeedMode("Sentry") {
    private var airTicks = 0

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isMoving) return
        if (player.isInLiquid) return
        if (player.isInWeb) return
        if (player.isOnLadder) return

        airTicks++
        if (player.onGround) {
            player.motionY = 0.4
            strafe(speed + 0.2f)
            airTicks = 0
        }
        strafe()
    }

    override fun onMove(event: MoveEvent) {
        if (event.y < 0.0) {
            event.y -= 0.07999999821186066
        }
    }
}