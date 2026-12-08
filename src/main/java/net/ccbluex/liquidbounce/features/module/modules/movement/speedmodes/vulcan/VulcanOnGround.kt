/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.vulcan

import net.ccbluex.liquidbounce.event.JumpEvent
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.minecraft.entity.SharedMonsterAttributes
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.potion.Potion
import kotlin.math.sqrt

// Ported for FDPClient (community port)
object VulcanOnGround : SpeedMode("VulcanOnGround") {
    private var spoofingAirGround = false

    override fun onMove(event: MoveEvent) {
        val player = mc.thePlayer ?: return
        if (!player.onGround || player.hurtTime > 0 || player.movementInput.jump) {
            return
        }

        val slipperiness = mc.theWorld.getBlockState(
            player.position.add(0, -1, 0)
        ).block.slipperiness
        if (slipperiness > 0.601f) {
            return
        }

        val forward = player.movementInput.moveForward
        val strafe = player.movementInput.moveStrafe
        if (forward == 0f && strafe == 0f) {
            return
        }

        var speedBoost = 0.0
        if (player.isPotionActive(Potion.moveSpeed)) {
            speedBoost = 4.0
        }

        var groundSpeed = 0.2975 +
            speedBoost * 0.07500000298023224 +
            (player.getEntityAttribute(SharedMonsterAttributes.movementSpeed).attributeValue - 0.20000000298023224) * 3.5
        if (groundSpeed < 0.2975) {
            groundSpeed = 0.2975 + speedBoost * 0.07500000298023224
        }

        val scale = if (player.ticksExisted % 2 == 0) groundSpeed + 0.323 else groundSpeed
        val yaw = MovementUtils.getMovementDirection(forward, strafe, player.rotationYaw)
        val radians = Math.toRadians(yaw.toDouble())
        var motionX = -kotlin.math.sin(radians) * scale
        var motionZ = kotlin.math.cos(radians) * scale
        val length = sqrt(motionX * motionX + motionZ * motionZ)
        if (length > 0.0) {
            motionX = motionX / length * scale
            motionZ = motionZ / length * scale
            event.x = motionX
            event.z = motionZ
        }
    }

    override fun onPacket(event: PacketEvent) {
        val player = mc.thePlayer ?: return
        val packet = event.packet
        if (packet !is C03PacketPlayer || !player.onGround) {
            return
        }
        if (player.hurtTime > 0 || player.movementInput.jump) {
            return
        }
        if (player.movementInput.moveStrafe == 0f && player.movementInput.moveForward == 0f) {
            return
        }

        val slipperiness = mc.theWorld.getBlockState(
            player.position.add(0, -1, 0)
        ).block.slipperiness
        if (packet.y % 0.015625 == 0.0 && slipperiness <= 0.601f) {
            packet.y += 1.0E-4
            if (player.ticksExisted % 2 == 0) {
                packet.onGround = false
                spoofingAirGround = true
            } else {
                spoofingAirGround = false
            }
        }
    }

    override fun onJump(event: JumpEvent) {
        if (spoofingAirGround) {
            event.cancelEvent()
        }
    }
}