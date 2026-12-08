/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.ui.client.clickgui.ClickGui
import net.minecraft.client.gui.GuiChat
import net.minecraft.client.gui.inventory.GuiChest
import net.minecraft.client.gui.inventory.GuiInventory
import net.minecraft.network.play.server.S2EPacketCloseWindow

object NoScreenClosing : Module("NoScreenClosing", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val inventory by boolean("Inventory", true)
        .describe("Ignore close-window packets while the player inventory is open.")
    private val chest by boolean("Chest", true)
        .describe("Ignore close-window packets while a chest GUI is open.")
    private val chat by boolean("Chat", true)
        .describe("Ignore close-window packets while chat is open.")
    private val clickGui by boolean("ClickGUI", true)
        .describe("Ignore close-window packets while the ClickGUI is open.")
    private val others by boolean("Others", false)
        .describe("Ignore close-window packets for any other open screen.")

    val onPacket = handler<PacketEvent> { event ->
        if (event.packet !is S2EPacketCloseWindow) return@handler

        val screen = mc.currentScreen ?: return@handler
        val protected = when (screen) {
            is GuiInventory -> inventory
            is GuiChest -> chest
            is GuiChat -> chat
            is ClickGui -> clickGui
            else -> others
        }

        if (protected) {
            event.cancelEvent()
        }
    }
}
