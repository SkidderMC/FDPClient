/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.init.Blocks
import net.minecraft.util.AxisAlignedBB

object AntiCactus : Module("AntiCactus", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val onlySide by boolean("OnlySide", true)
        .describe("Keep a small gap on top so you can stand on cactus from above.")

    private const val CACTUS_INSET = 0.0625

    val onBlockBB = handler<BlockBBEvent> { event ->
        if (event.block != Blocks.cactus) return@handler

        val x = event.x.toDouble()
        val y = event.y.toDouble()
        val z = event.z.toDouble()
        val topInset = if (onlySide) CACTUS_INSET else 0.0

        event.boundingBox = AxisAlignedBB(x, y, z, x + 1.0, y + 1.0 - topInset, z + 1.0)
    }
}
