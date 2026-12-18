package net.ccbluex.liquidbounce.utils.performance

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PerformanceHistoryTest {
    @Test
    fun `missing disabled invalid and stale frame measurements are unavailable`() {
        val duration = 12_000_000L
        val finish = 100L
        assertTrue(isFreshRenderSample(true, duration, finish, finish))
        assertTrue(isFreshRenderSample(true, duration, finish, finish + 1_999_999_999L))
        assertFalse(isFreshRenderSample(true, duration, finish, finish + 2_000_000_000L))
        assertFalse(isFreshRenderSample(false, duration, finish, finish))
        assertFalse(isFreshRenderSample(true, 0, finish, finish))
        assertFalse(isFreshRenderSample(true, duration, Long.MIN_VALUE, finish))
        assertFalse(isFreshRenderSample(true, duration, finish, finish - 1))
    }

    @Test
    fun `FPS ring snapshots preserve chronological order after wrapping`() {
        val ring = RingBuffer<Int>(3)
        assertTrue(ring.toList().isEmpty())
        ring.add(120)
        assertEquals(listOf(120), ring.toList(60))
        listOf(119, 117, 115, 113).forEach(ring::add)

        assertEquals(listOf(117, 115, 113), ring.toList())
        assertEquals(listOf(115, 113), ring.toList(2))
        assertTrue(ring.toList(0).isEmpty())

        ring.clear()
        ring.add(144)
        assertEquals(listOf(144), ring.toList(2))
    }

    @Test
    fun `frame history only contains measured positive durations in milliseconds`() {
        FrameTimeTracker.reset()
        try {
            FrameTimeTracker.recordFrame(0)
            FrameTimeTracker.recordFrame(-1)
            assertTrue(FrameTimeTracker.recentFrameTimesMs(60).isEmpty())

            FrameTimeTracker.recordFrame(12_500_000)
            FrameTimeTracker.recordFrame(8_000_000)
            assertContentEquals(doubleArrayOf(12.5, 8.0), FrameTimeTracker.recentFrameTimesMs(60))
            assertContentEquals(doubleArrayOf(8.0), FrameTimeTracker.recentFrameTimesMs(1))

            FrameTimeTracker.reset()
            assertTrue(FrameTimeTracker.recentFrameTimesMs(60).isEmpty())
        } finally {
            FrameTimeTracker.reset()
        }
    }

    @Test
    fun `frame ring returns the latest requested measurements after wrapping`() {
        FrameTimeTracker.reset()
        try {
            for (i in 1..1_005) FrameTimeTracker.recordFrame(i * 1_000_000L)
            val history = FrameTimeTracker.recentFrameTimesMs(2_000)

            assertEquals(1_000, history.size)
            assertEquals(6.0, history.first())
            assertEquals(1_005.0, history.last())
            assertContentEquals(doubleArrayOf(1_003.0, 1_004.0, 1_005.0), FrameTimeTracker.recentFrameTimesMs(3))
            assertTrue(FrameTimeTracker.recentFrameTimesMs(0).isEmpty())
        } finally {
            FrameTimeTracker.reset()
        }
    }
}
