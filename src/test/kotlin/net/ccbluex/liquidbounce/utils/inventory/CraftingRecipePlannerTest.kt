/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.inventory

import org.junit.Assert.*
import org.junit.Test

class CraftingRecipePlannerTest {
    private val log = CraftItem(1, 0)
    private val board = CraftItem(2, 0)
    private val stick = CraftItem(3, 0)
    private val plankRecipe = CraftRecipe(CraftStack(board, 4), mapOf(1 to listOf(log)))
    private val stickRecipe = CraftRecipe(CraftStack(stick, 4), mapOf(1 to listOf(board), 4 to listOf(board)))
    private val planner = CraftingRecipePlanner(listOf(stickRecipe, plankRecipe))

    private fun stock(vararg contents: CraftStack?) = SimulatedCraftingInventory(
        contents.mapIndexed { index, stack -> index + 10 to stack }.toMap().toMutableMap()
    )

    @Test fun recursivePlanReservesAnOutputSlotAndReturnsLeftovers() {
        val input = stock(CraftStack(log, 1), null)
        val steps = planner.plan(stick, input)!!
        assertEquals(listOf(board, stick), steps.map { it.result.item })
        assertEquals(listOf(10, 11), steps.map { it.destination })
        assertEquals(listOf(4, 3), steps.last().transfers.map { it.expected.count })
        assertEquals(listOf(1, 4), steps.last().transfers.map { it.cell })
        assertEquals(10, input.find(listOf(log)))
    }

    @Test fun directModeDoesNotCraftIntermediateItems() {
        assertNull(planner.plan(stick, stock(CraftStack(log, 1), null), false))
        assertEquals(1, planner.plan(stick, stock(CraftStack(board, 2)), false)!!.size)
    }

    @Test fun missingMaterialsAndFullInventoryDoNotGeneratePartialClicks() {
        assertNull(planner.plan(stick, stock(CraftStack(board, 1), null)))
        assertNull(planner.plan(stick, stock(CraftStack(log, 1))))
        assertNull(planner.plan(stick, stock(CraftStack(board, 4), CraftStack(stick, 62))))
        assertEquals(11, planner.plan(stick, stock(CraftStack(board, 4), CraftStack(stick, 60)))!!.single().destination)
    }

    @Test fun cyclicRecipesBacktrackToAValidVariant() {
        val cyclic = CraftRecipe(CraftStack(log, 1), mapOf(1 to listOf(stick)))
        val plans = CraftingRecipePlanner(listOf(cyclic, stickRecipe, plankRecipe))
        assertNull(plans.plan(stick, stock(null, null)))
        val alternate = CraftRecipe(CraftStack(stick, 2), mapOf(1 to listOf(CraftItem(9, 32767))))
        val fallback = CraftingRecipePlanner(listOf(stickRecipe, alternate))
        assertEquals(2, fallback.plan(stick, stock(CraftStack(CraftItem(9, 5), 1)))!!.single().result.count)
    }

    @Test fun verifiesParentReservationsAgainstRealSlotOrder() {
        val tool = CraftItem(4, 0)
        val recipe = CraftRecipe(CraftStack(tool, 1), mapOf(1 to listOf(board), 2 to listOf(stick)))
        val plans = CraftingRecipePlanner(listOf(recipe, stickRecipe, plankRecipe))
        val steps = plans.plan(tool, stock(CraftStack(board, 1), CraftStack(log, 1), null))!!
        assertEquals(3, steps.size)
        assertEquals(3, steps.last().transfers.first().expected.count)
    }
}
