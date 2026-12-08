/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.minecraft.client.settings.GameSettings
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Offsets yaw by 45° while airborne so server-side movement favors diagonal hops.
 */
object FortyFiveDegree : SpeedMode("FortyFiveDegree") {
    private var yawOffsetApplied = false
    private var previousYaw: Float? = null

    override fun onEnable() {
        yawOffsetApplied = false
        previousYaw = null
    }

    override fun onDisable() {
        previousYaw?.let { yaw ->
            mc.thePlayer?.rotationYaw = yaw
        }
        previousYaw = null
        yawOffsetApplied = false
    }

    override fun onTick() {
        val player = mc.thePlayer ?: return
        yawOffsetApplied = false

        if (!shouldActivate()) {
            previousYaw?.let { player.rotationYaw = it }
            previousYaw = null
            return
        }

        if (previousYaw == null) {
            previousYaw = player.rotationYaw
        }

        val forward = player.movementInput.moveForward
        val strafe = player.movementInput.moveStrafe
        val baseYaw = if (Speed.fortyFiveOmni) {
            Math.toDegrees(
                atan2(
                    -(strafe * cos(Math.toRadians(player.rotationYaw.toDouble())) +
                        forward * sin(Math.toRadians(player.rotationYaw.toDouble()))),
                    forward * cos(Math.toRadians(player.rotationYaw.toDouble())) -
                        strafe * sin(Math.toRadians(player.rotationYaw.toDouble()))
                )
            ).toFloat()
        } else {
            previousYaw ?: player.rotationYaw
        }

        val jumping = Speed.fortyFiveAutoJump ||
            GameSettings.isKeyDown(mc.gameSettings.keyBindJump)

        player.rotationYaw = if (player.onGround && jumping) {
            baseYaw
        } else {
            val sign = when {
                Speed.fortyFiveOmni -> 1
                player.movementInput.moveStrafe > 0f -> 1
                player.movementInput.moveStrafe < 0f -> -1
                else -> 1
            }
            baseYaw - 45f * sign
        }
        yawOffsetApplied = true
    }

    fun onMovementInput(event: MovementInputEvent) {
        if (!yawOffsetApplied || !shouldActivate()) return
        if (Speed.fortyFiveAutoJump) {
            event.originalInput.jump = true
        }
    }

    private fun shouldActivate(): Boolean {
        val player = mc.thePlayer ?: return false
        if (mc.currentScreen != null) return false
        return player.isMoving || !Speed.fortyFiveOnlyWhileMove
    }
}
