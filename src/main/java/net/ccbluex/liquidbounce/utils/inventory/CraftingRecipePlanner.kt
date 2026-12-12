/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.inventory

/** Metadata 32767 is a wildcard only on the ingredient side. */
data class CraftItem(val id: Int, val meta: Int) {
    fun accepts(item: CraftItem) = id == item.id && (meta == 32767 || meta == item.meta)
}

data class CraftStack(val item: CraftItem, val count: Int, val limit: Int = 64)
data class CraftRecipe(val output: CraftStack, val grid: Map<Int, List<CraftItem>>)
data class CraftTransfer(val from: Int, val cell: Int, val expected: CraftStack)
data class CraftStep(val transfers: List<CraftTransfer>, val result: CraftStack, val destination: Int)

/** Only includes slots available to the planner. Missing keys represent reserved slots. */
class SimulatedCraftingInventory(private val slots: MutableMap<Int, CraftStack?>) {
    fun copy() = SimulatedCraftingInventory(LinkedHashMap(slots))

    fun find(options: List<CraftItem>) = slots.entries.firstOrNull { (_, stack) ->
        stack != null && options.any { it.accepts(stack.item) }
    }?.key

    fun take(index: Int, cell: Int): CraftTransfer {
        val stack = checkNotNull(slots[index])
        slots[index] = if (stack.count == 1) null else stack.copy(count = stack.count - 1)
        return CraftTransfer(index, cell, stack)
    }

    fun store(out: CraftStack): Int? {
        if (out.count !in 1..out.limit) return null
        val index = slots.entries.firstOrNull { (_, s) ->
            s != null && s.item == out.item && s.count + out.count <= s.limit
        }?.key ?: slots.entries.firstOrNull { it.value == null }?.key ?: return null
        slots[index] = out.copy(count = out.count + (slots[index]?.count ?: 0))
        return index
    }
}

/**
 * Search immutable branches, then replay the final order against real slot numbers.
 * A parent cannot reserve slots while a subrecipe occupies the workbench.
 */
class CraftingRecipePlanner(recipes: List<CraftRecipe>) {
    private val byOutput = recipes.groupBy { it.output.item.id }

    fun plan(target: CraftItem, initial: SimulatedCraftingInventory, recursive: Boolean = true): List<CraftStep>? {
        val search = Search(recursive)
        search.build(listOf(target), initial, emptySet()) ?: return null
        val actual = initial.copy()
        return search.work.map { recipe ->
            val inputs = recipe.grid.map { (cell, choices) ->
                actual.take(actual.find(choices) ?: return null, cell)
            }
            val destination = actual.store(recipe.output) ?: return null
            CraftStep(inputs, recipe.output, destination)
        }
    }

    private inner class Search(private val recursive: Boolean) {
        private var budget = 4096
        val work = mutableListOf<CraftRecipe>()

        fun build(options: List<CraftItem>, before: SimulatedCraftingInventory, path: Set<Int>): SimulatedCraftingInventory? {
            if (path.size >= 10 || work.size >= 64 || --budget < 0) return null
            val candidates = options.map { it.id }.distinct().filterNot { it in path }
                .flatMap { byOutput[it].orEmpty() }
            for (recipe in candidates) {
                if (--budget < 0) return null
                if (recipe.grid.isEmpty() || options.none { it.accepts(recipe.output.item) }) continue
                val checkpoint = work.size
                val result = tryRecipe(recipe, before.copy(), path + recipe.output.item.id)
                if (result != null) return result
                work.subList(checkpoint, work.size).clear()
            }
            return null
        }

        private fun tryRecipe(recipe: CraftRecipe, inventory: SimulatedCraftingInventory,
                              path: Set<Int>): SimulatedCraftingInventory? {
            var branch = inventory
            for ((cell, choices) in recipe.grid) {
                if (branch.find(choices) == null && recursive) {
                    branch = build(choices, branch, path) ?: return null
                }
                val source = branch.find(choices) ?: return null
                branch.take(source, cell)
            }
            if (work.size >= 64 || branch.store(recipe.output) == null) return null
            work += recipe
            return branch
        }
    }
}
