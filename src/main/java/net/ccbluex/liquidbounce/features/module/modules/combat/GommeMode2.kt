/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.movement.Sprint
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.gui.inventory.GuiInventory
import net.minecraft.client.settings.KeyBinding
import net.minecraft.item.ItemSword
import net.minecraft.network.play.client.C0DPacketCloseWindow
import net.minecraft.network.play.client.C16PacketClientStatus
import net.minecraft.network.play.server.S2DPacketOpenWindow
import org.lwjgl.input.Keyboard
import kotlin.random.Random

@Suppress("ComplexCondition")
object GommeMode2 : Module("GommeMode2", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private val mode by choices("Mode", arrayOf("NewNew", "New", "Old"), "New")
    private val startDelay by float("StartDelay", 2000f, 0f..10000f)
    private val sameStack by boolean("SameStack", true)
    private val noStopMove by boolean("NoStopMove", true)
    private val debugMessage by boolean("DebugMessage", true)

    private val activationDelayTimer = MSTimer()
    private val windowListenTimer = MSTimer()

    private var activated = false
    private var lastHotbarSlot = -1
    private var lastHeldItemHash = 0
    private var lastWorldId = -1
    private var pendingWindowId = -1337

    override fun onEnable() {
        activated = false
        activationDelayTimer.reset()
    }

    override fun onDisable() {
        activated = false
        pendingWindowId = -1337
    }

    val onMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.PRE) return@handler
        val player = mc.thePlayer ?: return@handler
        val held = player.heldItem

        val stackChanged = held == null && lastHeldItemHash != 0 ||
            held != null && System.identityHashCode(held) != lastHeldItemHash

        if (activated && held != null && held.item is ItemSword &&
            (player.inventory.currentItem != lastHotbarSlot ||
                player.isBlocking ||
                (mc.theWorld?.hashCode() ?: 0) != lastWorldId ||
                (sameStack && stackChanged))
        ) {
            activated = false
            activationDelayTimer.reset()
        }

        if (mode != "NewNew" && held != null && held.item is ItemSword && !activated) {
            val waitMs = if (startDelay <= 0f) 0L else (startDelay + Random.nextLong(0, 201)).toLong()
            if (activationDelayTimer.hasTimePassed(waitMs.toInt()) && mc.currentScreen == null) {
                mc.playerController.sendUseItem(player, mc.theWorld, held)
                player.setItemInUse(null, 0)
                player.sendChatMessage("/language")
                activated = true
                windowListenTimer.reset()
                if (debugMessage) chat("§7[GommeMode2] §aactivated")
            }
        }

        if (mode == "NewNew" && held != null && held.item is ItemSword && !activated) {
            val waitMs = if (startDelay <= 0f) 0L else (startDelay + Random.nextLong(0, 201)).toLong()
            if (activationDelayTimer.hasTimePassed(waitMs.toInt()) && mc.currentScreen == null) {
                mc.playerController.sendUseItem(player, mc.theWorld, held)
                player.sendQueue.addToSendQueue(
                    C16PacketClientStatus(C16PacketClientStatus.EnumState.OPEN_INVENTORY_ACHIEVEMENT)
                )
                mc.displayGuiScreen(GuiInventory(player))
                player.closeScreen()
                activated = true
                windowListenTimer.reset()
                if (debugMessage) chat("§7[GommeMode2] §aactivated")
            }
        }

        lastHeldItemHash = held?.let { System.identityHashCode(it) } ?: 0
        lastHotbarSlot = player.inventory.currentItem
        lastWorldId = mc.theWorld?.hashCode() ?: -1
    }

    val onMovementInput = handler<MovementInputEvent> {
        if (mc.currentScreen != null || !noStopMove || mode != "New") return@handler
        val settings = mc.gameSettings
        KeyBinding.setKeyBindState(settings.keyBindForward.keyCode, Keyboard.isKeyDown(settings.keyBindForward.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindBack.keyCode, Keyboard.isKeyDown(settings.keyBindBack.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindRight.keyCode, Keyboard.isKeyDown(settings.keyBindRight.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindLeft.keyCode, Keyboard.isKeyDown(settings.keyBindLeft.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindSneak.keyCode, Keyboard.isKeyDown(settings.keyBindSneak.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindJump.keyCode, Keyboard.isKeyDown(settings.keyBindJump.keyCode))
        KeyBinding.setKeyBindState(settings.keyBindSprint.keyCode, Keyboard.isKeyDown(settings.keyBindSprint.keyCode))
        if (Sprint.handleEvents()) {
            KeyBinding.setKeyBindState(settings.keyBindSprint.keyCode, true)
        }
    }

    val onTick = handler<GameTickEvent> {
        if (mode != "New") return@handler
        closePendingWindow()
    }

    val onRender = handler<Render2DEvent> {
        if (mode != "New") return@handler
        closePendingWindow()
    }

    val onPacket = handler<PacketEvent> { event ->
        if (event.eventType != EventState.RECEIVE) return@handler
        val packet = event.packet
        if (packet is S2DPacketOpenWindow && !windowListenTimer.hasTimePassed(5000)) {
            if (packet.slotCount == 45) {
                pendingWindowId = packet.windowId
                if (mode == "Old") {
                    event.cancelEvent()
                    mc.thePlayer?.sendQueue?.addToSendQueue(C0DPacketCloseWindow(packet.windowId))
                }
            }
        }
    }

    private fun closePendingWindow() {
        val player = mc.thePlayer ?: return
        if (mode != "New" || pendingWindowId == -1337) return
        if (player.openContainer?.windowId != pendingWindowId) return
        mc.displayGuiScreen(null as GuiScreen?)
        player.sendQueue.addToSendQueue(C0DPacketCloseWindow(player.openContainer.windowId))
        pendingWindowId = -1337
    }
}