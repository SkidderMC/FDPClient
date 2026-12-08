/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("CyclomaticComplexMethod", "NestedBlockDepth")

package net.ccbluex.liquidbounce.features.module.modules.player.scaffolds

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.RotationUpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.block.block
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.minecraft.block.BlockAir
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.MathHelper
import net.minecraft.util.MovingObjectPosition
import kotlin.math.atan2
import kotlin.math.sqrt

object FailedScaffold : Module("FailedScaffold", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val yawSpeed by floatRange("YawSpeed", 30f..50f, 0f..180f)
    private val pitchSpeed by floatRange("PitchSpeed", 30f..50f, 0f..180f)
    private val strafe by boolean("Strafe", false)
    private val predictTicks by int("PredictTicks", 0, 0..2)

    private val sneak by boolean("Sneak", false)
    private val sneakSlowDown by float("SneakSlowDown", 0.3f, 0.1f..1f) { sneak }
    private val sameY by boolean("SameY", false)
    private val autoJump by boolean("AutoJump", false) { sameY }
    private val tellyBridge by boolean("TellyBridge", false) { sameY }

    private val rotationGroup = Configurable("Rotations")
    private val movementGroup = Configurable("Movement")

    private val rotationOptions = RotationSettings(this)

    private var offGroundTicks = 0
    private var strafeYawOffset = 45f
    private var sameYLevel: Double? = null

    init {
        moveValues(rotationGroup, "YawSpeed", "PitchSpeed", "Strafe", "PredictTicks")
        rotationOptions.nestInto(rotationGroup)
        moveValues(movementGroup, "Sneak", "SneakSlowDown", "SameY", "AutoJump", "TellyBridge")
        addValue(rotationGroup)
        addValue(movementGroup)
    }

    val onTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        offGroundTicks = if (player.onGround) 0 else offGroundTicks + 1
        if (player.onGround) {
            sameYLevel = player.posY
        }

        if (!sameY) return@handler
        if (!autoJump) return@handler
        if (!player.onGround) return@handler
        if (!player.isMoving) return@handler
        player.tryJump()
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        if (!sneak) return@handler
        val input = event.originalInput
        input.moveForward *= sneakSlowDown
        input.moveStrafe *= sneakSlowDown
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val target = findPlacementTarget() ?: return@handler
        val backwardYaw = player.rotationYaw - 180f + tellyYawOffset()
        var yawTarget = backwardYaw + strafeYawOffset

        if (strafe) {
            strafeYawOffset = adjustStrafeOffset(target, backwardYaw, strafeYawOffset)
            yawTarget = backwardYaw + strafeYawOffset
        }

        val yawStep = yawSpeed.random()
        val pitchStep = pitchSpeed.random()
        val yaw = stepAngle(player.rotationYaw, yawTarget, yawStep)
        val pitch = stepAngle(player.rotationPitch, computePitch(target), pitchStep)

        setTargetRotation(Rotation(yaw, pitch).fixedSensitivity(), rotationOptions)
    }

    private fun tellyYawOffset(): Float {
        val player = mc.thePlayer ?: return 0f
        if (!sameY) return 0f
        if (!autoJump) return 0f
        if (!tellyBridge) return 0f
        if (player.onGround) return 0f
        if (player.motionY >= 0.0) return 0f
        if (!player.isMoving) return 0f
        return -180f
    }

    private fun computePitch(target: BlockPos): Float {
        val player = mc.thePlayer ?: return 80f
        val dx = target.x + 0.5 - player.posX
        val dy = target.y + 0.5 - (player.posY + player.eyeHeight)
        val dz = target.z + 0.5 - player.posZ
        val flat = sqrt(dx * dx + dz * dz)
        return MathHelper.clamp_float(-(atan2(dy, flat) * (180.0 / Math.PI)).toFloat(), -90f, 90f)
    }

    private fun stepAngle(current: Float, target: Float, maxStep: Float): Float {
        val delta = MathHelper.wrapAngleTo180_float(target - current)
        return current + delta.coerceIn(-maxStep, maxStep)
    }

    private fun adjustStrafeOffset(target: BlockPos, backwardYaw: Float, currentOffset: Float): Float {
        val player = mc.thePlayer ?: return currentOffset
        val cardinal = MathHelper.wrapAngleTo180_float(backwardYaw) / 90f
        val facing = when {
            cardinal in -0.25f..0.25f -> EnumFacing.SOUTH
            cardinal in 0.25f..0.75f -> EnumFacing.WEST
            cardinal in -0.75f..-0.25f -> EnumFacing.EAST
            else -> EnumFacing.NORTH
        }

        var offset = currentOffset
        when (facing) {
            EnumFacing.NORTH -> when {
                player.posX > target.x + 0.63 -> offset = -45f
                player.posX < target.x + 0.38 -> offset = 45f
            }
            EnumFacing.SOUTH -> when {
                player.posX > target.x + 0.63 -> offset = 45f
                player.posX < target.x + 0.38 -> offset = -45f
            }
            EnumFacing.EAST -> when {
                player.posZ > target.z + 0.63 -> offset = -45f
                player.posZ < target.z + 0.38 -> offset = 45f
            }
            EnumFacing.WEST -> when {
                player.posZ > target.z + 0.63 -> offset = 45f
                player.posZ < target.z + 0.38 -> offset = -45f
            }
            else -> Unit
        }
        return offset
    }

    private fun findPlacementTarget(): BlockPos? {
        val player = mc.thePlayer ?: return null
        val world = mc.theWorld ?: return null

        val sameYBoost = if (sameY && sameYLevel != null) sameYLevel!! - player.posY else 0.0
        val forward = player.getLook(1f)
        val motionScale = (predictTicks.coerceAtLeast(1)) * 2.0
        val dx = if (player.motionX == 0.0 && player.motionZ == 0.0) forward.xCoord * motionScale else player.motionX * motionScale
        val dz = if (player.motionX == 0.0 && player.motionZ == 0.0) forward.zCoord * motionScale else player.motionZ * motionScale

        for (depth in 1..3) {
            val check = BlockPos(player.posX + dx, player.posY - depth + sameYBoost, player.posZ + dz)
            val state = check.block
            if (state !is BlockAir) {
                val above = check.up()
                if (above.block is BlockAir) {
                    return above
                }
            }
        }

        val hit = world.rayTraceBlocks(
            player.getPositionEyes(1f),
            player.getPositionEyes(1f).addVector(forward.xCoord * 4.5, forward.yCoord * 4.5, forward.zCoord * 4.5),
            false,
            false,
            true,
        )
        if (hit?.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            val placePos = hit.blockPos.offset(hit.sideHit)
            if (placePos.block is BlockAir) return placePos
        }

        return null
    }

    private fun ClosedFloatingPointRange<Float>.random(): Float {
        if (start >= endInclusive) return start
        return start + Math.random().toFloat() * (endInclusive - start)
    }
}