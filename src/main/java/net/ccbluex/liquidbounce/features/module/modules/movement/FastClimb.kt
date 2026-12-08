/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.block.BlockUtils.collideBlockIntersects
import net.ccbluex.liquidbounce.utils.block.block
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.minecraft.block.Block
import net.minecraft.block.BlockLadder
import net.minecraft.block.BlockVine
import net.minecraft.init.Blocks
import net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition
import net.minecraft.network.play.client.C03PacketPlayer.C06PacketPlayerPosLook
import net.minecraft.network.play.client.C07PacketPlayerDigging
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import kotlin.math.floor

object FastClimb : Module(
    "FastClimb",
    Category.MOVEMENT,
    Category.SubCategory.MOVEMENT_MAIN,
    legacyNames = arrayOf("FastLadder"),
) {

    val mode by choices(
        "Mode",
        arrayOf(
            "Vanilla", "Delay", "Position", "Verus", "Vulcan", "Clip",
            "AAC3.0.0", "AAC3.0.5", "SAAC3.1.2", "AAC3.1.2",
        ),
        "Vanilla",
    )
        .describe("Anticheat-specific method used to climb faster.")
    private val speed by float("Speed", 1F, 0.01F..5F) { mode == "Vanilla" }
        .describe("Upward speed when climbing a ladder or vine.")

    // Delay mode | Separated Vanilla & Delay speed value
    private val climbSpeed by float("ClimbSpeed", 1F, 0.01F..5F) { mode == "Delay" }
        .describe("Upward speed used per climb burst in delay mode.")
    private val tickDelay by int("TickDelay", 10, 1..20) { mode == "Delay" }
        .describe("Ticks to wait between climb bursts in delay mode.")

    private val positionSpeed by float("PositionSpeed", 0.4f, 0.2f..2f) { mode == "Position" }
        .describe("Upward step applied in position mode.")
    private val positionTickDelay by int("PositionTickDelay", 0, 0..20) { mode == "Position" }
        .describe("Tick delay between position climbs.")

    private val verusMotionY by float("VerusMotionY", 0.5f, 0.2f..2f) { mode == "Verus" }
        .describe("Upward motion used in Verus mode.")

    private val vulcanMotionY by float("VulcanMotionY", 5f, 0.2f..10f) { mode == "Vulcan" }
        .describe("Maximum upward motion used in Vulcan mode.")

    private val climbTimer by float("ClimbTimer", 1f, 0.1f..2f)
        { mode in setOf("Vanilla", "Delay", "Position", "Verus", "Vulcan") }
        .describe("Timer multiplier while climbing horizontally.")
    private val vines by boolean("Vines", true)
        .describe("Treat vines like ladders.")
    private val stopOnEnd by boolean("StopOnEnd", true)
        .describe("Apply a small upward motion when leaving a climbable block.")

    private val climbDelay = tickDelay
    private var climbCount = 0
    private var wasOnClimbable = false
    private var timerModified = false

    private fun playerClimb() {
        mc.thePlayer.motionY = 0.0
        mc.thePlayer.isInWeb = true
        mc.thePlayer.onGround = true

        mc.thePlayer.isInWeb = false
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val onClimbable = isOnClimbable(player)
        if (stopOnEnd && wasOnClimbable && !onClimbable) {
            player.motionY = 0.2
        }
        wasOnClimbable = onClimbable
    }

    val onMotion = handler<MotionEvent> {
        val player = mc.thePlayer ?: return@handler
        if (isClimbing(player)) {
            timerModified = true
            mc.timer.timerSpeed = climbTimer.coerceAtLeast(0.1f)
        } else if (timerModified) {
            mc.timer.timerSpeed = 1f
            timerModified = false
        }
    }

    override fun onDisable() {
        if (timerModified) {
            mc.timer.timerSpeed = 1f
            timerModified = false
        }
    }

    val onMove = handler<MoveEvent> { event ->
        val mode = mode

        val thePlayer = mc.thePlayer ?: return@handler

        when {
            mode == "Vanilla" && thePlayer.isCollidedHorizontally && thePlayer.isOnLadder -> {
                event.y = speed.toDouble()
                thePlayer.motionY = 0.0
            }

            mode == "Position" && isClimbing(thePlayer) &&
                thePlayer.ticksExisted % (positionTickDelay + 1) == 0 -> {
                val step = positionSpeed.toDouble()
                sendPacket(
                    C06PacketPlayerPosLook(
                        thePlayer.posX,
                        thePlayer.posY + step,
                        thePlayer.posZ,
                        thePlayer.rotationYaw,
                        thePlayer.rotationPitch,
                        false,
                    ),
                )
                thePlayer.setPosition(thePlayer.posX, thePlayer.posY + step, thePlayer.posZ)
            }

            mode == "Verus" && isOnClimbable(thePlayer) && thePlayer.ticksExisted % 3 != 0 -> {
                event.y = verusMotionY.toDouble()
                thePlayer.motionY = 0.0
            }

            mode == "Vulcan" && isOnClimbable(thePlayer) -> {
                var motion = 0.0
                val cap = vulcanMotionY.toDouble()
                var offset = cap % 1.0
                while (offset <= cap) {
                    if (!isClimbableAtYOffset(thePlayer, offset)) {
                        if (!isClimbableAtYOffset(thePlayer, offset - 1.0)) {
                            break
                        }
                    }
                    motion = offset
                    offset += 1.0
                }
                event.y = motion
                sendPacket(
                    C07PacketPlayerDigging(
                        C07PacketPlayerDigging.Action.STOP_DESTROY_BLOCK,
                        BlockPos(thePlayer.posX, thePlayer.posY + 1.0, thePlayer.posZ),
                        EnumFacing.DOWN,
                    ),
                )
            }

            mode == "Delay" && thePlayer.isCollidedHorizontally && thePlayer.isOnLadder -> {

                if (climbCount >= climbDelay) {

                    event.y = climbSpeed.toDouble()
                    playerClimb()

                    val currentPos =
                        C04PacketPlayerPosition(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ, true)

                    sendPacket(currentPos)

                    climbCount = 0

                } else {
                    thePlayer.posY = thePlayer.prevPosY

                    playerClimb()
                    climbCount += 1

                }
            }


            mode == "AAC3.0.0" && thePlayer.isCollidedHorizontally -> {
                var x = 0.0
                var z = 0.0

                when (thePlayer.horizontalFacing) {
                    EnumFacing.NORTH -> z = -0.99
                    EnumFacing.EAST -> x = 0.99
                    EnumFacing.SOUTH -> z = 0.99
                    EnumFacing.WEST -> x = -0.99
                    else -> {}
                }

                val block = BlockPos(thePlayer.posX + x, thePlayer.posY, thePlayer.posZ + z).block

                if (block is BlockLadder || block is BlockVine) {
                    event.y = 0.5
                    thePlayer.motionY = 0.0
                }
            }

            mode == "AAC3.0.5" && mc.gameSettings.keyBindForward.isKeyDown &&
                    collideBlockIntersects(thePlayer.entityBoundingBox) {
                        it is BlockLadder || it is BlockVine
                    } -> {
                event.x = 0.0
                event.y = 0.5
                event.z = 0.0

                thePlayer.motionX = 0.0
                thePlayer.motionY = 0.0
                thePlayer.motionZ = 0.0
            }

            mode == "SAAC3.1.2" && thePlayer.isCollidedHorizontally &&
                    thePlayer.isOnLadder -> {
                event.y = 0.1649
                thePlayer.motionY = 0.0
            }

            mode == "AAC3.1.2" && thePlayer.isCollidedHorizontally &&
                    thePlayer.isOnLadder -> {
                event.y = 0.1699
                thePlayer.motionY = 0.0
            }

            mode == "Clip" && thePlayer.isOnLadder && mc.gameSettings.keyBindForward.isKeyDown -> {
                for (i in thePlayer.posY.toInt()..thePlayer.posY.toInt() + 8) {
                    val block = BlockPos(thePlayer.posX, i.toDouble(), thePlayer.posZ).block

                    if (block !is BlockLadder) {
                        var x = 0.0
                        var z = 0.0

                        when (thePlayer.horizontalFacing) {
                            EnumFacing.NORTH -> z = -1.0
                            EnumFacing.EAST -> x = 1.0
                            EnumFacing.SOUTH -> z = 1.0
                            EnumFacing.WEST -> x = -1.0
                            else -> {}
                        }

                        thePlayer.setPosition(thePlayer.posX + x, i.toDouble(), thePlayer.posZ + z)
                        break
                    } else {
                        thePlayer.setPosition(thePlayer.posX, i.toDouble(), thePlayer.posZ)
                    }
                }
            }
        }
    }

    val onBlockBB = handler<BlockBBEvent> { event ->
        if (mc.thePlayer != null && (event.block is BlockLadder || event.block is BlockVine) &&
            mode == "AAC3.0.5" && mc.thePlayer.isOnLadder
        )
            event.boundingBox = null
    }

    private fun isClimbing(player: net.minecraft.client.entity.EntityPlayerSP) =
        isOnClimbable(player) && player.isCollidedHorizontally

    private fun isOnClimbable(player: net.minecraft.client.entity.EntityPlayerSP): Boolean {
        if (player.isSpectator) {
            return false
        }
        val world = mc.theWorld ?: return false
        val block = blockAtFeet(player)
        return block is BlockLadder || vines && block is BlockVine
    }

    private fun isClimbableAtYOffset(
        player: net.minecraft.client.entity.EntityPlayerSP,
        yOffset: Double,
    ): Boolean {
        val block = blockAt(player, player.entityBoundingBox.minY + yOffset)
        return block is BlockLadder || vines && block is BlockVine
    }

    private fun blockAtFeet(player: net.minecraft.client.entity.EntityPlayerSP): Block =
        blockAt(player, player.entityBoundingBox.minY)

    private fun blockAt(player: net.minecraft.client.entity.EntityPlayerSP, y: Double): Block {
        val world = mc.theWorld ?: return Blocks.air
        val x = floor(player.posX).toInt()
        val yPos = floor(y).toInt()
        val z = floor(player.posZ).toInt()
        return world.getBlockState(BlockPos(x, yPos, z)).block
    }

    override val tag
        get() = mode
}