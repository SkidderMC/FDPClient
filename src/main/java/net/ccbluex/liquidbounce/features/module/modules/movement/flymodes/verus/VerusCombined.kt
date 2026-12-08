@file:Suppress("CyclomaticComplexMethod", "ComplexCondition")

/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.verus

import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.stopXZ
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper
import kotlin.math.cos
import kotlin.math.sin

/**
 * Verus combined: glide until self-damage lands, then timer-boosted creative-style fly.
 */
object VerusCombined : FlyMode("VerusCombined") {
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

        if (!selfDamaged && player.onGround && (player.motionX != 0.0 || player.motionZ != 0.0)) {
            SelfDamageHelper.damageVerusShort(player)
            selfDamaged = true
        }

        if (player.hurtTime != 0) {
            damageReceived = true
        }

        if (!damageReceived) {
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
                player.motionX += -sin(yaw) * 0.01
                player.motionZ += cos(yaw) * 0.01
            }
        } else {
            player.motionY = when {
                mc.gameSettings.keyBindJump.isKeyDown -> 1.5
                mc.gameSettings.keyBindSneak.isKeyDown -> -1.5
                else -> 0.0
            }
        }
    }

    override fun onMotion(event: MotionEvent) {
        if (!damageReceived) return
        mc.timer.timerSpeed = 0.3f
        strafe(Flight.verusCombinedSpeed)
    }
}
