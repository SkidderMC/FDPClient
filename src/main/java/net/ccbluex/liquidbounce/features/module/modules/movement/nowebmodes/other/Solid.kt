/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.other

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.minecraft.block.BlockWeb
import net.minecraft.util.AxisAlignedBB

/**
 * Treats cobwebs as solid full cubes so the player can walk on top of them.
 */
object Solid : NoWebMode("Solid") {
    fun onBB(event: BlockBBEvent) {
        if (event.block !is BlockWeb) return

        event.boundingBox = AxisAlignedBB(
            event.x.toDouble(),
            event.y.toDouble(),
            event.z.toDouble(),
            event.x + 1.0,
            event.y + 1.0,
            event.z + 1.0
        )
    }
}
