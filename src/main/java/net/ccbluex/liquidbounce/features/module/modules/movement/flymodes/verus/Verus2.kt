/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.verus

import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Verus glide-fly: optional mid-air jumps, clamps fall speed, keeps horizontal velocity.
 */
object Verus2 : FlyMode("Verus2") {

    override fun onMotion(event: MotionEvent) {
        val player = mc.thePlayer ?: return
        val current = speed.toDouble()

        if (mc.gameSettings.keyBindJump.isKeyDown &&
            !player.isCollidedVertically &&
            player.ticksExisted % 2 == 0
        ) {
            player.tryJump()
        }

        if (!mc.gameSettings.keyBindJump.isKeyDown && player.motionY < -0.07840000152) {
            player.motionY = -0.07840000152
        }

        if (player.isMoving) {
            val yaw = Math.toRadians(player.rotationYaw.toDouble())
            player.motionX = -sin(yaw) * current
            player.motionZ = cos(yaw) * current
            // Tiny forward nudge keeps Verus from resetting horizontal speed.
            val nudge = 0.01
            player.motionX += -sin(yaw) * nudge
            player.motionZ += cos(yaw) * nudge
            val horiz = sqrt(player.motionX * player.motionX + player.motionZ * player.motionZ).toFloat()
            if (horiz > 0f) {
                strafe(horiz)
            }
        }
    }
}
