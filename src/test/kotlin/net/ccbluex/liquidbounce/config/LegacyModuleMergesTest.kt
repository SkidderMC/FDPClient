/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.config

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LegacyModuleMergesTest {

    private fun parse(text: String): JsonObject = JsonParser().parse(text).asJsonObject

    @Test
    fun `an aim assist profile becomes the aimbot assist mode`() {
        val modules = parse(
            """{"AimAssist":{"State":true,"KeyBind":19,"BindAction":"Toggle"},"Aimbot":{"State":false,"KeyBind":0}}"""
        )
        LegacyModuleMerges.migrateModules(modules)

        assertFalse(modules.has("AimAssist"))
        assertTrue(modules.getAsJsonObject("Aimbot").get("State").asBoolean)
        assertEquals(19, modules.getAsJsonObject("Aimbot").get("KeyBind").asInt)

        val values = parse(
            """{"AimAssist":{"Hide":false,"Range":{"Range":6.5,"HorizontalFOV":40.0,"VerticalFOV":30.0},""" +
                """"Movement":{"HorizontalStrength":0.5,"VerticalStrength":0.2},""" +
                """"General":{"OnlyWhileClicking":false,"ThroughWalls":true}},""" +
                """"Aimbot":{"Aim":{"Range":4.4,"OnClick":true}}}"""
        )
        LegacyModuleMerges.migrateValues(values)

        val aimbot = values.getAsJsonObject("Aimbot")
        val assist = aimbot.getAsJsonObject("Assist")
        assertFalse(values.has("AimAssist"))
        assertEquals("Assist", aimbot.get("Mode").asString)
        assertEquals(6.5, aimbot.getAsJsonObject("Aim").get("Range").asDouble, 0.0)
        assertFalse(aimbot.getAsJsonObject("Aim").get("OnClick").asBoolean)
        assertEquals(40.0, assist.get("HorizontalFOV").asDouble, 0.0)
        assertEquals(0.2, assist.get("VerticalStrength").asDouble, 0.0)
        assertTrue(assist.get("ThroughWalls").asBoolean)
    }

    @Test
    fun `a used super knockback keeps its own mode state and bind`() {
        val modules = parse(
            """{"MoreKB":{"State":true,"KeyBind":20},"SuperKnockback":{"State":false,"KeyBind":33}}"""
        )
        LegacyModuleMerges.migrateModules(modules)

        assertFalse(modules.has("MoreKB"))
        assertEquals(33, modules.getAsJsonObject("SuperKnockback").get("KeyBind").asInt)
        assertFalse(modules.getAsJsonObject("SuperKnockback").get("State").asBoolean)

        val values = parse(
            """{"MoreKB":{"FOV":90.0,"ModeSettings":{"PacketSettings":{"Enabled":true,"PacketChance":40}}},""" +
                """"SuperKnockback":{"General":{"Mode":"WTap"}}}"""
        )
        LegacyModuleMerges.migrateValues(values)

        val superKnockback = values.getAsJsonObject("SuperKnockback")
        val humanized = superKnockback.getAsJsonObject("Humanized")
        assertFalse(values.has("MoreKB"))
        assertEquals("WTap", superKnockback.getAsJsonObject("General").get("Mode").asString)
        assertEquals(90.0, humanized.get("FOV").asDouble, 0.0)
        assertEquals(
            40,
            humanized.getAsJsonObject("ModeSettings").getAsJsonObject("PacketSettings").get("PacketChance").asInt
        )
    }

    @Test
    fun `an unused legacy module only imports its settings`() {
        val modules = parse("""{"MoreKB":{"State":false,"KeyBind":0},"SuperKnockback":{"State":false,"KeyBind":0}}""")
        LegacyModuleMerges.migrateModules(modules)
        assertFalse(modules.has("MoreKB"))

        val values = parse("""{"MoreKB":{"FOV":45.0},"SuperKnockback":{"General":{"Mode":"Old"}}}""")
        LegacyModuleMerges.migrateValues(values)

        val superKnockback = values.getAsJsonObject("SuperKnockback")
        assertEquals("Old", superKnockback.getAsJsonObject("General").get("Mode").asString)
        assertEquals(45.0, superKnockback.getAsJsonObject("Humanized").get("FOV").asDouble, 0.0)
    }

    @Test
    fun `an adopted module without legacy settings still switches mode at startup`() {
        LegacyModuleMerges.completeStartup { null }
        val aimbot = Configurable("Aimbot")
        val mode = aimbot.choices("Mode", arrayOf("Rotate", "Assist"), "Rotate")

        LegacyModuleMerges.migrateModules(
            parse("""{"AimAssist":{"State":false,"KeyBind":19},"Aimbot":{"State":false,"KeyBind":0}}""")
        )
        LegacyModuleMerges.migrateValues(parse("""{"Aimbot":{"Aim":{"Range":4.4}}}"""))

        assertTrue(LegacyModuleMerges.completeStartup { if (it == "Aimbot") aimbot else null })
        assertEquals("Assist", mode.get())
        assertFalse(LegacyModuleMerges.completeStartup { null })
    }
}
