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
import net.ccbluex.liquidbounce.injection.forge.mixins.gui.MixinGuiContainerAccessor
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.inventory.GuiContainer
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse

object InventoryClicker : Module("InventoryClicker", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST, gameDetecting = false) {

    private val cps by intRange("CPS", 16..17, 0..40)
    private val rightClick by boolean("RightClick", false)
    private val onlyOnShift by boolean("OnlyOnShiftClick", true)
    private val onlyOnLeftHold by boolean("OnlyOnLeftClick", true) { onlyOnShift }

    private val clickTimer = MSTimer()

    val onUpdate = handler<UpdateEvent> {
        val gui = mc.currentScreen as? GuiContainer ?: return@handler
        if (onlyOnShift && !Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) && !Keyboard.isKeyDown(Keyboard.KEY_RSHIFT)) return@handler
        if (onlyOnShift && onlyOnLeftHold && !Mouse.isButtonDown(0)) return@handler

        val delay = 1000 / nextInt(cps.first.coerceAtLeast(1), cps.last.coerceAtLeast(1))
        if (!clickTimer.hasTimePassed(delay)) return@handler

        val slot = (gui as MixinGuiContainerAccessor).hoveredSlot ?: return@handler
        val player = mc.thePlayer ?: return@handler

        if (rightClick) {
            mc.playerController?.windowClick(player.openContainer.windowId, slot.slotNumber, 1, 0, player)
        } else {
            mc.playerController?.windowClick(player.openContainer.windowId, slot.slotNumber, 0, 1, player)
        }
        clickTimer.reset()
    }
}