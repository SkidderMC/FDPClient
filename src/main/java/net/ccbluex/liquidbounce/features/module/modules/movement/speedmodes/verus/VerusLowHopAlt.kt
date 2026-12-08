/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.verus

import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.stopXZ
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

/**
 * Alternate Verus low-hop: jump then instantly pull motionY down; suppresses jump key.
 * Kept as VerusLowHopAlt alongside VerusLowHop / VerusLowHopNew.
 */
object VerusLowHopAlt : SpeedMode("VerusLowHopAlt") {
    private var justJumped = false

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isInLiquid || player.isInWeb || player.isOnLadder) return

        if (!player.isMoving) {
            player.stopXZ()
            return
        }

        // Suppress vanilla jump input so only the scripted hop runs.
        mc.gameSettings.keyBindJump.pressed = false

        if (player.onGround) {
            player.tryJump()
            justJumped = true
        } else if (justJumped) {
            if (!player.isCollidedHorizontally) {
                player.motionY = -0.0784000015258789
            }
            justJumped = false
        }

        strafe(0.34f)
    }
}
