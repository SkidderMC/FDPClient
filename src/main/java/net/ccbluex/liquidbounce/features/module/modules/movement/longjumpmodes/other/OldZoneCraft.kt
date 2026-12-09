/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.other

import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.LongJumpMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper

object OldZoneCraft : LongJumpMode("OldZoneCraft") {
    private var boosted = false

    override fun onEnable() {
        boosted = false
        mc.thePlayer?.let { SelfDamageHelper.damageVerusShort(it) }
    }

    override fun onDisable() {
        mc.timer.timerSpeed = 1f
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.hurtTime > 0) {
            mc.timer.timerSpeed = 1.2f
            strafe(0.48f)
            player.motionY = 0.62
            boosted = true
        } else {
            mc.timer.timerSpeed = 1f
        }
        if (boosted && player.fallDistance > 0f) player.motionY = -0.1
    }

    fun onMovementInput(event: MovementInputEvent) {
        event.originalInput.moveForward = if (boosted) 1f else 0f
    }
}
