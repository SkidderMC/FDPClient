@file:Suppress("LoopWithTooManyJumpStatements")

/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.ScreenEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.client.settings.KeyBinding
import net.minecraft.network.play.server.S07PacketRespawn
import org.lwjgl.input.Keyboard

object SaveMoveKeys : Module("SaveMoveKeys", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val loadDelay by intRange("LoadDelay", 1..3, 0..5)
        .describe("Random ticks to wait after closing a GUI before restoring held movement keys.")

    private data class SavedKeyState(val pressTime: Int, val pressed: Boolean)

    private val savedStates = HashMap<KeyBinding, SavedKeyState>()
    private var ticksSinceGuiClose = 0
    private var restoreAfterTick = -1

    private val movementBindings: Array<KeyBinding>
        get() = with(mc.gameSettings) {
            arrayOf(keyBindForward, keyBindBack, keyBindLeft, keyBindRight, keyBindJump)
        }

    override fun onDisable() {
        savedStates.clear()
        ticksSinceGuiClose = 0
        restoreAfterTick = -1
    }

    val onScreen = handler<ScreenEvent> { event ->
        if (event.guiScreen != null) {
            saveMovementKeys()
            ticksSinceGuiClose = 0
            restoreAfterTick = -1
            return@handler
        }

        if (savedStates.isEmpty()) {
            return@handler
        }

        ticksSinceGuiClose = 0
        restoreAfterTick = loadDelay.random()
    }

    val onTick = handler<GameTickEvent> {
        if (mc.currentScreen != null || savedStates.isEmpty()) {
            return@handler
        }

        if (restoreAfterTick < 0) {
            return@handler
        }

        if (ticksSinceGuiClose < restoreAfterTick) {
            ticksSinceGuiClose++
            return@handler
        }

        restoreMovementKeys()
        restoreAfterTick = -1
        ticksSinceGuiClose = 0
    }

    val onPacket = handler<PacketEvent> {
        if (it.packet is S07PacketRespawn) {
            savedStates.clear()
            restoreAfterTick = -1
        }
    }

    private fun saveMovementKeys() {
        savedStates.clear()
        for (binding in movementBindings) {
            savedStates[binding] = SavedKeyState(binding.pressTime, binding.pressed)
        }
    }

    private fun restoreMovementKeys() {
        for (binding in movementBindings) {
            val saved = savedStates[binding] ?: continue
            if (!Keyboard.isKeyDown(binding.keyCode)) {
                continue
            }
            binding.pressed = saved.pressed
            binding.pressTime = saved.pressTime
        }
    }
}