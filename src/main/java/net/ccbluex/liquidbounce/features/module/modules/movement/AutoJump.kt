/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.minecraft.block.BlockSlab
import net.minecraft.block.BlockSlime
import net.minecraft.block.BlockStairs
import net.minecraft.block.BlockSlab.EnumBlockHalf
import net.minecraft.util.BlockPos

object AutoJump : Module("AutoJump", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val inInventory by boolean("InInventory", false)
        .describe("Also jump while an inventory screen is open.")
    private val slimeBlocks by boolean("SlimeBlocks", false)
        .describe("Jump automatically while standing on slime blocks.")
    private val stairs by boolean("Stairs", true)
        .describe("Jump automatically while standing on stairs.")
    private val halfSlabs by boolean("HalfSlabs", false)
        .describe("Jump automatically while standing on bottom half-slabs.")
    private val onlyWhileMoving by boolean("OnlyWhileMoving", true)
        .describe("Require horizontal movement before auto-jumping.")
    private val onlyWhileSprinting by boolean("OnlyWhileSprinting", false)
        .describe("Require sprinting before auto-jumping.")

    val onMovementInput = handler<MovementInputEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null && !inInventory) return@handler
        if (!player.onGround) return@handler
        if (onlyWhileMoving && !player.isMoving) return@handler
        if (onlyWhileSprinting && !player.isSprinting) return@handler

        val below = BlockPos(player.posX, player.posY - 0.5, player.posZ)
        val state = mc.theWorld?.getBlockState(below) ?: return@handler
        val block = state.block

        val shouldJump = when {
            slimeBlocks && block is BlockSlime -> true
            stairs && block is BlockStairs &&
                (player.posY % 1.0 != 0.0 || player.isCollidedHorizontally) -> true
            halfSlabs && block is BlockSlab &&
                block.blockBoundsMaxY == 0.5 &&
                state.getValue(BlockSlab.HALF) == EnumBlockHalf.BOTTOM -> true
            else -> false
        }

        if (shouldJump) {
            event.originalInput.jump = true
        }
    }
}
