/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
// Ported for FDPClient (community port)
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.block.BlockUtils.isFullBlock
import net.minecraft.block.BlockAir
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos

object UniversoCraft : FlyMode("UniversoCraft") {

    private var collisionFloorY = 0.0

    override fun onEnable() {
        collisionFloorY = mc.thePlayer.posY - 0.9
    }

    override fun onMotion(event: MotionEvent) {
        val player = mc.thePlayer ?: return
        val pos = BlockPos(player.posX, player.posY - 0.9, player.posZ)
        if (!isFullBlock(mc.theWorld.getBlockState(pos).block)) {
            event.onGround = false
        }
    }

    override fun onBB(event: BlockBBEvent) {
        if (event.block is BlockAir && event.y.toDouble() < collisionFloorY) {
            event.boundingBox = AxisAlignedBB.fromBounds(
                event.x.toDouble(),
                event.y.toDouble(),
                event.z.toDouble(),
                event.x + 1.0,
                collisionFloorY,
                event.z + 1.0
            )
        }
    }
}