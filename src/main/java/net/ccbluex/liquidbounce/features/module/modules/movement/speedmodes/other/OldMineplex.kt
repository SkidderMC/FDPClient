/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

object OldMineplex : SpeedMode("OldMineplex") {
    private var airTicks = 0
    private var speedStage = -2

    override fun onEnable() {
        speedStage = -2
        airTicks = 0
    }

    override fun onDisable() {
        speedStage = -2
        airTicks = 0
        mc.timer.timerSpeed = 1f
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isMoving && player.onGround) {
            if (speedStage < 0) speedStage++
            if (player.posY != player.posY.toInt().toDouble()) speedStage = -2
            player.tryJump()
            airTicks = 0
            strafe(0.2f)
            player.motionX = -player.motionX
            player.motionZ = -player.motionZ
            mc.timer.timerSpeed = 1f
            return
        }

        if (!player.isMoving) return
        if (player.isCollidedHorizontally) {
            speedStage = -2
            return
        }

        airTicks++
        if (player.motionY < -0.4) return
        if (player.motionY < 0.0) player.motionY += 0.033
        if (player.motionY > 0.0) player.motionY += 0.03
        if (player.moveStrafing != 0f) speedStage = if (airTicks < 1) airTicks else 0
        val speed = 0.61f - airTicks / 100f + speedStage / 7f
        strafe(speed)
    }
}
