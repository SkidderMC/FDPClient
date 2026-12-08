/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.RotationUpdateEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.KillAura
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationPriority
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.minecraft.init.Items
import net.minecraft.potion.Potion
import net.minecraft.util.MovingObjectPosition

object AutoExtinguish : Module("AutoExtinguish", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)
        .describe("Switch to the water bucket silently on the server.")
    private val notWhileKillAura by boolean("NotWhileKillAura", false)
        .describe("Pause while KillAura has an active target.")
    private val options = RotationSettings(this)
        .withoutKeepRotation()
        .withRequestPriority(RotationPriority.NORMAL)

    private var placedWater = false
    private var ticksSincePlace = 0

    override fun onDisable() {
        placedWater = false
        ticksSincePlace = 0
        SilentHotbar.resetSlot(this)
    }

    val onWorld = handler<WorldEvent> {
        placedWater = false
        ticksSincePlace = 0
        SilentHotbar.resetSlot(this)
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        if (!canOperate()) return@handler
        if (!needsExtinguish() && !placedWater) return@handler

        val player = mc.thePlayer ?: return@handler
        val yaw = player.rotationYaw + if (placedWater) 0f else ((Math.random() * 4.0) - 2.0).toFloat()
        setTargetRotation(Rotation(yaw, 90f), options = options)
    }

    val onGameTick = handler<GameTickEvent> {
        if (!canOperate()) {
            SilentHotbar.resetSlot(this)
            return@handler
        }

        val player = mc.thePlayer ?: return@handler
        ticksSincePlace++

        if (!needsExtinguish() && !placedWater) {
            SilentHotbar.resetSlot(this)
            return@handler
        }

        val wanted = if (placedWater) Items.bucket else Items.water_bucket
        val slot = InventoryUtils.findItem(36, 44, wanted) ?: run {
            if (placedWater && ticksSincePlace > 10) {
                placedWater = false
            }
            SilentHotbar.resetSlot(this)
            return@handler
        }

        SilentHotbar.selectSlotSilently(this, slot, render = !silentSlotSwitching)

        val mouseOver = mc.objectMouseOver
        if (mouseOver?.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return@handler
        val pitch = currentRotation?.pitch ?: player.rotationPitch
        if (pitch < 88f && !placedWater) return@handler

        if (!placedWater && needsExtinguish()) {
            mc.rightClickMouse()
            placedWater = true
            ticksSincePlace = 0
            return@handler
        }

        if (placedWater && ticksSincePlace > 1 && !needsExtinguish()) {
            mc.rightClickMouse()
            placedWater = false
            ticksSincePlace = 0
            SilentHotbar.resetSlot(this)
        }
    }

    private fun canOperate(): Boolean {
        if (mc.currentScreen != null) return false
        if (!notWhileKillAura) return true
        return !(KillAura.handleEvents() && KillAura.target != null)
    }

    private fun needsExtinguish(): Boolean {
        val player = mc.thePlayer ?: return false
        return player.isBurning && !player.isPotionActive(Potion.fireResistance)
    }
}
