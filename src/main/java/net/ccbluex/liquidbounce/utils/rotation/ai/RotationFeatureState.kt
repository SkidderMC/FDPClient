/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.utils.rotation.ai

import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.entity.EntityLivingBase

class RotationFeatureState {

    private var initialized = false
    private var prevTargetX = 0.0
    private var prevTargetY = 0.0
    private var prevTargetZ = 0.0
    private var prevPlayerHurtTime = 0
    private var prevTargetHurtTime = 0
    private var prevPlayerOnGround = true
    private var jumpPhase = "ground"
    private var lastYawDelta = 0f
    private var lastPitchDelta = 0f

    fun setLastRotationDelta(yawDelta: Float, pitchDelta: Float) {
        lastYawDelta = yawDelta
        lastPitchDelta = pitchDelta
    }

    fun reset() {
        initialized = false
        prevTargetX = 0.0
        prevTargetY = 0.0
        prevTargetZ = 0.0
        prevPlayerHurtTime = 0
        prevTargetHurtTime = 0
        prevPlayerOnGround = true
        jumpPhase = "ground"
        lastYawDelta = 0f
        lastPitchDelta = 0f
    }

    fun isInitialized() = initialized

    fun isPrevPlayerOnGround() = prevPlayerOnGround

    fun getJumpPhase() = jumpPhase

    fun getLastYawDelta() = lastYawDelta

    fun getLastPitchDelta() = lastPitchDelta

    fun getPrevTargetX() = prevTargetX

    fun getPrevTargetY() = prevTargetY

    fun getPrevTargetZ() = prevTargetZ

    fun getPrevPlayerHurtTime() = prevPlayerHurtTime

    fun getPrevTargetHurtTime() = prevTargetHurtTime

    fun initialize(player: EntityPlayerSP, entity: EntityLivingBase) {
        prevTargetX = entity.posX
        prevTargetY = entity.posY
        prevTargetZ = entity.posZ
        prevPlayerHurtTime = player.hurtTime
        prevTargetHurtTime = entity.hurtTime
        prevPlayerOnGround = player.onGround
        jumpPhase = if (player.onGround) "ground" else "descending"
        initialized = true
    }

    fun syncTarget(entity: EntityLivingBase) {
        prevTargetX = entity.posX
        prevTargetY = entity.posY
        prevTargetZ = entity.posZ
        prevTargetHurtTime = entity.hurtTime
    }

    fun update(player: EntityPlayerSP, entity: EntityLivingBase, phase: String) {
        prevTargetX = entity.posX
        prevTargetY = entity.posY
        prevTargetZ = entity.posZ
        prevPlayerHurtTime = player.hurtTime
        prevTargetHurtTime = entity.hurtTime
        prevPlayerOnGround = player.onGround
        jumpPhase = phase
    }
}