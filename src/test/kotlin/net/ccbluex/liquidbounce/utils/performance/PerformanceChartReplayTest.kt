package net.ccbluex.liquidbounce.utils.performance

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PerformanceChartReplayTest {
    private val second = 1_000_000_000L

    @Test
    fun `samples are spaced by elapsed time rather than crossing second buckets`() {
        val replay = PerformanceChartReplay()
        assertTrue(replay.record(second - 1, 59, 10.0))
        assertFalse(replay.record(second, 60, 11.0))
        assertFalse(replay.record(2 * second - 2, 61, 12.0))
        assertTrue(replay.record(2 * second - 1, 62, 13.0))

        assertEquals(
            listOf(PerformanceReplaySample(1_000.0, 59, 10.0), PerformanceReplaySample(0.0, 62, 13.0)),
            replay.snapshot(2 * second - 1)
        )
    }

    @Test
    fun `retention is capped and expires at the precise thirty second boundary`() {
        val replay = PerformanceChartReplay()
        for (i in 0..40) replay.record(i * second, 60 + i, 8.5)
        val snapshot = replay.snapshot(40 * second)

        assertEquals(30, snapshot.size)
        assertEquals(PerformanceReplaySample(29_000.0, 71, 8.5), snapshot.first())
        assertEquals(PerformanceReplaySample(0.0, 100, 8.5), snapshot.last())
        assertEquals(29, replay.snapshot(41 * second).size)
        assertTrue(replay.snapshot(70 * second).isEmpty())
    }

    @Test
    fun `invalid metrics are not reported as measurements`() {
        val replay = PerformanceChartReplay()
        assertFalse(replay.record(0, -1, 12.0))
        replay.record(0, 0, Double.NaN)
        replay.record(second, 50, Double.POSITIVE_INFINITY)
        replay.record(2 * second, 55, 0.0)
        replay.record(3 * second, 60, -4.0)
        replay.record(4 * second, 65, null)
        replay.record(5 * second, 70, 12.3)

        val snapshot = replay.snapshot(5 * second)
        assertEquals(listOf(0, 50, 55, 60, 65, 70), snapshot.map { it.fps })
        assertEquals(listOf(null, null, null, null, null, 12.3), snapshot.map { it.frameTimeMs })
    }

    @Test
    fun `inactivity is preserved as a gap without synthetic samples`() {
        val replay = PerformanceChartReplay()
        replay.record(-second, 60, 12.0)
        replay.record(-2 * second, 99, 6.0) // Out of order; ignore.
        replay.record(7 * second, 62, null)

        assertTrue(replay.snapshot(-2 * second).isEmpty())
        assertEquals(listOf(8_000.0, 0.0), replay.snapshot(7 * second).map { it.ageMs })
        assertEquals(listOf(11_000.0, 3_000.0), replay.snapshot(10 * second).map { it.ageMs })
        assertTrue(replay.snapshot(37 * second).isEmpty())
    }

    @Test
    fun `clear drops the history and the throttle for the next session`() {
        val replay = PerformanceChartReplay()
        replay.record(second, 60, 12.0)
        replay.clear()
        assertTrue(replay.snapshot(second).isEmpty())

        replay.record(second, 65, 11.0)
        assertEquals(listOf(PerformanceReplaySample(0.0, 65, 11.0)), replay.snapshot(second))
    }
}
