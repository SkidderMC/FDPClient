/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.MouseRotationEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.client.AntiBot.isBot
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.hitBox
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.rotationDifference
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.searchCenter
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import kotlin.math.abs

object AimAssist : Module("AimAssist", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val range by float("Range", 5f, 1f..10f)
    private val horizontalFov by float("HorizontalFOV", 90f, 1f..180f)
    private val verticalFov by float("VerticalFOV", 90f, 1f..180f)
    private val horizontalStrength by float("HorizontalStrength", 0.35f, 0.05f..1f)
    private val verticalStrength by float("VerticalStrength", 0.35f, 0.05f..1f)
    private val onlyWhileClicking by boolean("OnlyWhileClicking", true)
    private val throughWalls by boolean("ThroughWalls", false)

    val onMouseRotation = handler<MouseRotationEvent> {
        if (onlyWhileClicking && !mc.gameSettings.keyBindAttack.isKeyDown) return@handler
        val player = mc.thePlayer ?: return@handler

        val target = mc.theWorld.loadedEntityList
            .filterIsInstance<EntityLivingBase>()
            .filter { it != player && isSelected(it, true) && !isBot(it) }
            .filter { player.getDistanceToEntityBox(it) <= range }
            .minByOrNull { player.getDistanceToEntityBox(it) } ?: return@handler

        val targetRotation = searchCenter(
            bb = target.hitBox,
            outborder = false,
            predict = true,
            lookRange = range,
            attackRange = range,
            throughWallsRange = if (throughWalls) range else 0f,
        ) ?: return@handler
        val currentRotation = Rotation(player.rotationYaw, player.rotationPitch)
        if (rotationDifference(targetRotation, currentRotation) > horizontalFov) return@handler
        if (abs(targetRotation.pitch - currentRotation.pitch) > verticalFov) return@handler

        val yawDiff = MathHelper.wrapAngleTo180_float(targetRotation.yaw - currentRotation.yaw) * horizontalStrength
        val pitchDiff = (targetRotation.pitch - currentRotation.pitch) * verticalStrength
        it.cursorDeltaX += yawDiff / 0.15
        it.cursorDeltaY += pitchDiff / 0.15
    }
}