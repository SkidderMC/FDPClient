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
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import org.lwjgl.input.Keyboard

object Booster : Module("Booster", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val boostTicks by int("BoostTicks", 2, 0..20)
    private val delay by int("Delay", 2000, 0..10000, "ms")
    private val boostKey by int("BoostKey", Keyboard.KEY_NONE, Keyboard.KEY_NONE..Keyboard.KEY_RMENU)
        .describe("Hold this key to apply a short timer boost.")

    private val cooldownTimer = MSTimer()
    private var remainingBoostTicks = 0

    override fun onDisable() {
        remainingBoostTicks = 0
        if (mc.timer != null) mc.timer.timerSpeed = 1f
    }

    val onUpdate = handler<UpdateEvent> {
        if (boostKey != Keyboard.KEY_NONE && Keyboard.isKeyDown(boostKey) && cooldownTimer.hasTimePassed(delay)) {
            remainingBoostTicks = boostTicks
            cooldownTimer.reset()
        }

        if (remainingBoostTicks > 0) {
            mc.timer.timerSpeed = 2f
            remainingBoostTicks--
        } else if (mc.timer.timerSpeed > 1f && !Timer.handleEvents()) {
            mc.timer.timerSpeed = 1f
        }
    }
}