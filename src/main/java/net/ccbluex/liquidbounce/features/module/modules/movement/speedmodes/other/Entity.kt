/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.entity.EntityLivingBase
import kotlin.math.cos
import kotlin.math.sin

/**
 * Adds horizontal motion while intersecting another living entity's bounding box.
 */
object Entity : SpeedMode("Entity") {
    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        val world = mc.theWorld ?: return
        if (!player.isMoving) return

        val intersecting = world.loadedEntityList.any { entity ->
            entity is EntityLivingBase &&
                entity !is EntityPlayerSP &&
                entity.entityBoundingBox.intersectsWith(player.entityBoundingBox)
        }
        if (!intersecting) return

        val amount = Speed.entityAdditionalSpeed.toDouble()
        val yaw = MovementUtils.direction
        player.motionX -= sin(yaw) * amount
        player.motionZ += cos(yaw) * amount
    }
}
