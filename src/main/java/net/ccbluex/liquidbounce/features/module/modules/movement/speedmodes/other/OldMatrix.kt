/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.event.JumpEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import kotlin.math.cos
import kotlin.math.sin

object OldMatrix : SpeedMode("OldMatrix") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isMoving) mc.gameSettings.keyBindJump.pressed = true
        if (player.motionX == 0.0 && player.motionZ == 0.0) return
        if (player.isMoving) return
        player.motionY -= 0.009998999536037445
        if (player.onGround) {
            strafe()
        } else if (player.movementInput.moveForward > 0f && player.movementInput.moveStrafe != 0f) {
            player.speedInAir = 0.02f
        } else {
            player.speedInAir = 0.0208f
        }
    }

    override fun onJump(event: JumpEvent) {
        val player = mc.thePlayer ?: return
        val boost = if (player.isMoving) 0.02 else 0.002
        player.motionX += -sin(direction) * boost
        player.motionZ += cos(direction) * boost
    }
}
