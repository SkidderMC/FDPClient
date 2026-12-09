/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.tryJump

object Minemora1 : FlyMode("Minemora1") {
    override fun onEnable() {
        val player = mc.thePlayer ?: return
        if (player.onGround) player.tryJump()
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        player.motionY += 0.02
        if (player.motionY < -0.16) player.motionY = 0.0
    }
}
