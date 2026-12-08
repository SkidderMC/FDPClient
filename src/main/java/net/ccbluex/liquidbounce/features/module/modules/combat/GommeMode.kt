/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.inventory.attackDamage
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.item.ItemSword

object GommeMode : Module("GommeMode", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)
        .describe("Switch to the best sword without changing the visible hotbar slot.")

    private var lastAttackedEntity: Entity? = null

    override fun onDisable() {
        lastAttackedEntity = null
    }

    val onAttack = handler<AttackEvent> { event ->
        lastAttackedEntity = event.targetEntity
    }

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        val target = lastAttackedEntity as? EntityLivingBase ?: return@handler

        if (target.hurtTime < 6) {
            lastAttackedEntity = null
            return@handler
        }

        val held = player.heldItem
        if (held != null && held.item !is ItemSword && player.isUsingItem) return@handler
        if (mc.playerController.isHittingBlock) return@handler

        val bestSlot = (0..8).maxByOrNull { slot ->
            player.inventory.getStackInSlot(slot)?.takeIf { it.item is ItemSword }?.attackDamage ?: -1.0
        } ?: return@handler

        if (player.inventory.getStackInSlot(bestSlot)?.item !is ItemSword) return@handler
        if (bestSlot == player.inventory.currentItem) return@handler

        if (silentSlotSwitching) {
            SilentHotbar.selectSlotSilently(this, bestSlot, immediate = true)
        } else {
            player.inventory.currentItem = bestSlot
        }
    }
}