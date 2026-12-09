/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.event.JumpEvent
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import org.lwjgl.input.Keyboard

object OldMinemora : SpeedMode("OldMinemora") {
    private var jumpCount = 0

    override fun onEnable() {
        jumpCount = 0
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isMoving) mc.gameSettings.keyBindJump.pressed = true
        if (player.isCollidedHorizontally) jumpCount = 0
        else if (!player.onGround) player.motionY -= 0.02
    }

    override fun onMove(event: MoveEvent) {
        val player = mc.thePlayer ?: return
        if (player.movementInput.moveStrafe == 0f && jumpCount > 1 &&
            Keyboard.isKeyDown(mc.gameSettings.keyBindJump.keyCode)
        ) {
            player.motionX *= 1.02
            player.motionZ *= 1.02
        }
        event.y -= 0.01
        event.x *= 1.0123000144958496
        event.z *= 1.0123000144958496
    }

    override fun onJump(event: JumpEvent) {
        jumpCount++
    }
}
