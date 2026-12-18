package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TooltipLayoutTest {
    private val width: (String) -> Int = { it.length * 5 }

    @Test
    fun `wraps long words within a narrow viewport`() {
        val tip = requireNotNull(TooltipLayout.measure(
            "a very long configuration description and Supercalifragilistic", TooltipLayout.Point(71, 100),
            TooltipLayout.Viewport(0f, 0f, 72f, 128f), 9, width
        ))
        assertTrue(tip.lines.size > 2)
        assertTrue(tip.lines.all { width(it) <= 60 })
        assertTrue(tip.x >= 2f && tip.right <= 70f && tip.bottom <= 126f)
    }

    @Test
    fun `positions safely in the inverse of a centered GL scale`() {
        val viewport = TooltipLayout.Viewport.centered(360f, 200f, 1.5f)
        assertEquals(60f, viewport.left, 0.01f)
        assertEquals(240f, viewport.width, 0.01f)
        val tip = requireNotNull(TooltipLayout.measure("Setting help", TooltipLayout.Point(300, 30), viewport, 9, width))
        assertTrue(tip.x >= viewport.left + 2f && tip.right <= viewport.left + viewport.width - 2f)
        assertTrue(tip.y >= viewport.top + 2f && tip.bottom <= viewport.top + viewport.height - 2f)
    }

    @Test
    fun `truncates with an ellipsis when text exceeds viewport height`() {
        val tip = TooltipLayout.measure("First line\nSecond line\nThird line", TooltipLayout.Point(25, 12),
            TooltipLayout.Viewport(0f, 0f, 95f, 21f), 9, width)
        assertNotNull(tip)
        assertEquals(listOf("First line..."), tip?.lines)
        assertNull(TooltipLayout.measure("help", TooltipLayout.Point(0, 0), TooltipLayout.Viewport(0f, 0f, 7f, 10f), 9, width))
    }
}
