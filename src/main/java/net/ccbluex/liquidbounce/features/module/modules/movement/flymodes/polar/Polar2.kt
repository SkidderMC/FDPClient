/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
// Ported for FDPClient (community port)
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.polar

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.client.PacketUtils
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.extensions.groundTicks
import net.ccbluex.liquidbounce.utils.extensions.sendUseItem
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.inventory.hotBarSlot
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.block.BlockAir
import net.minecraft.block.BlockDynamicLiquid
import net.minecraft.block.BlockLiquid
import net.minecraft.block.BlockWeb
import net.minecraft.block.state.IBlockState
import net.minecraft.init.Items
import net.minecraft.network.Packet
import net.minecraft.network.play.server.S22PacketMultiBlockChange
import net.minecraft.network.play.server.S23PacketBlockChange
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos

object Polar2 : FlyMode("Polar2") {

    private var waterBucketSlot = -1
    @Volatile private var waitingWaterPickup = false
    @Volatile private var shouldJumpAfterPickup = false
    private var initializedOnGround = false
    private var pendingFirstClick = false
    private var pendingSecondClick = false
    private var jumpedAfterPickup = false
    private var delayIncomingPackets = false
    private var landedWaitingGlide = false
    private var flyingActive = false
    private var startY = 0.0
    @Volatile private var waterPlacedDetected = false
    private val initDelayTimer = MSTimer()
    private val secondClickTimer = MSTimer()
    private val postLandTimer = MSTimer()
    private var waterPlacePos = BlockPos.ORIGIN

    private val delayedPackets = mutableListOf<Packet<*>>()

    override fun onEnable() {
        pendingSecondClick = false
        shouldJumpAfterPickup = false
        pendingFirstClick = true
        jumpedAfterPickup = false
        initializedOnGround = false
        flyingActive = false
        waterBucketSlot = -1
        delayIncomingPackets = false
        landedWaitingGlide = false
        waterPlacedDetected = true
        waitingWaterPickup = false
        delayedPackets.clear()
    }

    override fun onDisable() {
        flushDelayedPackets()
        SilentHotbar.resetSlot(this)
    }

    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "NestedBlockDepth") // Water pickup, blink, and glide activation timeline.
    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (!initializedOnGround && player.onGround) {
            startY = player.posY
            initializedOnGround = true
            initDelayTimer.reset()
            waterPlacePos = BlockPos(player.posX, player.posY, player.posZ)
        }

        resolveWaterBucketSlot()

        if (waterBucketSlot >= 0) {
            player.rotationPitch = 90f
            SilentHotbar.selectSlotSilently(this, waterBucketSlot, immediate = true, render = false, resetManually = true)
        }

        if (initDelayTimer.hasTimePassed(525) && initializedOnGround && waterBucketSlot >= 0) {
            if (pendingFirstClick) {
                pendingFirstClick = false
                useWaterBucket()
                secondClickTimer.reset()
                pendingSecondClick = true
            } else if (pendingSecondClick && secondClickTimer.hasTimePassed(575)) {
                pendingSecondClick = false
                useWaterBucket()
                waitingWaterPickup = true
            }
        }

        if (pendingSecondClick && waterPlacedDetected && !delayIncomingPackets) {
            delayIncomingPackets = true
        }

        if (jumpedAfterPickup && player.onGround && player.groundTicks > 5) {
            jumpedAfterPickup = false
            delayIncomingPackets = false
            flushDelayedPackets()
            landedWaitingGlide = true
            postLandTimer.reset()
        }

        if (landedWaitingGlide) {
            if (postLandTimer.hasTimePassed(325)) {
                delayIncomingPackets = true
            }
            if (postLandTimer.hasTimePassed(375)) {
                flyingActive = true
            }
        }
    }

    override fun onMovementInput(event: MovementInputEvent) {
        val input = event.originalInput

        if (flyingActive) {
            if (postLandTimer.hasTimePassed(325)) {
                input.moveForward = 1f
                input.jump = postLandTimer.hasTimePassed(425)
                return
            }
        }

        input.moveForward = 0f
        input.jump = false

        if (shouldJumpAfterPickup) {
            shouldJumpAfterPickup = false
            input.jump = true
            jumpedAfterPickup = true
        }
    }

    override fun onPacket(event: PacketEvent) {
        if (event.eventType != EventState.RECEIVE) {
            return
        }

        val packet = event.packet

        if (delayIncomingPackets) {
            event.cancelEvent()
            delayedPackets += packet
            return
        }

        when (packet) {
            is S23PacketBlockChange -> onBlockStateChange(packet.blockPosition, packet.blockState)
            is S22PacketMultiBlockChange -> {
                for (update in packet.changedBlocks) {
                    onBlockStateChange(update.pos, update.blockState)
                }
            }
        }
    }

    override fun onBB(event: BlockBBEvent) {
        if (!flyingActive) {
            return
        }

        val block = event.block
        if (block !is BlockAir && block !is BlockLiquid && block !is BlockWeb) {
            return
        }
        if (event.y >= startY) {
            return
        }
        event.boundingBox = AxisAlignedBB.fromBounds(
                event.x.toDouble(),
                event.y.toDouble(),
                event.z.toDouble(),
                event.x + 1.0,
                event.y + 1.0,
                event.z + 1.0
            )
    }

    private fun resolveWaterBucketSlot() {
        if (waterBucketSlot != -1 || !initializedOnGround) {
            return
        }

        val slot = InventoryUtils.findItem(36, 44, Items.water_bucket)
        if (slot != null) {
            waterBucketSlot = slot - 36
            initDelayTimer.reset()
        } else {
            chat("§cYou need a water bucket in your hotbar. Fly disabled.")
            waterBucketSlot = -2
            Flight.state = false
        }
    }

    private fun useWaterBucket() {
        val player = mc.thePlayer ?: return
        if (waterBucketSlot < 0) {
            return
        }
        mc.rightClickDelayTimer = 0
        val stack = player.hotBarSlot(waterBucketSlot).stack ?: return
        player.sendUseItem(stack)
    }

    private fun onBlockStateChange(pos: BlockPos, state: IBlockState) {
        val block = state.block
        if (pos == waterPlacePos && block is BlockDynamicLiquid) {
            waterPlacedDetected = true
        }
        if (waitingWaterPickup && pos == waterPlacePos && block is BlockAir) {
            shouldJumpAfterPickup = true
            waitingWaterPickup = false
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