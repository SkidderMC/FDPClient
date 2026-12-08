/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.verus

import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.stopXZ
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper

/**
 * Old Verus damage-fly: freeze until hurt, then timer + spoofed ground strafe.
 */
object OldVerus : FlyMode("OldVerus") {
    private var damageReceived = false
    private var selfDamaged = false

    override fun onEnable() {
        damageReceived = false
        selfDamaged = false
    }

    override fun onDisable() {
        mc.thePlayer?.stopXZ()
        mc.timer.timerSpeed = 1f
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (!selfDamaged && (player.onGround || !Flight.oldVerusOnlyOnGround)) {
            SelfDamageHelper.damageVerusShort(player)
            selfDamaged = true
        }

        if (player.hurtTime != 0) {
            damageReceived = true
        }

        if (!damageReceived && selfDamaged) {
            player.motionX = 0.0
            player.motionZ = 0.0
            mc.gameSettings.keyBindJump.pressed = false
            return
        }

        if (!damageReceived) return

        mc.timer.timerSpeed = 0.3f
        player.motionY = when {
            mc.gameSettings.keyBindJump.isKeyDown -> 1.5
            mc.gameSettings.keyBindSneak.isKeyDown -> -1.5
            else -> 0.0
        }
        player.onGround = true
        strafe(Flight.oldVerusSpeed)
    }
}
