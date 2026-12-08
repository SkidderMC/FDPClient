/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.item.ItemBlock
import net.minecraft.util.EnumFacing
import net.minecraft.util.MovingObjectPosition

object SmartRaytrace : Module("SmartRaytrace", Category.OTHER, Category.SubCategory.MISCELLANEOUS) {

    private val step by float("Step", 0.05f, 0.01f..0.25f)

    @Suppress("UnusedParameter")
    fun refreshMouseOver(partialTicks: Float) {
        if (!handleEvents()) return
        val player = mc.thePlayer ?: return
        val held = player.heldItem ?: return
        if (held.item !is ItemBlock) return
        if (canPlaceAtCurrentMouseOver()) return

        val scan = scanBlockHits()
        mc.objectMouseOver = pickMouseOver(scan)
    }

    private data class ScanResult(
        val firstHit: MovingObjectPosition?,
        val sideHits: List<MovingObjectPosition>,
    )

    private fun scanBlockHits(): ScanResult {
        var firstHit: MovingObjectPosition? = null
        val sideHits = ArrayList<MovingObjectPosition>()

        var fraction = step
        while (fraction < 1f) {
            mc.entityRenderer.getMouseOver(fraction)
            val hit = mc.objectMouseOver
            if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                if (firstHit == null) firstHit = hit
                if (hit.sideHit != EnumFacing.UP && canPlaceAt(hit)) {
                    sideHits += hit
                }
            }
            fraction += step
        }

        return ScanResult(firstHit, sideHits)
    }

    private fun pickMouseOver(scan: ScanResult): MovingObjectPosition? = when {
        scan.sideHits.isNotEmpty() -> scan.sideHits.random()
        scan.firstHit != null -> scan.firstHit
        else -> {
            mc.entityRenderer.getMouseOver(1.0f)
            mc.objectMouseOver
        }
    }

    private fun canPlaceAtCurrentMouseOver(): Boolean {
        val hit = mc.objectMouseOver ?: return false
        return hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK && canPlaceAt(hit)
    }

    private fun canPlaceAt(hit: MovingObjectPosition): Boolean {
        val player = mc.thePlayer ?: return false
        val stack = player.heldItem ?: return false
        val item = stack.item as? ItemBlock ?: return false
        return item.canPlaceBlockOnSide(mc.theWorld, hit.blockPos, hit.sideHit, player, stack)
    }
}