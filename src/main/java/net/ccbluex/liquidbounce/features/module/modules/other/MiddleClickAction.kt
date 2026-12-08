/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.file.FileManager.friendsConfig
import net.ccbluex.liquidbounce.file.FileManager.saveConfig
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.extensions.sendUseItem
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.render.ColorUtils.stripColor
import net.ccbluex.liquidbounce.utils.rotation.RaycastUtils
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.init.Items
import org.lwjgl.input.Mouse

object MiddleClickAction : Module(
    "MiddleClick", Category.OTHER, Category.SubCategory.MISCELLANEOUS,
    subjective = true,
    gameDetecting = false,
    legacyNames = arrayOf("MiddleClickAction", "MidClick", "MCF", "MidClickModule")
) {

    private val mode by choices("Mode", arrayOf("FriendClicker", "Pearl"), "FriendClicker")
        .describe("What the middle mouse button does when clicked.")

    private val maxDistance by float("MaxDistance", 4.5f, 3f..10f) { mode == "FriendClicker" }
        .describe("Maximum reach for picking a friend target.")
    private val ignoreWalls by boolean("IgnoreWalls", true) { mode == "FriendClicker" }
        .describe("Raytrace directly to players instead of requiring a line-of-sight crosshair hit.")
    private val reverseFriends by boolean("ReverseFriends", false) { mode == "FriendClicker" }
        .describe("Invert the friends list when deciding whether someone is a friend.")

    private val slotResetDelay by int("SlotResetDelay", 1, 0..10) { mode == "Pearl" }
        .describe("Ticks before resetting the silent pearl slot.")

    private var wasDown = false
    private var pearlPressed = false

    val onRender = handler<Render2DEvent> {
        if (mode != "FriendClicker") {
            wasDown = false
            return@handler
        }

        if (mc.currentScreen != null) {
            wasDown = false
            return@handler
        }

        if (!wasDown && Mouse.isButtonDown(2)) {
            val entity = resolveFriendTarget()

            if (entity is EntityPlayer) {
                val playerName = stripColor(entity.name)
                val listedAsFriend = friendsConfig.isFriend(playerName)
                val treatedAsFriend = listedAsFriend xor reverseFriends

                if (!treatedAsFriend) {
                    friendsConfig.addFriend(playerName)
                    saveConfig(friendsConfig)
                    chat("§a§l$playerName §7was added to your friends.")
                } else {
                    friendsConfig.removeFriend(playerName)
                    saveConfig(friendsConfig)
                    chat("§a§l$playerName §7was removed from your friends.")
                }
            } else {
                chat("§c§lError: §7You need to select a player.")
            }
        }

        wasDown = Mouse.isButtonDown(2)
    }

    val onUpdate = handler<UpdateEvent> {
        if (mode != "Pearl") {
            pearlPressed = false
            return@handler
        }

        if (mc.currentScreen != null) {
            pearlPressed = false
            return@handler
        }

        val slot = InventoryUtils.findItem(36, 44, Items.ender_pearl)

        if (slot == null) {
            pearlPressed = false
            return@handler
        }

        val pickup = mc.gameSettings.keyBindPickBlock.isKeyDown

        if (pickup) {
            SilentHotbar.selectSlotSilently(this, slot, slotResetDelay)
            pearlPressed = true
        } else if (pearlPressed) {
            val stack = mc.thePlayer?.inventory?.getStackInSlot(slot)

            if (stack != null) {
                mc.thePlayer.sendUseItem(stack)
            }

            SilentHotbar.resetSlot(this)
            pearlPressed = false
        }
    }

    override fun onDisable() {
        SilentHotbar.resetSlot(this)
        wasDown = false
        pearlPressed = false
    }

    private fun resolveFriendTarget(): Entity? {
        if (!ignoreWalls) {
            return mc.objectMouseOver?.entityHit
        }

        return RaycastUtils.raycastEntity(maxDistance.toDouble()) { entity ->
            entity is EntityPlayer && entity != mc.thePlayer
        }
    }
}
