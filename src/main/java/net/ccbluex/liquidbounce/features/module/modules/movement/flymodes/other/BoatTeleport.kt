/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
// Ported for FDPClient (community port)
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight.flyHelpMessage
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPackets
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.minecraft.entity.item.EntityBoat
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S1BPacketEntityAttach
import kotlin.math.cos
import kotlin.math.sin

object BoatTeleport : FlyMode("BoatTeleport") {

    private var attachedToBoat = false
    private var teleportTicks = 0

    override fun onEnable() {
        attachedToBoat = false
        teleportTicks = 0

        if (flyHelpMessage) {
            chat("§71. Toggle Fly")
            chat("§72. Look at boat (in hit reach)")
            chat("§73. Enjoy flying")
        }
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        val radians = MovementUtils.direction
        val offsetX = -(sin(radians) * 4.0)
        val offsetZ = cos(radians) * 4.0
        player.setPosition(player.posX + offsetX, player.posY, player.posZ + offsetZ)

        teleportTicks++

        val mouseOver = mc.objectMouseOver ?: return
        val entity = mouseOver.entityHit
        if (entity is EntityBoat && teleportTicks > 2) {
            sendPackets(
                C02PacketUseEntity(entity, C02PacketUseEntity.Action.INTERACT),
                C02PacketUseEntity(entity, C02PacketUseEntity.Action.ATTACK),
                C02PacketUseEntity(entity, C02PacketUseEntity.Action.ATTACK),
            )
            mc.playerController?.attackEntity(player, entity)
            player.swingItem()
        }
    }

    override fun onPacket(event: PacketEvent) {
        if (event.eventType != EventState.RECEIVE) {
            return
        }

        val player = mc.thePlayer ?: return

        when (val packet = event.packet) {
            is S1BPacketEntityAttach -> {
                if (packet.entityId == player.entityId) {
                    event.cancelEvent()
                    attachedToBoat = true
                }
            }

            is S08PacketPlayerPosLook -> {
                if (attachedToBoat && teleportTicks < 1) {
                    teleportTicks = 2
                }
            }
        }
    }
}