/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.AutoArmor
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils.serverOpenInventory
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.inventory.GuiInventory
import net.minecraft.network.play.client.C16PacketClientStatus
import kotlin.random.Random

object ReverseAutoArmor : Module("ReverseAutoArmor", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val startDelay by int("StartDelay", 200, 0..400)
        .describe("Delay after opening inventory before unequipping starts.")
    private val delay by intRange("Delay", 70..120, 0..400)
        .describe("Random delay between unequip actions.")
    private val drop by boolean("Drop", false)
        .describe("Drop equipped armor instead of moving it into the inventory.")
    private val bot by boolean("Bot", false)
        .describe("Automatically open inventory shortly after joining to unequip armor.")

    private val actionTimer = MSTimer()
    private val inventoryOpenTimer = MSTimer()
    private var nextActionDelay = 0L
    private var openedByBot = false

    override fun onEnable() {
        nextActionDelay = Random.nextInt(delay.first, delay.last + 1).toLong()
        actionTimer.reset()
        inventoryOpenTimer.reset()
        openedByBot = false
    }

    override fun onDisable() {
        if (openedByBot && mc.currentScreen is GuiInventory) {
            mc.displayGuiScreen(null)
        }
        openedByBot = false
    }

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (AutoArmor.handleEvents()) return@handler

        val screen = mc.currentScreen
        if (screen is GuiInventory) {
            if (!inventoryOpenTimer.hasTimePassed(startDelay)) return@handler

            var wearingArmor = false
            for (slot in 5..8) {
                val stack = player.inventoryContainer.getSlot(slot).stack ?: continue
                wearingArmor = true
                if (!actionTimer.hasTimePassed(nextActionDelay)) return@handler

                nextActionDelay = Random.nextInt(delay.first, delay.last + 1).toLong()
                if (drop) {
                    mc.playerController.windowClick(player.inventoryContainer.windowId, slot, 1, 4, player)
                } else {
                    mc.playerController.windowClick(player.inventoryContainer.windowId, slot, 0, 1, player)
                }
                actionTimer.reset()
                if (nextActionDelay != 0L) return@handler
            }

            if (bot && !wearingArmor && openedByBot) {
                mc.displayGuiScreen(null)
                openedByBot = false
            }
        } else {
            inventoryOpenTimer.reset()
            if (openedByBot) {
                openedByBot = false
            }
        }

        if (bot && player.ticksExisted == 10 && mc.currentScreen == null) {
            val hasArmor = (5..8).any { player.inventoryContainer.getSlot(it).stack != null }
            if (hasArmor) {
                sendPacket(C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT))
                serverOpenInventory = true
                mc.displayGuiScreen(GuiInventory(player))
                openedByBot = true
            }
        }
    }
}
