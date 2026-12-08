/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.karhu









































import net.ccbluex.liquidbounce.event.JumpEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump

// Ported for FDPClient (community port)
object Karhu : SpeedMode("Karhu") {
    override fun onTick() {
        val player = mc.thePlayer ?: return
        if (player.isInLiquid) {
            mc.timer.timerSpeed = 1f
            return
        }
        if (player.isInWeb) {
            mc.timer.timerSpeed = 1f
            return
        }
        if (player.isOnLadder) {
            mc.timer.timerSpeed = 1f
            return
        }
        if (!player.isMoving) {
            mc.timer.timerSpeed = 1f
            return
        }

        if (player.onGround) {
            player.tryJump()
            mc.timer.timerSpeed = 1.009f
        } else if (player.motionY > 0.2101) {
            player.motionY *= 0.87
        }
    }

    override fun onJump(event: JumpEvent) {
        event.cancelEvent()
    }
}