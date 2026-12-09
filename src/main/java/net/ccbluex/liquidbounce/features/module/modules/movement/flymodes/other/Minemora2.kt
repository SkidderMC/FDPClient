/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.tryJump

object Minemora2 : FlyMode("Minemora2") {
    override fun onEnable() {
        val player = mc.thePlayer ?: return
        if (player.onGround) player.tryJump()
        mc.timer.timerSpeed = 0.8f
    }

    override fun onDisable() {
        mc.timer.timerSpeed = 1f
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.motionY > 0.0) player.motionY += 0.02
        if (player.ticksExisted % 4 == 0 && player.motionY < 0.0) {
            player.motionY = 0.02
            mc.timer.timerSpeed = 0.6f
        } else {
            mc.timer.timerSpeed = 0.8f
        }
    }
}
