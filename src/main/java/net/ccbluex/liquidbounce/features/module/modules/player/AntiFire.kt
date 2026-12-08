/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.minecraft.network.play.client.C03PacketPlayer

object AntiFire : Module("AntiFire", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val onlyOnGround by boolean("OnlyOnGround", false)
        .describe("Only send extinguish packets while standing on the ground.")
    private val maxPacketsPerTick by int("MaxPacketsPerTick", 20, 0..100)
        .describe("How many ground packets to send each tick while on fire.")

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (!player.isBurning) return@handler
        if (onlyOnGround && !player.onGround) return@handler
        if (maxPacketsPerTick <= 0) return@handler

        repeat(maxPacketsPerTick) {
            sendPacket(C03PacketPlayer(player.onGround))
        }
    }
}
