/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.performance

internal data class PerformanceReplaySample(val ageMs: Double, val fps: Int, val frameTimeMs: Double?)

/** The recent Modern HUD window. Read and write on the game thread with the same monotonic clock. */
internal class PerformanceChartReplay {
    private val entries = ArrayDeque<Entry>(MAX_SAMPLES)
    private var lastRecordedNanos: Long? = null

    val hasSamples: Boolean get() = entries.isNotEmpty()

    fun record(nowNanos: Long, fps: Int, frameTimeMs: Double?): Boolean {
        if (fps < 0) return false
        val previous = lastRecordedNanos
        if (previous != null && nowNanos - previous < SAMPLE_INTERVAL_NANOS) return false

        prune(nowNanos)
        if (entries.size == MAX_SAMPLES) entries.removeFirst()
        val measured = frameTimeMs?.takeIf { it.isFinite() && it > 0.0 }
        entries.addLast(Entry(nowNanos, fps, measured))
        lastRecordedNanos = nowNanos
        return true
    }

    fun snapshot(nowNanos: Long): List<PerformanceReplaySample> {
        prune(nowNanos)
        return entries.mapNotNull { entry ->
            val ageNanos = nowNanos - entry.recordedNanos
            if (ageNanos < 0) null else PerformanceReplaySample(ageNanos / 1_000_000.0, entry.fps, entry.frameTimeMs)
        }
    }

    fun clear() {
        entries.clear()
        lastRecordedNanos = null
    }

    private fun prune(nowNanos: Long) {
        while (entries.firstOrNull()?.let { nowNanos - it.recordedNanos >= RETENTION_NANOS } == true) {
            entries.removeFirst()
        }
    }

    private data class Entry(val recordedNanos: Long, val fps: Int, val frameTimeMs: Double?)

    private companion object {
        const val MAX_SAMPLES = 30
        const val SAMPLE_INTERVAL_NANOS = 1_000_000_000L
        const val RETENTION_NANOS = MAX_SAMPLES * SAMPLE_INTERVAL_NANOS
    }
}
