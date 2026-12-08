/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.minecraft.block.BlockLiquid
import net.minecraft.init.Items
import net.minecraft.item.ItemStack
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.MovingObjectPosition

object AutoWater : Module("AutoWater", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val autoSlot by boolean("AutoSlot", true)
        .describe("Pick the correct bucket slot automatically.")
    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)
        .describe("Switch buckets silently on the server.")

    private var bucketHotbarSlot = -1
    private var ticksSinceUse = 0
    private var lastAimedBlock: BlockPos? = null

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null) return@handler
        ticksSinceUse++

        val mouseOver = mc.objectMouseOver
        if (mouseOver?.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            val aimed = mouseOver.blockPos
            if (lastAimedBlock != null && lastAimedBlock == aimed) {
                resolveBucketSlot(mouseOver)
            }
            lastAimedBlock = aimed
        } else {
            lastAimedBlock = null
            bucketHotbarSlot = -1
        }

        if (autoSlot && bucketHotbarSlot in 0..8) {
            SilentHotbar.selectSlotSilently(this, bucketHotbarSlot, render = !silentSlotSwitching)
        }

        if (bucketHotbarSlot in 0..8 && ticksSinceUse > 2 && player.inventory.currentItem == bucketHotbarSlot) {
            mc.rightClickMouse()
            ticksSinceUse = 0
        }
    }

    override fun onDisable() {
        bucketHotbarSlot = -1
        lastAimedBlock = null
        SilentHotbar.resetSlot(this)
    }

    private fun resolveBucketSlot(mouseOver: MovingObjectPosition) {
        val player = mc.thePlayer ?: return
        val placePos = mouseOver.blockPos.offset(mouseOver.sideHit)

        val selfBox = player.entityBoundingBox.expand(-0.1, 0.0, -0.1)
        val lowLiquidBox = AxisAlignedBB(
            placePos.x.toDouble(), placePos.y.toDouble(), placePos.z.toDouble(),
            placePos.x + 1.0, placePos.y + 0.9, placePos.z + 1.0,
        )
        if (lowLiquidBox.intersectsWith(selfBox) && player.isBurning) {
            bucketHotbarSlot = findBucketSlot()
            return
        }

        val state = mc.theWorld?.getBlockState(placePos) ?: return
        val sourceLiquid = state.block is BlockLiquid &&
            (state.getValue(BlockLiquid.LEVEL) as Int) == 0

        val tallLiquidBox = AxisAlignedBB(
            placePos.x.toDouble(), placePos.y.toDouble(), placePos.z.toDouble(),
            placePos.x + 1.0, placePos.y + 4.5, placePos.z + 1.0,
        )
        val headSubmerged = tallLiquidBox.intersectsWith(player.entityBoundingBox)

        val pickupWhileSwimming = player.fallDistance == 0f && player.isInWater && sourceLiquid
        val mlgPickup = player.fallDistance > 3f && mouseOver.sideHit == EnumFacing.UP && headSubmerged
        if (pickupWhileSwimming || mlgPickup) {
            bucketHotbarSlot = findBucketSlot()
        }
    }

    private fun findBucketSlot(): Int {
        val player = mc.thePlayer ?: return -1
        val slots = if (autoSlot) 0..8 else listOf(player.inventory.currentItem)

        for (slot in slots) {
            val stack = player.inventory.getStackInSlot(slot) ?: continue
            if (matchesBucketNeed(stack)) {
                return slot
            }
        }
        return -1
    }

    private fun matchesBucketNeed(stack: ItemStack): Boolean {
        val player = mc.thePlayer ?: return false
        return when (stack.item) {
            Items.water_bucket -> !player.isInWater
            Items.bucket -> player.fallDistance < 1f && player.isInWater
            else -> false
        }
    }
}