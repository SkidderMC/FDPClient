/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.inventory.*
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.inventory.GuiCrafting
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.inventory.Container
import net.minecraft.inventory.ContainerWorkbench
import net.minecraft.inventory.InventoryCrafting
import net.minecraft.item.Item
import net.minecraft.item.ItemStack
import net.minecraft.item.crafting.CraftingManager
import net.minecraft.item.crafting.IRecipe
import net.minecraft.item.crafting.ShapedRecipes
import net.minecraft.item.crafting.ShapelessRecipes

object AutoCrafter : Module("AutoCrafter", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST, gameDetecting = false) {
    private val target by text("Target", "minecraft:stick").describe("Item ID to craft in an empty workbench.")
    private val delay by int("Delay", 250, 0..2000).describe("Milliseconds between recipes.")
    private val craftAll by boolean("CraftAll", true).describe("Repeat until materials run out. Disable to craft one batch.")
    private val recursive by boolean("Recursive", true).describe("Craft missing ingredients before the final recipe.")
    private val timer = MSTimer()
    private var planner: CraftingRecipePlanner? = null

    override fun onDisable() {
        planner = null
    }

    private fun ItemStack.key() = CraftItem(Item.getIdFromItem(item), metadata)
    private fun ItemStack.stock() = CraftStack(key(), stackSize, maxStackSize)
    private fun ItemStack.usable() = !hasTagCompound() && item.containerItem == null && stackSize > 0

    private fun oreInput(recipe: IRecipe): Pair<Int, List<*>>? {
        // Resolve Forge-only types lazily so vanilla registries still work on Lunar.
        val type = recipe.javaClass
        if (type.name !in setOf("net.minecraftforge.oredict.ShapedOreRecipe", "net.minecraftforge.oredict.ShapelessOreRecipe")) return null
        return when (val input = type.getMethod("getInput").invoke(recipe)) {
            is List<*> -> 3 to input
            is Array<*> -> type.getDeclaredField("width").apply { isAccessible = true }.getInt(recipe) to input.asList()
            else -> null
        }
    }

    private fun recipe(recipe: IRecipe): CraftRecipe? {
        val result = recipe.recipeOutput?.takeIf { it.usable() } ?: return null
        val width: Int
        val inputs: List<*>
        when (recipe) {
            is ShapedRecipes -> {
                width = recipe.recipeWidth
                inputs = recipe.recipeItems.asList()
            }
            is ShapelessRecipes -> {
                width = 3
                inputs = recipe.recipeItems
            }
            else -> {
                val ore = oreInput(recipe) ?: return null
                width = ore.first
                inputs = ore.second
            }
        }
        if (width !in 1..3 || inputs.size > 3 * width) return null
        val cells = linkedMapOf<Int, List<CraftItem>>()
        inputs.forEachIndexed { index, ingredient ->
            if (ingredient == null) return@forEachIndexed
            val alternatives = if (ingredient is List<*>) ingredient else listOf(ingredient)
            val keys = alternatives.filterIsInstance<ItemStack>().filter { it.usable() }.map { it.key() }
            if (keys.isEmpty()) return null
            cells[1 + index / width * 3 + index % width] = keys
        }
        return CraftRecipe(result.stock(), cells)
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen !is GuiCrafting || !timer.hasTimePassed(delay.toLong())) return@handler
        val table = player.openContainer as? ContainerWorkbench ?: return@handler
        if (player.inventory.itemStack != null || (0..9).any { table.getSlot(it).hasStack }) return@handler
        val item = Item.getByNameOrId(target) ?: return@handler
        timer.reset()
        val engine = planner ?: CraftingRecipePlanner(
            CraftingManager.getInstance().recipeList.mapNotNull { runCatching { recipe(it) }.getOrNull() }
        ).also { planner = it }
        val slots = linkedMapOf<Int, CraftStack?>()
        for (index in 10 until table.inventorySlots.size) {
            val stack = table.getSlot(index).stack
            if (stack == null || stack.usable()) slots[index] = stack?.stock()
        }
        val plan = engine.plan(CraftItem(Item.getIdFromItem(item), 32767), SimulatedCraftingInventory(slots), recursive)
            ?: return@handler

        // Check the actual vanilla/Forge recipe order, including ambiguous and dynamic recipes, before picking up anything.
        for (step in plan) {
            val grid = InventoryCrafting(object : Container() {
                override fun canInteractWith(player: EntityPlayer) = false
            }, 3, 3)
            for (move in step.transfers) {
                val part = move.expected.item
                grid.setInventorySlotContents(move.cell - 1, ItemStack(Item.getItemById(part.id), 1, part.meta))
            }
            val result = CraftingManager.getInstance().findMatchingRecipe(grid, player.worldObj) ?: return@handler
            if (!result.usable() || result.stock() != step.result) return@handler
        }

        // Replan after every batch so a changed window, slot or recipe can never invalidate a queued click.
        val next = plan.first()
        fun click(slot: Int, button: Int = 0) {
            if (player.openContainer === table) mc.playerController.windowClick(table.windowId, slot, button, 0, player)
        }
        for (move in next.transfers) {
            if (player.inventory.itemStack != null || table.getSlot(move.from).stack?.stock() != move.expected) return@handler
            click(move.from)
            if (player.inventory.itemStack?.stock() != move.expected) return@handler
            click(move.cell, 1)
            if (player.inventory.itemStack != null) click(move.from)
        }
        if (player.inventory.itemStack != null || table.getSlot(0).stack?.stock() != next.result) return@handler
        click(0)
        if (player.inventory.itemStack?.stock() == next.result) click(next.destination)
        if (!craftAll && plan.size == 1) state = false
    }
}
