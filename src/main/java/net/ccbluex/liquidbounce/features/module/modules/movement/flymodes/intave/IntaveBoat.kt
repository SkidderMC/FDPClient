/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
// Ported for FDPClient (community port)
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.intave

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight.flyHelpMessage
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.client.PacketUtils
import net.ccbluex.liquidbounce.utils.client.chat
import net.minecraft.network.Packet
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S1BPacketEntityAttach
import org.lwjgl.input.Mouse

object IntaveBoat : FlyMode("IntaveBoat") {

    private var blinkActive = false
    private var attachedToBoat = false
    private var justAttached = false
    private var verticalSetbackCount = 0
    private var blinkTicks = 0
    private var lastSetbackX = 0.0
    private var lastSetbackY = 0.0
    private var lastSetbackZ = 0.0

    private val delayedPackets = mutableListOf<Packet<*>>()

    override fun onEnable() {
        blinkActive = false
        attachedToBoat = false
        justAttached = false
        lastSetbackX = 0.0
        lastSetbackY = 0.0
        lastSetbackZ = 0.0
        verticalSetbackCount = 0
        blinkTicks = 0

        if (flyHelpMessage) {
            chat("§71. Toggle Fly")
            chat("§72. Right click boat")
            chat("§73. Enjoy flying (if you fail, press Sneak to tp back)")
        }
    }

    override fun onDisable() {
        flushDelayedPackets()
    }

    override fun onMotion(event: MotionEvent) {
        val player = mc.thePlayer ?: return

        if (attachedToBoat && !blinkActive) {
            player.motionY = if (justAttached) 0.2 else 0.0
            player.motionX = 0.0
            player.motionZ = 0.0
            blinkTicks = 0
        }

        justAttached = false

        if (Mouse.isButtonDown(0)) {
            blinkActive = true
        }

        if (blinkActive) {
            blinkTicks++
        }
    }

    override fun onMovementInput(event: MovementInputEvent) {
        if (blinkActive && blinkTicks > 20) {
            Flight.state = false
        }
    }

    override fun onPacket(event: PacketEvent) {
        if (event.eventType != EventState.RECEIVE) {
            return
        }

        val player = mc.thePlayer ?: return
        val packet = event.packet

        when (packet) {
            is S1BPacketEntityAttach -> {
                if (packet.entityId == player.entityId) {
                    event.cancelEvent()
                    attachedToBoat = true
                    justAttached = true
                }
                return
            }

            is S08PacketPlayerPosLook -> {
                if (verticalSetbackCount > 3) {
                    blinkActive = true
                }

                if (lastSetbackX != packet.x || lastSetbackZ != packet.z) {
                    verticalSetbackCount = 0
                } else if (lastSetbackY == packet.y) {
                    verticalSetbackCount = 0
                } else if (!attachedToBoat) {
                    verticalSetbackCount = 0
                } else {
                    verticalSetbackCount++
                }

                lastSetbackX = packet.x
                lastSetbackY = packet.y
                lastSetbackZ = packet.z
                return
            }
        }

        if (blinkActive) {
            event.cancelEvent()
            delayedPackets += packet
        }
    }

    private fun flushDelayedPackets() {
        if (delayedPackets.isEmpty()) {
            return
        }
        PacketUtils.schedulePacketProcess(delayedPackets.toList())
        delayedPackets.clear()
    }
}