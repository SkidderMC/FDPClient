/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.init.Items
import net.minecraft.item.ItemBow

object BowBoost : Module("BowBoost", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val shootDelay by int("ShootDelay", 150, 0..1000, "ms")
    private val requireArrows by boolean("RequireArrows", true)

    private val timer = MSTimer()
    private var boosting = false

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (player.onGround && !boosting) return@handler

        val bowSlot = findBowHotbarSlot()
        if (bowSlot < 0) return@handler
        if (requireArrows && !hasArrows()) return@handler

        SilentHotbar.selectSlotSilently(this, bowSlot, immediate = true)
        if (timer.hasTimePassed(shootDelay)) {
            mc.gameSettings.keyBindUseItem.pressed = true
            boosting = true
            timer.reset()
        }
    }

    override fun onDisable() {
        boosting = false
        mc.gameSettings.keyBindUseItem.pressed = false
        SilentHotbar.resetSlot(this)
    }

    private fun findBowHotbarSlot(): Int =
        (0..8).firstOrNull { slot ->
            val stack = mc.thePlayer?.inventory?.getStackInSlot(slot) ?: return@firstOrNull false
            stack.item is ItemBow
        } ?: -1

    private fun hasArrows(): Boolean {
        val inventory = mc.thePlayer?.inventory ?: return false
        return (0 until inventory.sizeInventory).any {
            inventory.getStackInSlot(it)?.item == Items.arrow
        }
    }
}