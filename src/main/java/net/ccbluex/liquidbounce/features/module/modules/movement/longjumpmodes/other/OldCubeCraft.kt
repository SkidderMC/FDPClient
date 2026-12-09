/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.LongJumpMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper
import kotlin.math.cos
import kotlin.math.sin

object OldCubeCraft : LongJumpMode("OldCubeCraft") {
    private var airTicks = 0

    override fun onEnable() {
        val player = mc.thePlayer ?: return
        airTicks = 0
        if (player.onGround) SelfDamageHelper.damagePacket(player)
    }

    override fun onDisable() {
        mc.timer.timerSpeed = 1f
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        player.jumpMovementFactor = 0.028f
        if (player.onGround) {
            if (player.hurtTime != 0) {
                airTicks = 0
                player.motionY = 0.6
                nudge(0.3)
            }
        } else {
            if (airTicks == 1) nudge(0.2)
            mc.timer.timerSpeed = 0.7f
            if (player.motionY > 0.0) player.motionY += 0.06
            else if (player.motionY > -0.4) player.motionY += 0.042
        }
        airTicks++
    }

    private fun nudge(amount: Double) {
        val player = mc.thePlayer ?: return
        player.motionX += -sin(direction) * amount
        player.motionZ += cos(direction) * amount
    }
}
