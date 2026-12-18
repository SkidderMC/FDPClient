/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.hud.element.elements

import net.ccbluex.liquidbounce.config.*
import net.ccbluex.liquidbounce.ui.client.hud.element.Border
import net.ccbluex.liquidbounce.ui.client.hud.element.Element
import net.ccbluex.liquidbounce.ui.client.hud.element.ElementInfo
import net.ccbluex.liquidbounce.ui.client.hud.element.Side
import net.ccbluex.liquidbounce.ui.font.Fonts
import net.ccbluex.liquidbounce.ui.font.GameFontRenderer
import net.ccbluex.liquidbounce.utils.performance.PerformanceMonitor
import net.ccbluex.liquidbounce.utils.render.ColorSettingsInteger
import net.ccbluex.liquidbounce.utils.render.*
import org.lwjgl.opengl.GL11
import java.awt.Color
import java.text.DecimalFormat

/**
 * Performance statistics HUD element
 *
 * Displays real-time performance metrics including FPS, frame times,
 * memory usage, GC stats, and more from the PerformanceMonitor.
 */
@ElementInfo(name = "PerformanceStats")
class PerformanceStats(
    x: Double = 10.0,
    y: Double = 80.0,
    scale: Float = 1F,
    side: Side = Side.default()
) : Element("PerformanceStats", x, y, scale, side) {

    companion object {
        private val DECIMAL_FORMAT = DecimalFormat("0.00")
        private val DECIMAL_FORMAT_1 = DecimalFormat("0.0")
        private const val HISTORY_MIN_WIDTH = 114F
        private const val HISTORY_PLOT_HEIGHT = 22F
        private const val HISTORY_PLOT_GAP = 2F
        private const val HISTORY_SECTION_GAP = 4F
    }

    // Display options
    private val showFPS by boolean("ShowFPS", true)
    private val showFrameTime by boolean("ShowFrameTime", true)
    private val showFramePercentiles by boolean("ShowFramePercentiles", false)
    private val showMemory by boolean("ShowMemory", true)
    private val showGC by boolean("ShowGC", false)
    private val showThreads by boolean("ShowThreads", false)
    private val showCPU by boolean("ShowCPU", false)
    private val showAllocation by boolean("ShowAllocation", false)
    private val historyMode by choices("History", arrayOf("Off", "FPS", "Render Time (ms)"), "Off")
    private var cachedHistory: GraphSnapshot? = null

    // Style options
    private val fontValue by font("Font", Fonts.minecraftFont)
    private val shadow by boolean("Shadow", true)
    private val background by boolean("Background", true)
    private val backgroundAlpha by int("BackgroundAlpha", 100, 0..255) { background }

    private val colorMode by choices("ColorMode", arrayOf("Single", "FPS-Based"), "Single")
    private val color = ColorSettingsInteger(this, "Color", applyMax = true) { colorMode == "Single" }

    // FPS thresholds for color coding
    private val goodFPSThreshold by int("GoodFPSThreshold", 60, 30..144) { colorMode == "FPS-Based" }
    private val mediumFPSThreshold by int("MediumFPSThreshold", 30, 15..60) { colorMode == "FPS-Based" }

    override fun drawElement(): Border {
        val fontRenderer = fontValue
        val fontHeight = (fontRenderer as? GameFontRenderer)?.height ?: fontRenderer.FONT_HEIGHT
        val lines = mutableListOf<String>()
        val monitor = PerformanceMonitor

        // FPS information
        if (showFPS) {
            val fps = monitor.currentFPS
            val avgFps1s = monitor.averageFPS1s
            val minFps = monitor.minFPS
            val maxFps = monitor.maxFPS

            lines.add("FPS: $fps (avg: ${DECIMAL_FORMAT_1.format(avgFps1s)}, min: $minFps, max: $maxFps)")
        }

        // Frame time information
        if (showFrameTime) {
            val frameTime = monitor.lastFrameTimeMs
            val avgFrameTime = monitor.averageFrameTime1s
            lines.add("Frame: ${DECIMAL_FORMAT.format(frameTime)}ms (avg: ${DECIMAL_FORMAT.format(avgFrameTime)}ms)")
        }

        // Frame percentiles (1% low, 0.1% low)
        if (showFramePercentiles) {
            val low1 = monitor.frameTime1PercentLow
            val low01 = monitor.frameTime01PercentLow
            lines.add("1%: ${DECIMAL_FORMAT.format(low1)}ms | 0.1%: ${DECIMAL_FORMAT.format(low01)}ms")
        }

        // Memory information
        if (showMemory) {
            val used = monitor.usedMemoryMB
            val total = monitor.totalMemoryMB
            val percent = monitor.memoryUsagePercent
            lines.add("Memory: ${used}MB / ${total}MB ($percent%)")
        }

        // GC information
        if (showGC) {
            val gcCount = monitor.gcCount
            val gcTime = monitor.gcTime
            val avgGC = if (gcCount > 0) gcTime / gcCount else 0
            lines.add("GC: $gcCount collections, ${gcTime}ms total (avg: ${avgGC}ms)")
        }

        // Thread count
        if (showThreads) {
            val threads = monitor.threadCount
            lines.add("Threads: $threads")
        }

        // CPU usage
        if (showCPU) {
            val processCpu = (monitor.processCpuLoad * 100).toInt()
            val systemCpu = (monitor.systemCpuLoad * 100).toInt()
            if (processCpu > 0 || systemCpu > 0) {
                lines.add("CPU: Process ${processCpu}% | System ${systemCpu}%")
            }
        }

        // Allocation rate
        if (showAllocation) {
            val allocRate = monitor.allocationRate
            if (allocRate > 0) {
                lines.add("Alloc: ${DECIMAL_FORMAT.format(allocRate)} MB/s")
            }
        }

        // Calculate dimensions
        var maxWidth = 0F
        var totalHeight = 0F

        for (line in lines) {
            val width = fontRenderer.getStringWidth(line)
            if (width > maxWidth) {
                maxWidth = width.toFloat()
            }
            totalHeight += fontHeight.toFloat()
        }

        val history = graphSnapshot(monitor)
        val historyTop = totalHeight + if (lines.isEmpty()) 0F else HISTORY_SECTION_GAP
        val historyPlotTop = historyTop + fontHeight + HISTORY_PLOT_GAP
        if (history != null) {
            maxWidth = maxOf(maxWidth, HISTORY_MIN_WIDTH, fontRenderer.getStringWidth(history.caption).toFloat())
            totalHeight = historyPlotTop + HISTORY_PLOT_HEIGHT
        }
        val contentWidth = maxWidth

        // Add padding
        val padding = 4F
        maxWidth += padding * 2
        totalHeight += padding * 2

        // Draw background
        if (background) {
            val bgColor = Color(0, 0, 0, backgroundAlpha).rgb
            RenderPrimitives.drawRect(
                -padding,
                -padding,
                maxWidth - padding,
                totalHeight - padding,
                bgColor
            )
        }

        // Determine text color
        val textColor = when (colorMode) {
            "FPS-Based" -> {
                val fps = monitor.currentFPS
                when {
                    fps >= goodFPSThreshold -> Color(0, 255, 0).rgb // Green
                    fps >= mediumFPSThreshold -> Color(255, 255, 0).rgb // Yellow
                    else -> Color(255, 0, 0).rgb // Red
                }
            }
            else -> color.color().rgb
        }

        // Draw text lines
        var yOffset = 0F
        for (line in lines) {
            fontRenderer.drawString(
                line,
                0F,
                yOffset,
                textColor,
                shadow
            )
            yOffset += fontHeight.toFloat()
        }
        if (history != null) {
            fontRenderer.drawString(history.caption, 0F, historyTop, textColor, shadow)
            drawHistory(history.layout, contentWidth, historyPlotTop, textColor)
        }

        return Border(
            -padding,
            -padding,
            maxWidth - padding,
            totalHeight - padding
        )
    }

    private fun graphSnapshot(monitor: PerformanceMonitor): GraphSnapshot? {
        val metric = when (historyMode) {
            "FPS" -> HistoryMetric.FPS
            "Render Time (ms)" -> HistoryMetric.RENDER_TIME
            else -> {
                cachedHistory = null
                return null
            }
        }

        val now = System.nanoTime()
        val enabled = monitor.enabled
        val previous = cachedHistory
        if (previous != null && previous.isFresh(metric, enabled, now)) {
            return previous
        }

        val layout = sampleHistory(monitor, metric, enabled)
        val detail = when {
            !enabled -> "monitor off"
            layout.size == 0 -> "waiting for samples"
            else -> "0-" + layout.ceiling + if (layout.hasClippedSamples) "+" else ""
        }
        return GraphSnapshot(metric, enabled, now, metric.label + " | " + detail, layout).also { cachedHistory = it }
    }

    private fun sampleHistory(monitor: PerformanceMonitor, metric: HistoryMetric, enabled: Boolean) = when (metric) {
        HistoryMetric.FPS -> PerformanceHistoryLayout.fps(
            if (enabled) monitor.recentFPS(PerformanceHistoryLayout.FPS_SAMPLES) else intArrayOf()
        )
        HistoryMetric.RENDER_TIME -> PerformanceHistoryLayout.renderTimeMs(
            if (enabled) monitor.recentFrameTimesMs(PerformanceHistoryLayout.FRAME_SAMPLES) else doubleArrayOf()
        )
    }

    /** Draws in element space without touching the parent matrix or leaving fixed-function state changed. */
    private fun drawHistory(layout: PerformanceHistoryLayout, width: Float, plotTop: Float, color: Int) {
        val left = 1F
        val right = width - 1F
        val top = plotTop + 1F
        val bottom = plotTop + HISTORY_PLOT_HEIGHT - 1F
        val red = (color ushr 16 and 255) / 255F
        val green = (color ushr 8 and 255) / 255F
        val blue = (color and 255) / 255F
        val alpha = (color ushr 24) / 255F
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT or GL11.GL_COLOR_BUFFER_BIT or GL11.GL_CURRENT_BIT or
                GL11.GL_LINE_BIT or GL11.GL_POINT_BIT
        )
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D)
            GL11.glDisable(GL11.GL_ALPHA_TEST)
            GL11.glDisable(GL11.GL_DEPTH_TEST)
            GL11.glDisable(GL11.GL_LINE_SMOOTH)
            GL11.glEnable(GL11.GL_BLEND)
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
            GL11.glLineWidth(1F)
            GL11.glColor4f(red, green, blue, alpha * 0.22F)
            GL11.glBegin(GL11.GL_LINES)
            GL11.glVertex2f(left, top)
            GL11.glVertex2f(right, top)
            GL11.glVertex2f(left, bottom)
            GL11.glVertex2f(right, bottom)
            GL11.glEnd()

            if (layout.size > 0) {
                GL11.glColor4f(red, green, blue, alpha)
                GL11.glPointSize(2F)
                GL11.glBegin(if (layout.size == 1) GL11.GL_POINTS else GL11.GL_LINE_STRIP)
                for (index in 0 until layout.size) {
                    GL11.glVertex2f(layout.x(index, left, right), layout.y(index, top, bottom))
                }
                GL11.glEnd()
            }
        } finally {
            GL11.glPopAttrib()
        }
    }

    private enum class HistoryMetric(val label: String, val refreshNanos: Long) {
        FPS("FPS history", 1_000_000_000L),
        RENDER_TIME("Render time (ms)", 250_000_000L)
    }

    private class GraphSnapshot(
        val metric: HistoryMetric,
        val enabled: Boolean,
        val sampledAt: Long,
        val caption: String,
        val layout: PerformanceHistoryLayout
    ) {
        fun isFresh(requested: HistoryMetric, monitorEnabled: Boolean, now: Long): Boolean =
            metric == requested && enabled == monitorEnabled && now - sampledAt < metric.refreshNanos
    }
}
