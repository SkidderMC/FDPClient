/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.killaura

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.minecraft.entity.EntityLivingBase

class HysteresisRangeTracker : MinecraftInstance {
    var pendingIncreaseThreshold = false
    var canShrinkThreshold = true
    var withinRange = false
    var canExpandThreshold = true
    var pendingDecreaseThreshold = false

    private var pendingThreshold = 0.0
    private var currentThreshold = 0.0
    private var lastDistance = 0.0

    fun getCurrentThreshold(): Double = currentThreshold

    fun isWithinRange(): Boolean = withinRange

    fun reset(sampler: () -> Double) {
        currentThreshold = sampler()
        withinRange = false
        canShrinkThreshold = true
        canExpandThreshold = true
        pendingDecreaseThreshold = false
        pendingIncreaseThreshold = false
        lastDistance = 0.0
    }

    fun updateRange(
        entity: EntityLivingBase?,
        previous: EntityLivingBase?,
        sampler: () -> Double,
    ) {
        val player = mc.thePlayer ?: return
        val distance = if (entity != null) player.getDistanceToEntityBox(entity).toDouble() else 0.0
        updateRangeWithDistance(entity, previous, sampler, distance)
    }

    @Suppress("CyclomaticComplexMethod")
    fun updateRangeWithDistance(
        entity: EntityLivingBase?,
        previous: EntityLivingBase?,
        sampler: () -> Double,
        distance: Double,
    ) {
        if (entity == null && previous != null && canExpandThreshold) {
            currentThreshold = sampler()
            withinRange = false
            canExpandThreshold = false
            canShrinkThreshold = true
            pendingIncreaseThreshold = false
            pendingDecreaseThreshold = false
        } else if (entity != null) {
            if (distance < currentThreshold && canShrinkThreshold) {
                pendingThreshold = sampler()
                canShrinkThreshold = false
                canExpandThreshold = true
                if (pendingThreshold >= currentThreshold) {
                    currentThreshold = pendingThreshold
                } else {
                    pendingDecreaseThreshold = true
                }
            }

            if (pendingDecreaseThreshold && (distance > lastDistance || distance < pendingThreshold)) {
                currentThreshold = pendingThreshold
                pendingDecreaseThreshold = false
            }

            if (distance > currentThreshold && canExpandThreshold) {
                pendingThreshold = sampler()
                canExpandThreshold = false
                canShrinkThreshold = true
                if (pendingThreshold <= currentThreshold) {
                    currentThreshold = pendingThreshold
                } else {
                    pendingIncreaseThreshold = true
                }
            }

            if (pendingIncreaseThreshold && (distance < lastDistance || distance > pendingThreshold)) {
                currentThreshold = pendingThreshold
                pendingIncreaseThreshold = false
            }

            lastDistance = distance
            withinRange = distance < currentThreshold
        }
    }
}