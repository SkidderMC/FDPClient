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
import net.ccbluex.liquidbounce.features.module.modules.client.AntiBot.isBot
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.entity.EntityLivingBase
import net.minecraft.item.ItemFishingRod

object ThrowRod : Module("ThrowRod", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val minRange by float("MinRange", 3f, 0f..20f)
    private val maxRange by float("MaxRange", 6f, 0f..20f)
    private val onlyWhileKillAura by boolean("OnlyWhileKillAura", false)
    private val silentSlot by boolean("SilentSlotSwitching", true)
    private val rodDelay by int("RodDelay", 250, 0..2000, "ms")

    private val timer = MSTimer()

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (onlyWhileKillAura && (!KillAura.handleEvents() || KillAura.target == null)) return@handler
        if (!timer.hasTimePassed(rodDelay)) return@handler

        val target = KillAura.target as? EntityLivingBase
            ?: mc.theWorld.loadedEntityList
                .filterIsInstance<EntityLivingBase>()
                .filter { it != player && isSelected(it, true) && !isBot(it) }
                .minByOrNull { player.getDistanceToEntityBox(it) }
            ?: return@handler

        val distance = player.getDistanceToEntityBox(target)
        if (distance < minRange || distance > maxRange) return@handler

        val rodSlot = (0..8).firstOrNull { slot ->
            player.inventory.getStackInSlot(slot)?.item is ItemFishingRod
        } ?: return@handler

        SilentHotbar.selectSlotSilently(this, rodSlot, immediate = silentSlot)
        mc.gameSettings.keyBindUseItem.pressed = true
        timer.reset()
    }

    override fun onDisable() {
        mc.gameSettings.keyBindUseItem.pressed = false
        SilentHotbar.resetSlot(this)
    }
}