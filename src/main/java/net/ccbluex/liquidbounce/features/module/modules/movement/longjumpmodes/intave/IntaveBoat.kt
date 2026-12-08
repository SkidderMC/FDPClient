/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.intave

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.LongJump
import net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.LongJumpMode
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPackets
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.minecraft.entity.Entity
import net.minecraft.entity.item.EntityBoat
import net.minecraft.entity.item.EntityMinecart
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.server.S1BPacketEntityAttach
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.Vec3
import kotlin.math.min

// Ported for FDPClient (community port)
object IntaveBoat : LongJumpMode("IntaveBoat") {
    private var attachedToBoat = false
    private var boostTicks = 0
    private var glideFloorY = -1337.0
    private var attachedTicks = 0
    private var targetVehicle: Entity? = null
    private var hasInteracted = false

    override fun onEnable() {
        glideFloorY = -1337.0
        attachedTicks = 0
        targetVehicle = null
        hasInteracted = false
        attachedToBoat = false
        boostTicks = 0
    }

    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "NestedBlockDepth") // Vehicle attach, boost windows, and glide floor.
    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (targetVehicle == null) {
            targetVehicle = mc.theWorld.loadedEntityList
                .filter { it is EntityBoat || it is EntityMinecart }
                .filter { player.getDistanceToEntity(it) < 8f }
                .minByOrNull { player.getDistanceToEntity(it) }
        } else if (LongJump.intaveBoatClick && !hasInteracted) {
            val vehicle = targetVehicle ?: return
            if (player.getDistanceToEntity(vehicle) < LongJump.intaveBoatClickRange) {
                val hit = Vec3(0.0, vehicle.height / 2.0, 0.0)
                sendPackets(
                    C02PacketUseEntity(vehicle, hit),
                    C02PacketUseEntity(vehicle, C02PacketUseEntity.Action.INTERACT)
                )
                hasInteracted = true
            }
        }

        if (!player.onGround && attachedTicks > 0) {
            glideFloorY = -1337.0
        }

        if (attachedToBoat) {
            attachedTicks++
            if (player.hurtTime > 0 && boostTicks > 3) {
                boostTicks = 1000
            }

            val strength = min(LongJump.intaveBoatStrength.toInt(), 3).coerceAtLeast(1)
            if (boostTicks in (2 + strength) until 9) {
                player.tryJump()
            }

            if (boostTicks > 1010 && player.onGround) {
                attachedToBoat = false
                boostTicks = 0
                onAttemptDisable()
                return
            }
            boostTicks++
        }
    }

    override fun onPacket(event: PacketEvent) {
        val packet = event.packet
        if (packet is S1BPacketEntityAttach && packet.entityId == mc.thePlayer?.entityId) {
            event.cancelEvent()
            attachedToBoat = true
        }
    }

    override fun onBlockBB(event: BlockBBEvent) {
        if (!LongJump.intaveBoatLonger) {
            return
        }

        val player = mc.thePlayer ?: return
        if (player.motionY < -0.15 && glideFloorY < -1000.0 && attachedTicks > 0) {
            glideFloorY = player.posY - 0.5
        }

        if (event.y < glideFloorY.toInt()) {
            val pos = BlockPos(event.x, event.y, event.z)
            event.boundingBox = AxisAlignedBB(
                pos.x.toDouble(), pos.y.toDouble(), pos.z.toDouble(),
                pos.x + 1.0, pos.y + 1.0, pos.z + 1.0
            )
        }
    }
}