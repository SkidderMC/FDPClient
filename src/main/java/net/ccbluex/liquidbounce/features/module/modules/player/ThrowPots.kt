@file:Suppress("LoopWithTooManyJumpStatements")

/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.config.KeyBindValue
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.KeyStateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.inventory.isSplashPotion
import net.minecraft.item.ItemPotion
import net.minecraft.potion.Potion
import org.lwjgl.input.Keyboard

object ThrowPots : Module("ThrowPots", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val delayBeforeClick by intRange("DelayBeforeClick", 1..2, 0..5)
    private val delayAfterThrow by intRange("DelayAfterThrow", 1..2, 0..5)
    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)

    private data class PotionBind(val group: Configurable, val potionId: Int)

    private val binds = listOf(
        potionBind("Regeneration", Potion.regeneration.id),
        potionBind("Speed", Potion.moveSpeed.id),
        potionBind("Poison", Potion.poison.id),
        potionBind("FireResistance", Potion.fireResistance.id),
        potionBind("InstantHealth", Potion.heal.id),
        potionBind("NightVision", Potion.nightVision.id),
        potionBind("Weakness", Potion.weakness.id),
        potionBind("Strength", Potion.damageBoost.id),
        potionBind("Slowness", Potion.moveSlowdown.id),
        potionBind("JumpBoost", Potion.jump.id),
        potionBind("InstantDamage", Potion.harm.id),
        potionBind("WaterBreathing", Potion.waterBreathing.id),
        potionBind("Invisibility", Potion.invisibility.id),
    )

    private val queue = ArrayDeque<Int>()
    private var ticksSinceSlotSwitch = 0
    private var ticksSinceThrow = 0
    private var potionThrown = false

    init {
        addValues(binds.map { it.group })
    }

    override fun onEnable() {
        queue.clear()
        resetThrowState()
    }

    override fun onDisable() {
        queue.clear()
        SilentHotbar.resetSlot(this)
    }

    val onKey = handler<KeyStateEvent> { event ->
        if (!event.pressed || mc.thePlayer == null) return@handler
        val pressed = binds.firstOrNull { bind ->
            val key = bind.group.values.filterIsInstance<KeyBindValue>().firstOrNull() ?: return@firstOrNull false
            key.get() == event.key
        } ?: return@handler

        findSplashPotionHotbar(pressed.potionId)?.let { queue.addLast(it) }
    }

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null) {
            queue.clear()
            resetThrowState()
            return@handler
        }

        ticksSinceSlotSwitch++
        ticksSinceThrow++

        val targetSlot = queue.firstOrNull()
        if (targetSlot == null) {
            resetThrowState()
            return@handler
        }

        if (player.inventory.currentItem != targetSlot) {
            SilentHotbar.selectSlotSilently(this, targetSlot, render = !silentSlotSwitching)
            resetThrowState()
            return@handler
        }

        if (!potionThrown && ticksSinceSlotSwitch > delayBeforeClick.random()) {
            mc.rightClickMouse()
            potionThrown = true
            ticksSinceThrow = 0
        }

        if (potionThrown && ticksSinceThrow >= delayAfterThrow.random()) {
            queue.removeFirst()
            resetThrowState()
        }
    }

    private fun resetThrowState() {
        ticksSinceSlotSwitch = 0
        ticksSinceThrow = 0
        potionThrown = false
    }

    private fun findSplashPotionHotbar(potionId: Int): Int? {
        val player = mc.thePlayer ?: return null
        for (slot in 0..8) {
            val stack = player.inventory.getStackInSlot(slot) ?: continue
            if (stack.item !is ItemPotion || !stack.isSplashPotion()) continue
            val item = stack.item as ItemPotion
            val primary = item.getEffects(stack)?.firstOrNull()?.potionID ?: continue
            if (primary == potionId) return slot
        }
        return null
    }

    private fun potionBind(name: String, potionId: Int): PotionBind {
        val group = Configurable(name)
        group.keybind("Key", Keyboard.KEY_NONE)
        return PotionBind(group, potionId)
    }
}