/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.polar

import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

// Ported for FDPClient (community port)
object Polar : NoWebMode("Polar") {
    private var webTicks = 0

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isInWeb) {
            webTicks = 0
            return
        }

        webTicks++
        if (player.onGround && webTicks >= 2 && mc.gameSettings.keyBindForward.isKeyDown) {
            player.motionY = 1.0E-5
            strafe(0.34f)
        } else if (!player.onGround && webTicks >= 2) {
            val airTicksInWeb = webTicks - if (player.onGround) 0 else 1
            player.jumpMovementFactor = if (airTicksInWeb > 1) 1f else 0.45f
        }
    }
}