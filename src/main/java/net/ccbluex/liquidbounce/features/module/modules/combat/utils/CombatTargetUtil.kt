/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.utils

import net.ccbluex.liquidbounce.features.module.modules.combat.Aimbot
import net.ccbluex.liquidbounce.features.module.modules.combat.KillAura
import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.minecraft.entity.EntityLivingBase
import kotlin.math.abs
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.angleDifference

object CombatTargetUtil : MinecraftInstance {

    fun getActiveTargetOrDefault(entity: EntityLivingBase?): EntityLivingBase? {
        if (KillAura.handleEvents()) {
            KillAura.target?.let { return it }
        }
        if (Aimbot.handleEvents()) {
            if (mc.thePlayer == null || mc.theWorld == null) {
                return entity
            }
            val hovered = mc.objectMouseOver?.entityHit as? EntityLivingBase
            if (hovered != null) {
                return hovered
            }
        }
        return entity
    }

    fun getActiveTarget(): EntityLivingBase? = getActiveTargetOrDefault(null)

    fun getEntityLookAngleToPlayer(entity: EntityLivingBase): Float {
        val player = mc.thePlayer ?: return 180f
        val dx = player.posX - entity.posX
        val dz = player.posZ - entity.posZ
        val angleToPlayer = Math.toDegrees(kotlin.math.atan2(dz, dx)).toFloat() - 90f
        return abs(angleDifference(angleToPlayer, entity.rotationYaw))
    }
}
