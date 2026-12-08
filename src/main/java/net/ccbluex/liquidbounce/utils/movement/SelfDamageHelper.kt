/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.movement

import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPackets
import net.ccbluex.liquidbounce.utils.extensions.component1
import net.ccbluex.liquidbounce.utils.extensions.component2
import net.ccbluex.liquidbounce.utils.extensions.component3
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition

object SelfDamageHelper {

    val selfDamageModes = arrayOf(
        "None", "Motion", "Packet1", "Packet2", "Custom", "Fake", "SetPosition", "3Jump"
    )

    data class Options(
        val mode: String,
        val motion: Double = 0.0,
        val loops: Int = 0,
        val yAddInLoopFirst: Double = 0.0,
        val secondPacket: Boolean = false,
        val yAddInLoopSecond: Double = 0.0,
        val finishPacket: Boolean = false,
        val yAddFinish: Double = 0.0,
        val setPositionYAdd: Double = 0.0,
    )

    fun apply(player: EntityPlayerSP, options: Options) {
        when (options.mode) {
            "None", "3Jump" -> return
            "Motion" -> player.motionY = options.motion
            "Packet1" -> damageShort(player)
            "Packet2" -> damagePacket(player)
            "Fake" -> player.handleStatusUpdate(2.toByte())
            "Custom" -> {
                val (x, y, z) = player
                repeat(options.loops) {
                    sendPacket(C04PacketPlayerPosition(x, y + options.yAddInLoopFirst, z, false), false)
                    if (options.secondPacket) {
                        sendPacket(C04PacketPlayerPosition(x, y + options.yAddInLoopSecond, z, false), false)
                    }
                }
                if (options.finishPacket) {
                    sendPacket(C04PacketPlayerPosition(x, y + options.yAddFinish, z, true), false)
                }
            }
            "SetPosition" -> player.setPosition(player.posX, player.posY + options.setPositionYAdd, player.posZ)
        }
    }

    fun damageShort(player: EntityPlayerSP) {
        val (x, y, z) = player
        repeat(51) {
            sendPackets(
                C04PacketPlayerPosition(x, y + 0.0625, z, false),
                C04PacketPlayerPosition(x, y, z, false),
                triggerEvents = false,
            )
        }
        sendPacket(C04PacketPlayerPosition(x, y, z, true), false)
    }

    fun damagePacket(player: EntityPlayerSP) {
        val (x, y, z) = player
        sendPackets(
            C04PacketPlayerPosition(x, y + 3.0001, z, false),
            C04PacketPlayerPosition(x, y, z, false),
            C04PacketPlayerPosition(x, y + 0.41999998688697815, z, true),
            triggerEvents = false,
        )
    }

    /** Compact 3-packet fall damage used by Verus damage-fly variants. */
    fun damageVerusShort(player: EntityPlayerSP) {
        val (x, y, z) = player
        sendPackets(
            C04PacketPlayerPosition(x, y + 3.001, z, false),
            C04PacketPlayerPosition(x, y, z, false),
            C04PacketPlayerPosition(x, y, z, true),
            triggerEvents = false,
        )
    }

    fun handleThreeJump(player: EntityPlayerSP, jumpCount: Int): Int {
        var jumps = jumpCount
        if (player.onGround) {
            if (jumps < 3) {
                player.tryJump()
            }
            jumps++
        }
        return jumps
    }

    fun spoofThreeJumpOutgoing(packet: C03PacketPlayer, jumpCount: Int) {
        if (jumpCount < 4) {
            packet.onGround = false
        }
    }
}
