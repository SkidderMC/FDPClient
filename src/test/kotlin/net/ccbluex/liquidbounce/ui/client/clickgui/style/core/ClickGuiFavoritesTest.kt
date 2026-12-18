package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ClickGuiFavoritesTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun file() = File(folder.root, "clickgui-favorites.json")

    private fun store(file: File = file()) = ClickGuiFavoritesStore(file, setOf("Zoom", "Crosshair", "FPSLabel")::contains)

    @Test
    fun `favorites are shared in memory and persist across instances`() {
        val config = file()
        val initial = store(config)
        assertTrue(initial.snapshot().isEmpty())
        assertTrue(initial.setFavorite("Zoom", true))
        assertTrue(initial.setFavorite("Crosshair", true))
        assertTrue(initial.setFavorite("Zoom", true))
        assertEquals(listOf("Zoom", "Crosshair"), initial.snapshot())

        val next = store(config)
        assertEquals(listOf("Zoom", "Crosshair"), next.snapshot())
        assertTrue(next.toggle("Zoom"))
        assertFalse(next.isFavorite("Zoom"))
        assertEquals(listOf("Crosshair"), store(config).snapshot())
    }

    @Test
    fun `valid unchanged values do not create a new file and noncanonical ids never persist`() {
        val config = file()
        val favorites = store(config)
        assertTrue(favorites.setFavorite("Zoom", false))
        for (unknown in listOf("zoom", "Zoom ", "../Zoom", "Other", "FPS Label", "Z".repeat(129))) {
            assertFalse(favorites.setFavorite(unknown, true))
        }
        assertFalse(config.exists())
    }

    @Test
    fun `malformed files and unsupported versions are not replaced`() {
        val config = file()
        val invalid = listOf(
            "{",
            """{"version":2,"favorites":["Zoom"]}""",
            """{"version":"1","favorites":["Zoom"]}""",
            """{"version":1,"favorites":[true]}""",
            """{"version":1,"favorites":[],"unrecognized":0}"""
        )
        for (content in invalid) {
            config.writeText(content)
            val favorites = store(config)
            assertTrue(favorites.snapshot().isEmpty())
            assertFalse(favorites.setFavorite("Crosshair", true))
            assertEquals(content, config.readText())
        }
    }

    @Test
    fun `unavailable module ids survive unrelated changes`() {
        val config = file()
        config.writeText("""{"version":1,"favorites":["SleepingScript","Zoom"]}""")

        assertTrue(store(config).setFavorite("Crosshair", true))
        assertEquals(listOf("SleepingScript", "Zoom", "Crosshair"), store(config).snapshot())
    }

    @Test
    fun `externally changed content is left intact and in-memory change is not claimed`() {
        val config = file()
        val favorites = store(config)
        assertTrue(favorites.setFavorite("Zoom", true))
        config.writeText("manual edit")
        assertFalse(favorites.setFavorite("Crosshair", true))
        assertFalse(favorites.isFavorite("Crosshair"))
        assertEquals("manual edit", config.readText())
    }

    @Test
    fun `overlarge collections are rejected without changing the file`() {
        val config = file()
        val entries = List(513) { index -> "\"Item$index\"" }.joinToString(",")
        val original = """{"version":1,"favorites":[$entries]}"""
        config.writeText(original)
        val favorites = store(config)
        assertTrue(favorites.snapshot().isEmpty())
        assertFalse(favorites.setFavorite("Crosshair", true))
        assertEquals(original, config.readText())
    }
}
