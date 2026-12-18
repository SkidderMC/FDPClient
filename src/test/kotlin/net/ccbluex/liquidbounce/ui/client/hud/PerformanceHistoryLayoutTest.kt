package net.ccbluex.liquidbounce.ui.client.hud

import net.ccbluex.liquidbounce.ui.client.hud.element.elements.PerformanceHistoryLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceHistoryLayoutTest {
    @Test
    fun emptyAndMissingSamplesDoNotBecomeFakeZeros() {
        assertEquals(0, PerformanceHistoryLayout.fps(intArrayOf()).size)
        assertEquals(0, PerformanceHistoryLayout.fps(intArrayOf(0, -1)).size)
        assertEquals(
            0,
            PerformanceHistoryLayout.renderTimeMs(doubleArrayOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)).size
        )
    }

    @Test
    fun partialWindowIsRightAlignedAndKeepsChronologicalSpacing() {
        val layout = PerformanceHistoryLayout.fps(intArrayOf(15, 30, 60))
        assertEquals(3, layout.size)
        assertEquals(60, layout.ceiling)
        assertEquals(77f, layout.x(0, 20f, 79f), 0.001f)
        assertEquals(79f, layout.x(2, 20f, 79f), 0.001f)
        assertEquals(25f, layout.y(0, 10f, 30f), 0.001f)
        assertEquals(20f, layout.y(1, 10f, 30f), 0.001f)
        assertEquals(10f, layout.y(2, 10f, 30f), 0.001f)
    }

    @Test
    fun onlyLatestWindowDeterminesFpsScale() {
        val layout = PerformanceHistoryLayout.fps(IntArray(61) { if (it == 0) 1000 else 61 })
        assertEquals(60, layout.size)
        assertEquals(90, layout.ceiling)
        assertEquals(5f, layout.x(0, 5f, 64f), 0.001f)
        assertEquals(64f, layout.x(59, 5f, 64f), 0.001f)
        assertFalse(layout.hasClippedSamples)
    }

    @Test
    fun renderTimeUsesMeasuredMillisecondsAndMarksCappedSpikes() {
        val regular = PerformanceHistoryLayout.renderTimeMs(doubleArrayOf(5.0, 12.5))
        assertEquals(20, regular.ceiling)
        assertEquals(7.5f, regular.y(1, 0f, 20f), 0.001f)
        assertFalse(regular.hasClippedSamples)

        val spike = PerformanceHistoryLayout.renderTimeMs(doubleArrayOf(10.0, 550.0, 100.0))
        assertEquals(250, spike.ceiling)
        assertTrue(spike.hasClippedSamples)
        assertEquals(2f, spike.y(1, 2f, 22f), 0.001f)
        assertEquals(14f, spike.y(2, 2f, 22f), 0.001f)
    }
}
