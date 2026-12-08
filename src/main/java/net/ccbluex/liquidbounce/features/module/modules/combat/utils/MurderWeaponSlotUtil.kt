/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.utils

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.item.ItemAxe
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemDye
import net.minecraft.item.ItemHoe
import net.minecraft.item.ItemPickaxe
import net.minecraft.item.ItemSpade
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.item.ItemTool

object MurderWeaponSlotUtil : MinecraftInstance {

    private val knownMurderItems = setOf(
        Items.golden_carrot, Items.carrot, Items.carrot_on_a_stick, Items.bone, Items.blaze_rod,
        Items.pumpkin_pie, Items.name_tag, Items.apple, Items.feather, Items.cookie, Items.shears,
        Items.stick, Items.quartz, Items.cooked_beef, Items.netherbrick, Items.cooked_chicken,
        Items.reeds, Items.flint, Items.bread, Items.dye, Items.leather, Items.book, Items.boat,
        Items.speckled_melon, Items.prismarine_shard, Items.iron_sword, Items.stone_sword,
        Items.diamond_sword, Items.wooden_sword, Items.golden_sword,
    )

    private val knownNonWeapons = setOf(Items.wooden_shovel, Items.golden_shovel)

    fun findMurderWeaponSlot(): Int {
        val player = mc.thePlayer ?: return -1
        val container = player.inventoryContainer ?: return -1

        for (slot in 36 until container.inventorySlots.size) {
            val stack = container.getSlot(slot).stack ?: continue
            if (isMurderWeapon(stack)) {
                return slot - 36
            }
        }
        return -1
    }

    private fun isMurderWeapon(stack: ItemStack): Boolean {
        val item = stack.item
        if (item in knownNonWeapons) return false
        if (item is ItemDye) return true
        if (item in knownMurderItems) return true
        if (item is ItemBow) return false
        return item is ItemSword || item is ItemPickaxe || item is ItemSpade ||
            item is ItemAxe || item is ItemHoe || item is ItemTool
    }
}
