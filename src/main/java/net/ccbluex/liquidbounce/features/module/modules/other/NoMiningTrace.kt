/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.item.ItemPickaxe
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword

object NoMiningTrace : Module("NoMiningTrace", Category.OTHER, Category.SubCategory.MISCELLANEOUS) {

    private val onlyPickaxes by boolean("OnlyPickaxesWhenLeftClicking", false)
    private val alwaysAfterBreak by boolean("AlwaysAfterBlockBreakStarted", true)

    fun shouldIgnoreEntities(): Boolean {
        if (!handleEvents()) return false
        val player = mc.thePlayer ?: return false
        val stack = player.heldItem
        if (onlyPickaxes && stack?.item !is ItemPickaxe) return false
        if (stack?.item is ItemSword) return false
        if (alwaysAfterBreak && mc.playerController?.isHittingBlock == true) return true
        return !onlyPickaxes || stack?.item is ItemPickaxe
    }

    fun shouldSkipHeldStack(stack: ItemStack?): Boolean = stack?.item is ItemSword
}