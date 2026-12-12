/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.timing

import net.ccbluex.liquidbounce.utils.io.ProfileFiles
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ClickCatalogTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun catalogAndCursorRoundTrip() {
        ClickPatternManager(temp.root).use { catalog ->
            catalog.save("test", listOf(125, 230, 500))
            val cursor = PatternCursor()
            val pattern = catalog.find("TEST")
            assertEquals(listOf(125, 230, 500, 125), List(4) { cursor.next(pattern) })
            catalog.refresh()
            assertEquals(230, cursor.next(catalog.find("test")))
            catalog.save("test", listOf(51, 52))
            assertEquals(51, cursor.next(catalog.find("test")))
            assertNull(cursor.next(null))
        }
    }

    @Test fun invalidProfileCannotEscapeOrReplaceSavedData() {
        ClickPatternManager(temp.root).use { catalog ->
            for (bad in listOf("../out", "a/b", "con", "", "C:foo"))
                assertTrue(runCatching { catalog.save(bad, listOf(150)) }.isFailure)
            for (bad in listOf(emptyList(), listOf(-1), listOf(10001), List(4097) { 1 }))
                assertTrue(runCatching { catalog.save("a", bad) }.isFailure)
            catalog.save("a", listOf(11, 15))
            File(temp.root, "a.json").writeText("{")
            catalog.refresh()
            assertEquals(listOf(11, 15), catalog.find("a")!!.intervalsMs)
        }
    }

    @Test fun reloadsExternalChangesAndStopsOnClose() {
        val file = File(temp.root, "live.json")
        fun await(condition: () -> Boolean) {
            val limit = System.nanoTime() + 4_000_000_000L
            while (!condition() && System.nanoTime() < limit) Thread.sleep(20)
            assertTrue(condition())
        }
        val manager = ClickPatternManager(temp.root)
        manager.use {
            it.start()
            ProfileFiles.save(file, """{"version":1,"intervalsMs":[75,100]}""")
            await { it.names() == listOf("live") }
            ProfileFiles.save(file, """{"version":1,"intervalsMs":[123]}""")
            await { it.find("live")?.intervalsMs == listOf(123) }
            assertTrue(file.delete())
            await { it.find("live") == null }
        }
        assertTrue(manager.names().isEmpty())
    }
}
