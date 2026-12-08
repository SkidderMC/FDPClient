/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.item.Item
import net.minecraft.item.ItemStack

object AutoUse : Module("AutoUse", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val itemId by int("ItemID", 373, 0..500)
    private val minDelay by intRange("MinDelay", 500..1000, 0..5000, "ms")
    private val silentSlot by boolean("SilentSlotSwitching", true)

    private val timer = MSTimer()
    private var cooldown = 500L

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null) return@handler
        if (!timer.hasTimePassed(cooldown)) return@handler

        val slot = (0..8).firstOrNull { hotbarSlot ->
            stackId(player.inventory.getStackInSlot(hotbarSlot)) == itemId
        } ?: return@handler

        SilentHotbar.selectSlotSilently(this, slot, immediate = silentSlot)
        mc.gameSettings.keyBindUseItem.pressed = true
        timer.reset()
        cooldown = nextInt(minDelay.first, minDelay.last + 1).toLong()
    }

    override fun onDisable() {
        mc.gameSettings.keyBindUseItem.pressed = false
        SilentHotbar.resetSlot(this)
    }

    private fun stackId(stack: ItemStack?): Int {
        stack ?: return -1
        return Item.getIdFromItem(stack.item)
    }
}