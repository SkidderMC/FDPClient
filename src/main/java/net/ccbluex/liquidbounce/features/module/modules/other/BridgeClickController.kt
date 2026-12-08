/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.minecraft.util.MovingObjectPosition

object BridgeClickController : Module("BridgeClickController", Category.OTHER, Category.SubCategory.MISCELLANEOUS) {

    private val delayClick by boolean("DelayClick", true)
    private val targetCps by intRange("TargetCPS", 8..12, 0..25)
    private var wasOnFullBlock = false
    private var postEdgePauseTicks = 0
    private var pendingClicks = 0

    fun shouldClickAtEdge(): Boolean {
        if (!handleEvents()) return false
        val player = mc.thePlayer ?: return false
        val onFullBlock = mc.theWorld?.getBlockState(
            net.minecraft.util.BlockPos(player.posX, player.posY - 0.5, player.posZ),
        )?.block?.isFullBlock == true

        if (!onFullBlock && wasOnFullBlock) {
            postEdgePauseTicks = nextInt(0, 2)
        }

        var click = (!onFullBlock && wasOnFullBlock) || postEdgePauseTicks > 0
        if (postEdgePauseTicks > 0) {
            postEdgePauseTicks--
            click = true
        }
        wasOnFullBlock = onFullBlock
        return click
    }

    fun consumePlaceClicks(hit: MovingObjectPosition?): Int {
        if (!handleEvents() || hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return 0
        if (!shouldClickAtEdge()) return 0
        pendingClicks += nextInt(targetCps.first, targetCps.last + 1)
        val clicks = pendingClicks.coerceAtMost(if (delayClick) 1 else 3)
        pendingClicks -= clicks
        return clicks
    }
}