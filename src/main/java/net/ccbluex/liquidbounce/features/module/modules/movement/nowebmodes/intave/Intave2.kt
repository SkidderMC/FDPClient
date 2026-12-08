/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave

import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed

// Ported for FDPClient (community port)
object Intave2 : NoWebMode("Intave2") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!player.isInWeb || !player.isMoving) {
            return
        }

        val interval = if (player.isSprinting) 5 else 7
        if (player.ticksExisted % interval != 0) {
            speed = if (player.isSprinting) 0.7f else 0.51f
        } else if (player.movementInput.moveStrafe == 0f && mc.gameSettings.keyBindForward.isKeyDown) {
            player.movementInput.moveForward = 0f
        }
    }
}