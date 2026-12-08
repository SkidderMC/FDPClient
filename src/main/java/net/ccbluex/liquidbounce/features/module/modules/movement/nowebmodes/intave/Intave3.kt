/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave

import net.ccbluex.liquidbounce.features.module.modules.movement.NoWeb
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed

// Ported for FDPClient (community port)
object Intave3 : NoWebMode("Intave3") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isInWeb) {
            return
        }

        player.movementInput.sneak = true
        player.isSneaking = true
        if (NoWeb.intave3FullSpeed) {
            val current = speed.coerceAtLeast(0.2f)
            speed = current
            player.jumpMovementFactor = 0.2f
        }
    }
}