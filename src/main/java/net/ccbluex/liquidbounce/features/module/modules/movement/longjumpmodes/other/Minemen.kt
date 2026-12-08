/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.other

import net.ccbluex.liquidbounce.features.module.modules.movement.LongJump
import net.ccbluex.liquidbounce.features.module.modules.movement.longjumpmodes.LongJumpMode
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.minecraft.item.ItemBow

// Ported for FDPClient (community port)
object Minemen : LongJumpMode("Minemen") {
    private var chargingBow = true
    private var chargeTicks = 0
    private var bowSlot = -1

    override fun onEnable() {
        chargingBow = true
        chargeTicks = 0
        bowSlot = -1
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return

        if (chargingBow) {
            bowSlot = findBowHotbarSlot()
            if (bowSlot >= 0) {
                SilentHotbar.selectSlotSilently(LongJump, bowSlot, immediate = true)
            }
            chargeTicks++
            mc.gameSettings.keyBindUseItem.pressed = chargeTicks < 4
            if (chargeTicks >= 4) {
                chargingBow = false
                mc.gameSettings.keyBindUseItem.pressed = false
            }
            player.rotationPitch = -90f
            player.movementInput.moveForward = 0f
            player.movementInput.moveStrafe = 0f
            return
        }

        chargeTicks++
        if (chargeTicks > 14) {
            player.movementInput.moveForward = 1f
        } else {
            player.movementInput.moveForward = 0f
            player.movementInput.moveStrafe = 0f
        }

        if (player.hurtTime != 0) {
            if (player.onGround) {
                player.motionY = 0.42
            }
            if (player.hurtTime == 8) {
                speed = 6f
            }
            if (player.hurtTime == 1) {
                onAttemptDisable()
            }
        }
    }

    private fun findBowHotbarSlot(): Int {
        val player = mc.thePlayer ?: return -1
        for (i in 0 until 9) {
            val stack = player.inventory.getStackInSlot(i)
            if (stack != null && stack.item is ItemBow) {
                return i
            }
        }
        return -1
    }
}