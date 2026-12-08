/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.extensions.airTicks
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.minecraft.block.material.Material
import net.minecraft.item.ItemBlock
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.Vec3

/**
 * Keeps the player airborne by repeatedly jumping and placing blocks under the feet.
 */
object AirPlace : FlyMode("AirPlace") {
    private var targetYLevel = 0
    private var verticalStepDir = 0
    private var previousPitch: Float? = null

    override fun onEnable() {
        val player = mc.thePlayer ?: return
        targetYLevel = player.posY.toInt()
        verticalStepDir = 0
        previousPitch = null
    }

    override fun onDisable() {
        previousPitch?.let { pitch ->
            mc.thePlayer?.rotationPitch = pitch
        }
        previousPitch = null
        SilentHotbar.resetSlot(this)
        verticalStepDir = 0
    }

    override fun onMovementInput(event: MovementInputEvent) {
        val player = mc.thePlayer ?: return
        val input = event.originalInput

        if (player.airTicks == 1) {
            targetYLevel += verticalStepDir
        }

        verticalStepDir = 0
        if (input.jump) {
            verticalStepDir = 1
        } else if (input.sneak) {
            input.sneak = false
            verticalStepDir = -1
        }

        input.jump = true
    }

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (previousPitch == null) {
            previousPitch = player.rotationPitch
        }
        player.rotationPitch = 90f

        val slot = findBlockHotbarSlot()
        if (slot != -1) {
            SilentHotbar.selectSlotSilently(this, slot, ticksUntilReset = null, render = false)
        }

        if (player.posY - 0.5 < targetYLevel && !player.onGround && player.motionY < 0.0) {
            val x = player.posX + player.motionX * 2.0
            val z = player.posZ + player.motionZ * 2.0
            val pos = BlockPos(x, (targetYLevel - 1).toDouble(), z)
            val stack = player.heldItem
            val canPlace = stack != null && stack.item is ItemBlock &&
                mc.theWorld.getBlockState(pos).block.material == Material.air
            if (canPlace && mc.playerController.onPlayerRightClick(
                    player,
                    mc.theWorld,
                    stack,
                    pos,
                    EnumFacing.UP,
                    Vec3(x, pos.y.toDouble(), z)
                )
            ) {
                player.swingItem()
            }
        }
    }

    private fun findBlockHotbarSlot(): Int {
        val player = mc.thePlayer ?: return -1
        for (i in 0..8) {
            val stack = player.inventory.getStackInSlot(i) ?: continue
            if (stack.item is ItemBlock && stack.stackSize > 0) {
                return i
            }
        }
        return -1
    }
}
