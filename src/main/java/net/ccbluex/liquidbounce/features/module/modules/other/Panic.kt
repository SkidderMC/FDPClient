/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.FDPClient.moduleManager
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.chat

/**
 * One-shot hotkey that disables enabled modules immediately.
 */
object Panic : Module(
    "Panic",
    Category.OTHER,
    Category.SubCategory.MISCELLANEOUS,
    canBeEnabled = false,
    gameDetecting = false,
) {

    private val mode by choices("Mode", arrayOf("All", "NonVisual", "Custom"), "All")
        .describe("Which module groups to disable.")

    private val combat by boolean("Combat", true) { mode == "Custom" }
        .describe("Disable Combat modules.")
    private val player by boolean("Player", true) { mode == "Custom" }
        .describe("Disable Player modules.")
    private val movement by boolean("Movement", true) { mode == "Custom" }
        .describe("Disable Movement modules.")
    private val visual by boolean("Visual", true) { mode == "Custom" }
        .describe("Disable Visual modules.")
    private val client by boolean("Client", false) { mode == "Custom" }
        .describe("Disable Client modules.")
    private val other by boolean("Other", true) { mode == "Custom" }
        .describe("Disable Other modules.")
    private val exploit by boolean("Exploit", true) { mode == "Custom" }
        .describe("Disable Exploit modules.")

    private val notify by boolean("Notify", true)
        .describe("Send a chat message after modules are disabled.")

    init {
        group("Categories", "Combat", "Player", "Movement", "Visual", "Client", "Other", "Exploit")
    }

    override fun onEnable() {
        val enabled = moduleManager.filter { it.state }
        val targets = when (mode) {
            "NonVisual" -> enabled.filter { it.category != Category.VISUAL }
            "Custom" -> enabled.filter { it.category in selectedCategories() }
            else -> enabled
        }

        targets.forEach { it.state = false }

        if (notify) {
            val scope = when (mode) {
                "NonVisual" -> "all non-visual"
                "Custom" -> "selected"
                else -> "all"
            }
            chat("Disabled $scope modules.")
        }
    }

    private fun selectedCategories(): Set<Category> = buildSet {
        if (combat) add(Category.COMBAT)
        if (player) add(Category.PLAYER)
        if (movement) add(Category.MOVEMENT)
        if (visual) add(Category.VISUAL)
        if (client) add(Category.CLIENT)
        if (other) add(Category.OTHER)
        if (exploit) add(Category.EXPLOIT)
    }
}
