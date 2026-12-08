/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement

/**
 * Speeds movement by replaying living updates after dummy interact/position packets.
 */
object Interact : SpeedMode("Interact") {
    override fun onTick() {
        val player = mc.thePlayer ?: return
        if (!player.isMoving) return

        val repeats = Speed.interactRepeats.coerceAtLeast(1)
        repeat(repeats) {
            val stack = player.inventory.getCurrentItem()
            sendPacket(C08PacketPlayerBlockPlacement(stack), false)
            sendPacket(
                C04PacketPlayerPosition(player.posX, player.posY, player.posZ, player.onGround),
                false
            )

            val x = player.posX
            val y = player.posY
            val z = player.posZ
            player.onLivingUpdate()
            player.setPosition(x, y, z)
        }
    }
}
