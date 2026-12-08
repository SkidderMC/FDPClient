/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.client.settings.GameSettings
import net.minecraft.entity.item.EntityTNTPrimed
import net.minecraft.item.ItemSword
import kotlin.math.max

object TNTBlock : Module("TNTBlock", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT, spacedName = "TNT Block") {

    private val range by float("Range", 8.2f, 1f..12f)
    private val minDamage by float("MinDamageToBlock", 0f, 0f..20f)
    private val maxFuse by int("MaxFuse", 4, 0..80, "ticks")

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val held = player.heldItem ?: return@handler
        if (held.item !is ItemSword) return@handler

        val shouldBlock = mc.theWorld.loadedEntityList.any { entity ->
            entity is EntityTNTPrimed
                && entity.fuse <= maxFuse
                && player.getDistanceToEntity(entity) < range
                && estimateExplosionDamage(entity, player) >= minDamage
        }

        val manualUse = GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)
        if (shouldBlock && !manualUse) {
            mc.gameSettings.keyBindUseItem.pressed = true
        } else if (!manualUse) {
            mc.gameSettings.keyBindUseItem.pressed = false
        }
    }

    private fun estimateExplosionDamage(tnt: EntityTNTPrimed, player: net.minecraft.entity.player.EntityPlayer): Float {
        val distance = player.getDistanceToEntity(tnt).toDouble()
        if (distance > 8.0) return 0f
        val impact = (1.0 - distance / 8.0) * tnt.fuse.toDouble().coerceAtMost(80.0) / 80.0
        return (impact * impact * 12.0).toFloat().let { max(it, 0f) }
    }
}