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
import net.ccbluex.liquidbounce.features.module.modules.combat.KillAura
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.Scaffold
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.GuiChat
import net.minecraft.init.Items
import net.minecraft.item.ItemFood

object AutoEat : Module("AutoEat", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val hungerThreshold by intRange("Hunger", 18..18, 0..20)
    private val useGapple by boolean("UseGapple", false)
    private val silentSlot by boolean("SilentSlotSwitching", true)
    private val notWhileKillAura by boolean("NotWhileKillAura", false)
    private val notWhileScaffold by boolean("NotWhileScaffold", true)
    private val pauseAfterScreen by int("PauseAfterScreen", 250, 0..1000, "ms")

    private val screenTimer = MSTimer()
    private var foodSlot = -1

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val screen = mc.currentScreen
        if (screen != null && screen !is GuiChat) {
            screenTimer.reset()
            return@handler
        }
        if (!screenTimer.hasTimePassed(pauseAfterScreen)) return@handler
        if (notWhileKillAura && KillAura.handleEvents() && KillAura.target != null) return@handler
        if (notWhileScaffold && Scaffold.handleEvents()) return@handler

        val threshold = nextInt(hungerThreshold.first, hungerThreshold.last + 1)
        if (player.foodStats.foodLevel >= threshold) {
            foodSlot = -1
            return@handler
        }

        foodSlot = findFoodHotbarSlot()
        if (foodSlot < 0) return@handler

        SilentHotbar.selectSlotSilently(this, foodSlot, immediate = silentSlot)
        mc.gameSettings.keyBindUseItem.pressed = true
    }

    override fun onDisable() {
        foodSlot = -1
        mc.gameSettings.keyBindUseItem.pressed = false
        SilentHotbar.resetSlot(this)
    }

    private fun findFoodHotbarSlot(): Int {
        var bestFood = -1
        var bestGapple = -1
        for (slot in 0..8) {
            val stack = mc.thePlayer?.inventory?.getStackInSlot(slot) ?: continue
            if (stack.item is ItemFood) {
                val item = stack.item
                if (useGapple && item == Items.golden_apple) {
                    bestGapple = slot
                } else if (bestFood < 0) {
                    bestFood = slot
                }
            }
        }
        return if (bestFood >= 0) bestFood else bestGapple
    }
}