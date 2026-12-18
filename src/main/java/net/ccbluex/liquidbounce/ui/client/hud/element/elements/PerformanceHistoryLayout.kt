package net.ccbluex.liquidbounce.ui.client.hud.element.elements

import kotlin.math.ceil

/** A fixed recent-sample window. Empty slots stay empty; partial histories align to the right. */
internal class PerformanceHistoryLayout private constructor(
    private val heights: FloatArray,
    private val capacity: Int,
    val ceiling: Int,
    val hasClippedSamples: Boolean
) {
    val size: Int
        get() = heights.size

    fun x(index: Int, left: Float, right: Float): Float =
        right - (right - left) * (size - 1 - index) / (capacity - 1)

    fun y(index: Int, top: Float, bottom: Float): Float =
        bottom - (bottom - top) * heights[index]

    companion object {
        const val FPS_SAMPLES = 60
        const val FRAME_SAMPLES = 120
        private const val MAX_RENDER_TIME_MS = 250
        private val fpsScale = Scale(FPS_SAMPLES, 60, 30, Int.MAX_VALUE)
        private val frameTimeScale = Scale(FRAME_SAMPLES, 20, 5, MAX_RENDER_TIME_MS)

        fun fps(samples: IntArray): PerformanceHistoryLayout =
            make(samples.size, fpsScale) { samples[it].toDouble() }

        fun renderTimeMs(samples: DoubleArray): PerformanceHistoryLayout =
            make(samples.size, frameTimeScale) { samples[it] }

        private inline fun make(
            length: Int,
            scale: Scale,
            sample: (Int) -> Double
        ): PerformanceHistoryLayout {
            val start = (length - scale.capacity).coerceAtLeast(0)
            var peak = 0.0
            var count = 0
            for (index in start until length) {
                val value = sample(index)
                if (value > 0.0 && value.isFinite()) {
                    peak = maxOf(peak, value)
                    count++
                }
            }
            val ceiling = (ceil(peak / scale.step) * scale.step).toInt().coerceIn(scale.minCeiling, scale.maxCeiling)
            val heights = FloatArray(count)
            var offset = 0
            for (index in start until length) {
                val value = sample(index)
                if (value > 0.0 && value.isFinite()) {
                    heights[offset++] = (value / ceiling).coerceAtMost(1.0).toFloat()
                }
            }
            return PerformanceHistoryLayout(heights, scale.capacity, ceiling, peak > ceiling)
        }

        private data class Scale(val capacity: Int, val minCeiling: Int, val step: Int, val maxCeiling: Int)
    }
}
