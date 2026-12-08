/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("LongMethod", "CyclomaticComplexMethod")

package net.ccbluex.liquidbounce.utils.rotation.ai

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

object RotationFeatureExtractor : MinecraftInstance {

    fun extractFeatures(
        player: EntityPlayerSP,
        entity: EntityLivingBase,
        state: RotationFeatureState,
        previousRotation: Rotation,
        lastTickRotation: Rotation,
    ): FloatArray {
        if (!state.isInitialized()) {
            state.initialize(player, entity)
        }

        val eyeX = player.posX
        val eyeY = player.posY + player.eyeHeight.toDouble()
        val eyeZ = player.posZ
        val targetEyeX = entity.posX
        val targetEyeY = entity.posY + entity.eyeHeight.toDouble()
        val targetEyeZ = entity.posZ

        val deltaX = targetEyeX - eyeX
        val deltaY = targetEyeY - eyeY
        val deltaZ = targetEyeZ - eyeZ
        val horizontalDistance = hypot(deltaX, deltaZ)
        val distance = sqrt(deltaX * deltaX + deltaY * deltaY + deltaZ * deltaZ)

        val yawError = MathHelper.wrapAngleTo180_float(
            Math.toDegrees(-atan2(deltaX, deltaZ)).toFloat() - previousRotation.yaw
        )
        val pitchError = Math.toDegrees(-atan2(deltaY, horizontalDistance)).toFloat() - previousRotation.pitch

        val targetMotionX = (entity.posX - state.getPrevTargetX()).toFloat()
        val targetMotionY = (entity.posY - state.getPrevTargetY()).toFloat()
        val targetMotionZ = (entity.posZ - state.getPrevTargetZ()).toFloat()
        val targetOnGround = if (entity.onGround) 1f else 0f
        val targetHurtEdge = if (entity.hurtTime == 10 && state.getPrevTargetHurtTime() != 10) 1f else 0f
        val playerHurtEdge = if (player.hurtTime == 10 && state.getPrevPlayerHurtTime() != 10) 1f else 0f

        val jumpPhase = resolveJumpPhase(player, state)
        val phaseGround = if (jumpPhase == "ground") 1f else 0f
        val phaseAscending = if (jumpPhase == "ascending") 1f else 0f
        val phasePeak = if (jumpPhase == "peak") 1f else 0f
        val phaseDescending = if (jumpPhase == "descending") 1f else 0f

        val forward = if (mc.gameSettings.keyBindForward.isKeyDown) 1f else 0f
        val left = if (mc.gameSettings.keyBindLeft.isKeyDown) 1f else 0f
        val right = if (mc.gameSettings.keyBindRight.isKeyDown) 1f else 0f
        val back = if (mc.gameSettings.keyBindBack.isKeyDown) 1f else 0f
        val jump = if (mc.gameSettings.keyBindJump.isKeyDown) 1f else 0f

        val angularOffset = if (distance < 1.0e-6) {
            0f
        } else {
            val aimVector = RotationUtils.getVectorForRotation(lastTickRotation.pitch, previousRotation.yaw)
            val dirX = deltaX / distance
            val dirY = deltaY / distance
            val dirZ = deltaZ / distance
            val dot = (aimVector.xCoord * dirX + aimVector.yCoord * dirY + aimVector.zCoord * dirZ)
                .coerceIn(-1.0, 1.0)
            Math.toDegrees(kotlin.math.acos(dot)).toFloat()
        }

        val features = floatArrayOf(
            yawError,
            pitchError,
            distance.toFloat(),
            previousRotation.pitch,
            entity.hurtTime.toFloat(),
            targetMotionX,
            targetMotionY,
            targetMotionZ,
            targetOnGround,
            state.getLastYawDelta(),
            state.getLastPitchDelta(),
            if (player.onGround) 1f else 0f,
            player.hurtTime.toFloat(),
            player.motionX.toFloat(),
            player.motionY.toFloat(),
            player.motionZ.toFloat(),
            phaseGround,
            phaseAscending,
            phasePeak,
            phaseDescending,
            forward,
            left,
            right,
            back,
            jump,
            angularOffset,
            targetHurtEdge,
            playerHurtEdge,
        )

        state.update(player, entity, jumpPhase)
        return features
    }

    private fun resolveJumpPhase(player: EntityPlayerSP, state: RotationFeatureState): String {
        val onGround = player.onGround
        val motionY = player.motionY
        val wasOnGround = state.isPrevPlayerOnGround()
        return when {
            onGround && !wasOnGround -> "ground"
            !onGround && wasOnGround && motionY > 0.0 -> "ascending"
            !onGround && motionY > 0.0 -> "ascending"
            !onGround && motionY <= 0.0 && motionY > -0.1 -> "peak"
            !onGround && motionY <= -0.1 -> "descending"
            onGround -> "ground"
            else -> state.getJumpPhase()
        }
    }
}