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
import net.minecraft.block.BlockSlime
import net.minecraft.util.BlockPos

object JumpOnSlime : Module("JumpOnSlime", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val inInventory by boolean("InInventory", false)
        .describe("Also jump while an inventory screen is open.")

    val onMovementInput = handler<MovementInputEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null && !inInventory) return@handler
        if (!player.onGround) return@handler

        val below = BlockPos(player.posX, player.posY - 0.5, player.posZ)
        if (mc.theWorld?.getBlockState(below)?.block is BlockSlime) {
            event.originalInput.jump = true
        }
    }
}