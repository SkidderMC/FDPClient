/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.MouseRotationEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.minecraft.util.MathHelper

object QuickTurn : Module("QuickTurn", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST, gameDetecting = false) {

    private val yawOffset by intRange("YawOffset", 180..180, -190..190)
    private val pitchOffset by intRange("PitchOffset", 0..0, -90..90)

    private var pending = false

    override fun onEnable() {
        pending = true
    }

    val onMouseRotation = handler<MouseRotationEvent> {
        if (!pending) return@handler
        val player = mc.thePlayer ?: return@handler

        pending = false
        val yaw = player.rotationYaw + nextInt(yawOffset.first, yawOffset.last + 1)
        val pitch = MathHelper.clamp_float(
            player.rotationPitch + nextInt(pitchOffset.first, pitchOffset.last + 1),
            -90f,
            90f,
        )
        val target = Rotation(yaw, pitch)
        val current = Rotation(player.rotationYaw, player.rotationPitch)
        val yawDiff = MathHelper.wrapAngleTo180_float(target.yaw - current.yaw)
        val pitchDiff = target.pitch - current.pitch
        it.cursorDeltaX = (yawDiff / 0.15f).toDouble()
        it.cursorDeltaY = (pitchDiff / 0.15f).toDouble()
        state = false
    }
}