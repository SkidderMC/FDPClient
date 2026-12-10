/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.look

import net.minecraft.entity.player.EntityPlayer
import kotlin.math.abs
import kotlin.math.floor

/** Keeps a reported yaw on the same winding as the reference, including the wide-turn case. */
object LookSync {
    fun wrapRelative(reference: Float, angle: Float): Float {
        var aligned = angle
        while (reference - aligned >= 180f) aligned += 360f
        while (reference - aligned < -180f) aligned -= 360f
        return aligned
    }

    fun align(reference: Float, angle: Float, wideTurn: Boolean): Float {
        var step = 360f
        if (wideTurn && abs(angle - reference) > 1_800_000f) {
            step = floor(abs(angle - reference) / 360f) * 360f
        }
        var aligned = reference
        while (angle - aligned >= 180f) aligned += step
        while (angle - aligned < -180f) aligned -= step
        return aligned
    }

    fun syncAngles(player: EntityPlayer, wideTurn: Boolean): Pair<Float, Float> {
        val yaw = align(player.prevRotationYaw, player.rotationYaw, wideTurn)
        val pitch = player.rotationPitch.coerceIn(-90f, 90f)
        return yaw to pitch
    }
}
