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
import net.ccbluex.liquidbounce.utils.extensions.sendUseItem
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.inventory.hotBarSlot
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.block.Block
import net.minecraft.block.BlockAir
import net.minecraft.block.BlockLiquid
import net.minecraft.block.BlockStaticLiquid
import net.minecraft.block.material.Material
import net.minecraft.init.Items
import net.minecraft.network.Packet
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S22PacketMultiBlockChange
import net.minecraft.network.play.server.S23PacketBlockChange
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing

@Suppress("TooManyFunctions") // Polar1 fly chains blink, bucket clicks, and per-side water tracking.
object Polar1 : FlyMode("Polar1") {

    private var waterBucketSlot = -1
    private var blinkRequested = false
    private var flyingActive = false
    private var initializedOnGround = false
    private var pendingFirstClick = true
    private var pendingSecondClick = true
    private var waitingStopBlink = false
    private var waitingStartFly = false
    private var waitingStartBlink = false
    private var startY = 0.0
    private var originBlockPos = BlockPos.ORIGIN

    private var northWaterFlowed = false
    private var northWaterCleared = false
    private var southWaterFlowed = false
    private var southWaterCleared = false
    private var eastWaterFlowed = false
    private var eastWaterCleared = false
    private var westWaterFlowed = false
    private var westWaterCleared = false

    private val initDelayTimer = MSTimer()
    private val firstClickTimer = MSTimer()
    private val secondClickTimer = MSTimer()
    private val flyStartTimer = MSTimer()

    private val delayedPackets = mutableListOf<Packet<*>>()

    override fun onEnable() {
        initializedOnGround = false
        waterBucketSlot = -1
        blinkRequested = false
        flyingActive = false
        pendingFirstClick = true
        pendingSecondClick = true
        waitingStopBlink = false
        waitingStartFly = false
        waitingStartBlink = false
        originBlockPos = BlockPos.ORIGIN
        delayedPackets.clear()

        northWaterFlowed = isAdjacentBlockSolid(originBlockPos, EnumFacing.NORTH)
        northWaterCleared = northWaterFlowed
        southWaterFlowed = isAdjacentBlockSolid(originBlockPos, EnumFacing.SOUTH)
        southWaterCleared = southWaterFlowed
        eastWaterFlowed = isAdjacentBlockSolid(originBlockPos, EnumFacing.EAST)
        eastWaterCleared = eastWaterFlowed
        westWaterFlowed = isAdjacentBlockSolid(originBlockPos, EnumFacing.WEST)
        westWaterCleared = westWaterFlowed
    }

    override fun onDisable() {
        flushDelayedPackets()
        SilentHotbar.resetSlot(this)
    }

    @Suppress("CyclomaticComplexMethod", "ComplexCondition", "NestedBlockDepth") // Timed bucket sequence with blink handoff.
    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (!initializedOnGround && player.onGround) {
            if (hasClearAirAroundPlayer()) {
                initializedOnGround = true
                originBlockPos = BlockPos(player.posX, player.posY, player.posZ)
                startY = player.posY
                initDelayTimer.reset()
            } else {
                chat("§cInvalid starting pos for Polar1. Please build two blocks up with air to all sites.")
                Flight.state = false
                return
            }
        }

        resolveWaterBucketSlot()

        if (waterBucketSlot >= 0) {
            player.rotationPitch = 90f
            if (pendingSecondClick) {
                SilentHotbar.selectSlotSilently(this, waterBucketSlot, immediate = true, render = false, resetManually = true)
            }
        }

        if (initDelayTimer.hasTimePassed(500) && waterBucketSlot >= 0 && initializedOnGround) {
            if (pendingFirstClick) {
                useWaterBucket()
                pendingFirstClick = false
                firstClickTimer.reset()
                waitingStartBlink = true
            } else if (pendingSecondClick && hasWaterFlowedAllSides()) {
                useWaterBucket()
                secondClickTimer.reset()
                pendingSecondClick = false
                waitingStopBlink = true
            }
        }

        if (waitingStartBlink && firstClickTimer.hasTimePassed(25)) {
            blinkRequested = true
            waitingStartBlink = false
        }

        if (waitingStopBlink && secondClickTimer.hasTimePassed(725)) {
            blinkRequested = false
            waitingStopBlink = false
            flushDelayedPackets()
            flyStartTimer.reset()
            waitingStartFly = true
        }

        if (waitingStartFly && flyStartTimer.hasTimePassed(475)) {
            blinkRequested = true
            flyingActive = true
            waitingStartFly = false
        }
    }

    override fun onMovementInput(event: MovementInputEvent) {
        val input = event.originalInput

        if (flyingActive) {
            input.moveForward = 1f
            return
        }

        if (!pendingFirstClick && pendingSecondClick) {
            input.moveForward = 0f
            input.moveStrafe = 0f
        }
    }

    @Suppress("NestedBlockDepth") // Block updates near origin drive water-flow flags during setup.
    override fun onPacket(event: PacketEvent) {
        if (event.eventType != EventState.RECEIVE) {
            return
        }

        val packet = event.packet

        if (packet is S08PacketPlayerPosLook) {
            Flight.state = false
            return
        }

        if (!flyingActive) {
            when (packet) {
                is S23PacketBlockChange -> {
                    val pos = packet.blockPosition
                    if (isNearOrigin(pos)) {
                        updateAdjacentWaterState(pos, packet.blockState.block)
                    }
                }
                is S22PacketMultiBlockChange -> {
                    for (update in packet.changedBlocks) {
                        val pos = update.pos
                        if (isNearOrigin(pos)) {
                            updateAdjacentWaterState(pos, update.blockState.block)
                        }
                    }
                }
            }
        }

        if (blinkRequested) {
            event.cancelEvent()
            delayedPackets += packet
        }
    }

    override fun onBB(event: BlockBBEvent) {
        if (!flyingActive) {
            return
        }

        val block = event.block
        if ((block is BlockAir || block is BlockLiquid) && event.y < startY) {
            event.boundingBox = AxisAlignedBB.fromBounds(
                event.x.toDouble(),
                event.y.toDouble(),
                event.z.toDouble(),
                event.x + 1.0,
                event.y + 1.0,
                event.z + 1.0
            )
        }
    }

    private fun resolveWaterBucketSlot() {
        if (waterBucketSlot != -1 || !initializedOnGround) {
            return
        }

        val slot = InventoryUtils.findItem(36, 44, Items.water_bucket)
        if (slot != null) {
            waterBucketSlot = slot - 36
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

    @Suppress("CyclomaticComplexMethod") // One branch per adjacent face for flow/cleared state.
    private fun updateAdjacentWaterState(pos: BlockPos, block: Block) {
        if (originBlockPos.north() == pos && block is BlockStaticLiquid) {
            northWaterFlowed = true
        }
        if (originBlockPos.south() == pos && block is BlockStaticLiquid) {
            southWaterFlowed = true
        }
        if (originBlockPos.west() == pos && block is BlockStaticLiquid) {
            westWaterFlowed = true
        }
        if (originBlockPos.east() == pos && block is BlockStaticLiquid) {
            eastWaterFlowed = true
        }
        if (originBlockPos.north() == pos && block is BlockAir) {
            northWaterCleared = true
        }
        if (originBlockPos.south() == pos && block is BlockAir) {
            southWaterCleared = true
        }
        if (originBlockPos.west() == pos && block is BlockAir) {
            westWaterCleared = true
        }
        if (originBlockPos.east() == pos && block is BlockAir) {
            eastWaterCleared = true
        }
    }

    @Suppress("NestedBlockDepth") // Small 3D neighborhood around the placed origin block.
    private fun isNearOrigin(pos: BlockPos): Boolean {
        if (flyingActive) {
            return false
        }
        for (i in -1..1) {
            for (j in -2..0) {
                for (k in -1..1) {
                    val x = originBlockPos.x + i
                    val y = originBlockPos.y + j
                    val z = originBlockPos.z + k
                    if (x == pos.x && y == pos.y && z == pos.z) {
                        return true
                    }
                }
            }
        }
        return false
    }

    private fun hasWaterFlowedAllSides(): Boolean =
        northWaterFlowed && southWaterFlowed && westWaterFlowed && eastWaterFlowed

    private fun isAdjacentBlockSolid(pos: BlockPos, facing: EnumFacing): Boolean {
        val offset = pos.offset(facing)
        return mc.theWorld.getBlockState(offset).block.material != Material.air
    }

    private fun hasClearAirAroundPlayer(): Boolean {
        val player = mc.thePlayer ?: return false
        for (i in -1..1) {
            for (facing in EnumFacing.values()) {
                if (!facing.axis.isHorizontal) {
                    continue
                }
                val x = player.posX + facing.frontOffsetX
                val y = player.posY + i
                val z = player.posZ + facing.frontOffsetZ
                if (mc.theWorld.getBlockState(BlockPos(x, y, z)).block.material != Material.air) {
                    return false
                }
            }
        }
        return true
    }

    private fun flushDelayedPackets() {
        if (delayedPackets.isEmpty()) {
            return
        }
        PacketUtils.schedulePacketProcess(delayedPackets.toList())
        delayedPackets.clear()
    }
}