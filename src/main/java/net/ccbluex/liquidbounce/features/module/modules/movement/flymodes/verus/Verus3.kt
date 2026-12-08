/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.verus

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe
import net.minecraft.block.BlockAir
import net.minecraft.util.AxisAlignedBB

/**
 * Verus floor-fly: spoofs a collision floor under the player and micro-strafes while airborne.
 */
object Verus3 : FlyMode("Verus3") {
    private var collisionFloorY = 0.0

    override fun onEnable() {
        collisionFloorY = (mc.thePlayer?.posY ?: 0.0) - 0.5
    }

    override fun onMotion(event: MotionEvent) {
        val player = mc.thePlayer ?: return
        if (player.isMoving && !player.onGround) {
            val yaw = Math.toRadians(player.rotationYaw.toDouble())
            player.motionX += -kotlin.math.sin(yaw) * 0.0083
            player.motionZ += kotlin.math.cos(yaw) * 0.0083
        }
        strafe()
    }

    override fun onBB(event: BlockBBEvent) {
        if (event.block !is BlockAir) return
        if (event.y.toDouble() >= collisionFloorY) return

        val height = Flight.verus3CollisionHeight.toDouble()
        event.boundingBox = AxisAlignedBB(
            event.x.toDouble(),
            event.y.toDouble(),
            event.z.toDouble(),
            event.x + 1.0,
            event.y + height,
            event.z + 1.0,
        )
    }
}
