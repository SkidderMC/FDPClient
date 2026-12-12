/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.utils

import com.google.gson.JsonPrimitive
import net.ccbluex.liquidbounce.config.BoolValue
import net.ccbluex.liquidbounce.config.Configurable
import org.junit.Assert.assertEquals
import org.junit.Test

class HumanizedResetModesTest {

    private fun HumanizedResetModes.toggle(mode: String) =
        (findDeep("${mode}Settings") as Configurable).findDeep("Enabled") as BoolValue

    private fun HumanizedResetModes.leafCount() = values.sumOf { (it as Configurable).values.size }

    @Test
    fun `pick follows the enabled modes without growing the settings tree`() {
        val modes = HumanizedResetModes()
        val leaves = modes.leafCount()

        assertEquals(HumanizedResetMode.Legit, modes.pick())

        modes.toggle("Legit").fromJson(JsonPrimitive(false))
        modes.toggle("Packet").fromJson(JsonPrimitive(true))
        repeat(20) { assertEquals(HumanizedResetMode.Packet, modes.pick()) }

        assertEquals(leaves, modes.leafCount())
    }
}
