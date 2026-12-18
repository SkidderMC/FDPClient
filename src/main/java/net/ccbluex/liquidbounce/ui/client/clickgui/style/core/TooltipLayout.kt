package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import kotlin.math.floor

/** Positions native ClickGUI help in the same coordinate space as the renderer. */
internal object TooltipLayout {
    private const val MARGIN = 2f
    private const val HORIZONTAL_PADDING = 4f
    private const val VERTICAL_PADDING = 3f
    private const val CURSOR_GAP = 8f
    private const val MAX_CONTENT_WIDTH = 230
    private const val ELLIPSIS = "..."

    data class Point(val x: Int, val y: Int)

    data class Viewport(val left: Float, val top: Float, val width: Float, val height: Float) {
        companion object {
            fun centered(viewWidth: Float, viewHeight: Float, scale: Float): Viewport {
                val width = viewWidth / scale
                val height = viewHeight / scale
                return Viewport((viewWidth - width) / 2, (viewHeight - height) / 2, width, height)
            }
        }
    }

    data class Layout(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float,
        val lineHeight: Int,
        val lines: List<String>
    ) {
        val right: Float get() = x + width
        val bottom: Float get() = y + height
        val textX: Float get() = x + HORIZONTAL_PADDING
        fun textY(line: Int): Float = y + VERTICAL_PADDING + line * lineHeight
    }

    fun measure(
        text: String,
        cursor: Point,
        viewport: Viewport,
        fontHeight: Int,
        textWidth: (String) -> Int
    ): Layout? {
        if (text.isBlank() || fontHeight <= 0) return null
        val left = viewport.left + MARGIN
        val top = viewport.top + MARGIN
        val right = viewport.left + viewport.width - MARGIN
        val bottom = viewport.top + viewport.height - MARGIN
        val availableWidth = floor(right - left - HORIZONTAL_PADDING * 2).toInt()
            .coerceAtMost(MAX_CONTENT_WIDTH)
        val lineHeight = fontHeight + 1
        val maxLines = floor((bottom - top - VERTICAL_PADDING * 2) / lineHeight).toInt()
        if (availableWidth <= 0 || maxLines <= 0) return null

        val lines = wrap(text, availableWidth, textWidth).take(maxLines + 1).toMutableList()
        if (lines.isEmpty()) return null
        if (lines.size > maxLines) {
            lines.removeAt(lines.lastIndex)
            val suffix = if (textWidth(ELLIPSIS) <= availableWidth) ELLIPSIS else ""
            val last = lines.last()
            val end = fittingPrefix(last) { textWidth(it.trimEnd() + suffix) <= availableWidth }
            lines[lines.lastIndex] = last.substring(0, end).trimEnd() + suffix
        }
        val width = lines.maxOf(textWidth) + HORIZONTAL_PADDING * 2
        val height = lines.size * lineHeight + VERTICAL_PADDING * 2
        val afterX = cursor.x + CURSOR_GAP
        val beforeY = cursor.y - CURSOR_GAP - height
        val x = (if (afterX + width <= right) afterX else cursor.x - CURSOR_GAP - width)
            .coerceIn(left, right - width)
        val y = (if (beforeY >= top) beforeY else cursor.y + CURSOR_GAP)
            .coerceIn(top, bottom - height)

        return Layout(x, y, width, height, lineHeight, lines)
    }

    private fun wrap(text: String, width: Int, textWidth: (String) -> Int): Sequence<String> = sequence {
        for (paragraph in text.lineSequence()) {
            var remaining = paragraph.trim()
            if (remaining.isEmpty()) {
                yield("")
                continue
            }
            while (remaining.isNotEmpty()) {
                val end = fittingPrefix(remaining) { textWidth(it) <= width }
                if (end == 0) {
                    // Extremely narrow view; consume one code point to make forward progress.
                    remaining = remaining.substring(Character.charCount(remaining.codePointAt(0))).trimStart()
                    continue
                }
                val space = if (end < remaining.length) remaining.lastIndexOf(' ', end) else -1
                val split = if (space > 0) space else end
                yield(remaining.substring(0, split).trimEnd())
                remaining = remaining.substring(split).trimStart()
            }
        }
    }

    private inline fun fittingPrefix(text: String, fits: (String) -> Boolean): Int {
        var end = 0
        while (end < text.length) {
            val next = end + Character.charCount(text.codePointAt(end))
            if (!fits(text.substring(0, next))) break
            end = next
        }
        return end
    }
}
