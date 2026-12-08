/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player.autoeagle

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils
import net.minecraft.util.BlockPos
import kotlin.math.abs
import kotlin.math.sqrt

internal class BridgeEdgeTracker : MinecraftInstance {

    private var wasBlockBelow = false
    private var postEdgeClickTicks = 0
    private var preEdgeLookahead = 0
    private var postEdgeDelay = 0

    fun shouldBridgePlace(): Boolean {
        val player = mc.thePlayer ?: return false
        val world = mc.theWorld ?: return false

        val below = BlockPos(player.posX, player.posY - 0.5, player.posZ)
        val isFullBlock = world.getBlockState(below).block.isFullBlock

        if (isFullBlock && !wasBlockBelow) {
            preEdgeLookahead = RandomUtils.nextInt(0, 1)
            postEdgeDelay = RandomUtils.nextInt(0, 1)
        }

        if (!isFullBlock && wasBlockBelow) {
            postEdgeClickTicks = postEdgeDelay
        }

        var place = (preEdgeLookahead >= 0 || !wasBlockBelow) && !isFullBlock
        wasBlockBelow = isFullBlock

        val predict = predictPosition(preEdgeLookahead - 1)
        if (isFullBlock && !world.getBlockState(predict).block.isFullBlock) {
            place = true
        }

        if (isFullBlock && postEdgeClickTicks > 0) {
            place = true
            postEdgeClickTicks--
        }

        return place
    }

    fun reset() {
        wasBlockBelow = false
        postEdgeClickTicks = 0
        preEdgeLookahead = 0
        postEdgeDelay = 0
    }

    private fun predictPosition(ticksAhead: Int): BlockPos {
        val player = mc.thePlayer ?: return BlockPos(0, 0, 0)
        var x = player.posX
        var z = player.posZ
        if (ticksAhead <= 0) {
            return BlockPos(x, player.posY - 1.0, z)
        }

        val speed = sqrt(player.motionX * player.motionX + player.motionZ * player.motionZ)
        if (speed > 0.02) {
            x += player.motionX * ticksAhead
            z += player.motionZ * ticksAhead
        }

        return BlockPos(x, player.posY - 1.0, z)
    }

    fun hasSupportAhead(startDist: Double): Boolean {
        val player = mc.thePlayer ?: return false
        val world = mc.theWorld ?: return false
        val query = player.entityBoundingBox.offset(0.0, -1.0, 0.0)
        val expandX = if (abs(player.motionX) > 0.02) -startDist else 0.0
        val expandZ = if (abs(player.motionZ) > 0.02) -startDist else 0.0

        for (box in world.getCollidingBoundingBoxes(player, query)) {
            val shrunk = player.entityBoundingBox
                .expand(-0.3, 0.0, -0.3)
                .offset(0.0, -1.0, 0.0)
            if (shrunk.intersectsWith(box.expand(expandX, 0.0, expandZ))) {
                return true
            }
        }
        return false
    }
}