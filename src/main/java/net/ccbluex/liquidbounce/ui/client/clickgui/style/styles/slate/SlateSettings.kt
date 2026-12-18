/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.slate

import net.ccbluex.liquidbounce.config.BlockValue
import net.ccbluex.liquidbounce.config.BoolValue
import net.ccbluex.liquidbounce.config.ColorValue
import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.config.CurveValue
import net.ccbluex.liquidbounce.config.DoubleRangeValue
import net.ccbluex.liquidbounce.config.DoubleValue
import net.ccbluex.liquidbounce.config.FileValue
import net.ccbluex.liquidbounce.config.FloatRangeValue
import net.ccbluex.liquidbounce.config.FloatValue
import net.ccbluex.liquidbounce.config.FontValue
import net.ccbluex.liquidbounce.config.IntRangeValue
import net.ccbluex.liquidbounce.config.IntValue
import net.ccbluex.liquidbounce.config.KeyBindValue
import net.ccbluex.liquidbounce.config.ListValue
import net.ccbluex.liquidbounce.config.LongRangeValue
import net.ccbluex.liquidbounce.config.LongValue
import net.ccbluex.liquidbounce.config.MultiSelectValue
import net.ccbluex.liquidbounce.config.MutableListValue
import net.ccbluex.liquidbounce.config.TextValue
import net.ccbluex.liquidbounce.config.Value
import net.ccbluex.liquidbounce.config.Vec2Value
import net.ccbluex.liquidbounce.config.Vec3Value
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.TooltipLayout
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.drawTooltipOverlay
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.minecraft.block.Block
import net.minecraft.client.gui.FontRenderer
import org.lwjgl.input.Keyboard
import org.lwjgl.opengl.GL11
import java.awt.Color

enum class WidgetKind { GROUP, BOOL, NUMBER, MODE, MULTI, COLOR, TEXT, KEY, FILE, FONT, CURVE, NOTE }

class Column(val x: Float, val y: Float, val scroll: Int, val width: Int)

class Pointer(val x: Int, val y: Int)

class Clip(val top: Float, val bottom: Float)

class SettingWidget(val value: Value<*>, val depth: Int, val kind: WidgetKind, val channel: Int) {
    var y = 0f
    var height = 0f
}

/** Settings stacked as label plus control: bool word, 200px slider, wrapped choices, color bars, group arrow. */
@Suppress("TooManyFunctions")
object SlateSettings {
    private var dragValue: Value<*>? = null
    private var dragChannel = -1
    private var dragLeft = 0f
    private var dragSpan = 180f
    private var dragTop = 0f
    private var editValue: Value<*>? = null
    private var editChannel = -1
    private var editBuffer = ""

    fun contentHeight(module: Module, font: FontRenderer, width: Int): Float {
        val last = layout(module, font, width).lastOrNull() ?: return 0f
        return last.y + last.height
    }

    fun draw(module: Module, font: FontRenderer, column: Column, pointer: Pointer, clip: Clip): Value<*>? {
        follow(pointer.x, pointer.y)
        var hovered: Value<*>? = null
        for (widget in layout(module, font, column.width)) {
            val top = column.y + column.scroll + widget.y
            if (top + widget.height < clip.top || top > clip.bottom) continue
            if (pointer.y >= top && pointer.y < top + widget.height && pointer.x >= column.x) hovered = widget.value
            drawWidget(widget, font, column.x, top, column.width)
        }
        return hovered
    }

    fun click(module: Module, font: FontRenderer, column: Column, pointer: Pointer, button: Int) {
        val widgets = layout(module, font, column.width)
        val localY = pointer.y - column.y - column.scroll
        val widget = widgets.lastOrNull { localY >= it.y && localY < it.y + it.height } ?: return
        val top = column.y + column.scroll + widget.y
        if (pressPlain(widget, button)) return
        pressControl(widget, font, column, pointer, top)
    }

    private fun pressPlain(widget: SettingWidget, button: Int): Boolean {
        if (widget.kind == WidgetKind.GROUP) { toggleGroup(widget.value); return true }
        if (widget.kind == WidgetKind.BOOL) { toggleBool(widget, button); return true }
        if (widget.kind == WidgetKind.TEXT) { beginEdit(widget.value, -1, textOf(widget.value)); return true }
        if (widget.kind == WidgetKind.KEY) { armKey(widget.value); return true }
        if (widget.kind == WidgetKind.FILE) { openFile(widget.value); return true }
        if (widget.kind == WidgetKind.FONT) { spinFont(widget.value, button); return true }
        return widget.kind == WidgetKind.NOTE
    }

    private fun toggleBool(widget: SettingWidget, button: Int) {
        val value = widget.value
        if (button == 0 && value is BoolValue) value.toggle()
    }

    private fun armKey(value: Value<*>) {
        if (value is KeyBindValue) listen = value
    }

    private fun openFile(value: Value<*>) {
        if (value is FileValue) value.openDialog()
    }

    private fun pressControl(widget: SettingWidget, font: FontRenderer, column: Column, pointer: Pointer, top: Float) {
        when (widget.kind) {
            WidgetKind.NUMBER -> pressNumber(widget, font, column, pointer.x)
            WidgetKind.MODE -> pickChoice(widget, font, column, pointer, false)
            WidgetKind.MULTI -> pickChoice(widget, font, column, pointer, true)
            WidgetKind.COLOR -> pressColor(widget, column, pointer.x, pointer.y - top)
            WidgetKind.CURVE -> pressCurve(widget, column, pointer.x, top)
            else -> Unit
        }
    }

    fun release() {
        dragValue = null
    }

    fun typing(): Boolean = editValue != null || listen != null

    fun consumeKey(typedChar: Char, keyCode: Int): Boolean {
        val listening = listen
        if (listening != null) {
            if (keyCode != Keyboard.KEY_ESCAPE) listening.set(bindKey(keyCode))
            listen = null
            return true
        }
        val editing = editValue ?: return false
        if (keyCode == Keyboard.KEY_ESCAPE || keyCode == Keyboard.KEY_RETURN) {
            editValue = null
            return true
        }
        if (keyCode == Keyboard.KEY_BACK) editBuffer = editBuffer.dropLast(1)
        else if (typedChar.code >= 32) editBuffer += typedChar
        applyText(editing, editChannel, editBuffer)
        return true
    }

    fun reset(module: Module) {
        fun walk(values: List<Value<*>>) {
            for (value in values) {
                if (value is Configurable) walk(value.values) else value.resetValue()
            }
        }
        walk(module.values)
        editValue = null
        listen = null
    }

    fun help(value: Value<*>) = readable(value.description.orEmpty())

    private fun layout(module: Module, font: FontRenderer, width: Int): List<SettingWidget> {
        val sheet = Sheet(font, width)
        walk(sheet, module.values, 0)
        return sheet.widgets
    }

    private fun walk(sheet: Sheet, values: List<Value<*>>, depth: Int) {
        for (value in values) {
            if (value.shouldRender()) place(sheet, value, depth)
        }
    }

    private fun place(sheet: Sheet, value: Value<*>, depth: Int) {
        if (value is Configurable) {
            add(sheet, Piece(value, depth, WidgetKind.GROUP, if (value.groupExpanded) 20f else 27f, -1))
            if (value.groupExpanded) walk(sheet, value.values, depth + 1)
            return
        }
        if (isRange(value)) {
            add(sheet, Piece(value, depth, WidgetKind.NUMBER, 36f, 0))
            add(sheet, Piece(value, depth, WidgetKind.NUMBER, 36f, 1))
            return
        }
        val kind = kindOf(value)
        add(sheet, Piece(value, depth, kind, heightOf(value, kind, sheet.font, sheet.width, depth), -1))
    }

    private fun add(sheet: Sheet, piece: Piece) {
        val widget = SettingWidget(piece.value, piece.depth, piece.kind, piece.channel)
        widget.y = sheet.cursor
        widget.height = piece.height
        sheet.widgets.add(widget)
        sheet.cursor += piece.height
    }

    private fun drawWidget(widget: SettingWidget, font: FontRenderer, originX: Float, top: Float, width: Int) {
        val x = originX + widget.depth * 11
        span = (width - widget.depth * 11 - 8).coerceIn(80, 220).toFloat()
        if (widget.depth > 0) RenderUtils.drawRect(x - 6f, top, x - 5f, top + widget.height, TREE)
        when (widget.kind) {
            WidgetKind.GROUP -> drawGroup(widget, font, x, top)
            WidgetKind.BOOL -> drawBool(widget, font, x, top)
            WidgetKind.NUMBER -> drawNumber(widget, font, x, top, width)
            WidgetKind.MODE, WidgetKind.MULTI -> drawChoices(widget, font, x, top, originX + width)
            WidgetKind.COLOR -> drawColor(widget, font, x, top)
            WidgetKind.KEY -> drawLabeled(font, x, top, widget.value.name, keyText(widget.value))
            WidgetKind.CURVE -> drawCurve(widget, font, x, top)
            else -> drawLabeled(font, x, top, widget.value.name, if (editValue === widget.value) editBuffer + "_" else sideText(widget.value))
        }
    }

    private fun drawGroup(widget: SettingWidget, font: FontRenderer, x: Float, top: Float) {
        val value = widget.value as? Configurable ?: return
        font.drawString(value.name, x, top + 2, TEXT, false)
        triangle(x + font.getStringWidth(value.name) + 8f, top + 3f, value.groupExpanded)
    }

    private fun drawBool(widget: SettingWidget, font: FontRenderer, x: Float, top: Float) {
        val value = widget.value as? BoolValue ?: return
        val label = "${value.name}: "
        font.drawString(label, x, top + 4, TEXT, false)
        val word = if (value.value) "true" else "false"
        font.drawString(word, x + font.getStringWidth(label), top + 4, if (value.value) ENABLED else DISABLED, false)
    }

    private fun drawNumber(widget: SettingWidget, font: FontRenderer, x: Float, top: Float, columnWidth: Int) {
        val label = numberLabel(widget)
        font.drawString(label, x, top + 1, TEXT, false)
        val shown = if (editValue === widget.value && editChannel == widget.channel) editBuffer + "_" else numberText(widget)
        val fraction = fraction(widget.value, widget.channel)
        if (fraction == null) {
            font.drawString(shown, x + font.getStringWidth(label), top + 1, HOVER, false)
            return
        }
        val box = numberBox(widget, x, columnWidth, font, shown)
        span = box.barWidth
        bar(box.barLeft, top + 14f, fraction, HOVER)
        font.drawString(shown, box.textLeft, top + 17, HOVER, false)
    }

    private fun drawChoices(widget: SettingWidget, font: FontRenderer, x: Float, top: Float, right: Float) {
        val label = "${widget.value.name}: "
        font.drawString(label, x, top + 2, TEXT, false)
        visit(ChoiceLine(font, label, x, top + 2f, right), choicesOf(widget.value), true) { choice, cx, cy ->
            font.drawString(choice, cx, cy, if (chosen(widget.value, choice)) HOVER else TEXT, false)
        }
    }

    private fun drawColor(widget: SettingWidget, font: FontRenderer, x: Float, top: Float) {
        val value = widget.value as? ColorValue ?: return
        font.drawString("${value.name}:", x, top + 2, TEXT, false)
        hueBar(x, top + 18f)
        satBar(x, top + 43f, value.hueSliderY)
        briBar(x, top + 68f, value.hueSliderY, value.colorPickerPos.x)
        alphaBar(x, top + 93f, value)
        marker(x, top + 18f, value.hueSliderY)
        marker(x, top + 43f, value.colorPickerPos.x)
        marker(x, top + 68f, (1f - value.colorPickerPos.y).coerceIn(0f, 1f))
        marker(x, top + 93f, value.opacitySliderY.coerceIn(0f, 1f))
        val word = if (value.rainbow) "true" else "false"
        font.drawString("Rainbow: ", x, top + 116, TEXT, false)
        font.drawString(word, x + font.getStringWidth("Rainbow: "), top + 116, if (value.rainbow) ENABLED else DISABLED, false)
    }

    private fun drawLabeled(font: FontRenderer, x: Float, top: Float, name: String, side: String) {
        val label = "$name: "
        val shown = if (editValue != null && side.endsWith("_")) side else readable(side)
        font.drawString(label, x, top + 4, TEXT, false)
        font.drawString(shown, x + font.getStringWidth(label), top + 4, HOVER, false)
    }

    private fun drawCurve(widget: SettingWidget, font: FontRenderer, x: Float, top: Float) {
        val value = widget.value as? CurveValue ?: return
        font.drawString("${value.name}:", x, top + 2, TEXT, false)
        RenderUtils.drawRect(x, top + 16f, x + span, top + 64f, TRACK)
        val count = value.pointCount.coerceAtLeast(2)
        for (index in 0 until count) {
            val px = x + span * index / (count - 1)
            val py = top + 64f - value.getPoint(index).toFloat().coerceIn(0f, 1f) * 48f
            RenderUtils.drawRect(px - 2f, py - 2f, px + 2f, py + 2f, HOVER)
        }
    }

    private fun pressNumber(widget: SettingWidget, font: FontRenderer, column: Column, mouseX: Int) {
        val text = numberText(widget)
        if (fraction(widget.value, widget.channel) == null) {
            beginEdit(widget.value, widget.channel, text)
            return
        }
        val x = column.x + widget.depth * 11
        val box = numberBox(widget, x, column.width, font, text)
        if (mouseX >= box.textLeft - 2) {
            beginEdit(widget.value, widget.channel, text)
            return
        }
        dragValue = widget.value
        dragChannel = widget.channel
        dragLeft = box.barLeft
        dragSpan = box.barWidth
        follow(mouseX, 0)
    }

    private fun pressColor(widget: SettingWidget, column: Column, mouseX: Int, localY: Float) {
        val value = widget.value as? ColorValue ?: return
        val band = ((localY - 16f) / 25f).toInt()
        if (band !in 0..3) {
            value.rainbow = !value.rainbow
            return
        }
        dragValue = value
        dragChannel = band
        dragLeft = column.x + widget.depth * 11
        dragSpan = (column.width - widget.depth * 11 - 8).coerceIn(80, 220).toFloat()
        follow(mouseX, 0)
    }

    private fun pressCurve(widget: SettingWidget, column: Column, mouseX: Int, top: Float) {
        val value = widget.value as? CurveValue ?: return
        val count = value.pointCount
        if (count < 2) return
        val x = column.x + widget.depth * 11
        val bar = (column.width - widget.depth * 11 - 8).coerceIn(80, 220).toFloat()
        dragValue = value
        dragChannel = ((mouseX - x) / bar * (count - 1)).toInt().coerceIn(0, count - 1)
        dragLeft = x
        dragSpan = bar
        dragTop = top
        follow(mouseX, (top + 40f).toInt())
    }

    private fun follow(mouseX: Int, mouseY: Int) {
        val value = dragValue ?: return
        if (value is CurveValue) {
            val point = ((dragTop + 64f - mouseY) / 48f).toDouble().coerceIn(0.0, 1.0)
            value.setPoint(dragChannel, point)
            return
        }
        val ratio = ((mouseX - dragLeft) / dragSpan).coerceIn(0f, 1f)
        if (value is ColorValue) paint(value, dragChannel, ratio) else applyRatio(value, dragChannel, ratio)
    }

    private fun pickChoice(widget: SettingWidget, font: FontRenderer, column: Column, pointer: Pointer, multi: Boolean) {
        val top = column.y + column.scroll + widget.y
        val x = column.x + widget.depth * 11
        val label = "${widget.value.name}: "
        var picked: String? = null
        visit(ChoiceLine(font, label, x, top + 2f, column.x + column.width), choicesOf(widget.value), false) { choice, cx, cy ->
            val withinX = pointer.x >= cx - 6 && pointer.x <= cx + font.getStringWidth(choice) + 6
            val withinY = pointer.y >= cy && pointer.y <= cy + font.FONT_HEIGHT + 2
            if (withinX && withinY && picked == null) picked = choice
        }
        val choice = picked ?: return
        val value = widget.value
        if (multi && value is MultiSelectValue) value.toggle(choice)
        else if (!multi && value is ListValue) value.set(choice)
    }

    private fun toggleGroup(value: Value<*>) {
        val group = value as? Configurable ?: return
        group.groupExpanded = !group.groupExpanded
    }

    private fun spinFont(value: Value<*>, button: Int) {
        val font = value as? FontValue ?: return
        if (button == 1) font.previous() else font.next()
    }

    private fun beginEdit(value: Value<*>, channel: Int, text: String) {
        editValue = value
        editChannel = channel
        editBuffer = text
        dragValue = null
    }
}

private fun kindOf(value: Value<*>): WidgetKind = when (value) {
    is BoolValue -> WidgetKind.BOOL
    is ListValue -> WidgetKind.MODE
    is MultiSelectValue -> WidgetKind.MULTI
    is ColorValue -> WidgetKind.COLOR
    is TextValue, is Vec2Value, is Vec3Value -> WidgetKind.TEXT
    is KeyBindValue -> WidgetKind.KEY
    is FileValue -> WidgetKind.FILE
    is FontValue -> WidgetKind.FONT
    is CurveValue -> WidgetKind.CURVE
    is IntValue, is LongValue, is FloatValue, is DoubleValue, is BlockValue -> WidgetKind.NUMBER
    else -> WidgetKind.NOTE
}

private fun isRange(value: Value<*>): Boolean {
    if (value is IntRangeValue || value is LongRangeValue) return true
    return value is FloatRangeValue || value is DoubleRangeValue
}

private fun heightOf(value: Value<*>, kind: WidgetKind, font: FontRenderer, width: Int, depth: Int): Float = when (kind) {
    WidgetKind.COLOR -> 136f
    WidgetKind.CURVE -> 70f
    WidgetKind.MODE, WidgetKind.MULTI -> choiceHeight(font, "${value.name}: ", choicesOf(value), width - depth * 11)
    WidgetKind.NOTE -> noteHeight(font, sideText(value), width - depth * 11)
    WidgetKind.NUMBER -> 36f
    else -> 27f
}

private fun choiceHeight(font: FontRenderer, label: String, options: List<String>, width: Int): Float {
    var bottom = 0f
    visit(ChoiceLine(font, label, 0f, 0f, width.toFloat()), options, false) { _, _, cy ->
        val line = cy + font.FONT_HEIGHT
        if (line > bottom) bottom = line
    }
    return bottom + 12f
}

private fun noteHeight(font: FontRenderer, text: String, width: Int): Float {
    val lines = wrapLines(font, text, width.coerceAtLeast(40)).size.coerceAtLeast(1)
    return lines * (font.FONT_HEIGHT + 1f) + 8f
}

private fun choicesOf(value: Value<*>): List<String> = when (value) {
    is ListValue -> value.values.toList()
    is MultiSelectValue -> value.choices.toList()
    else -> emptyList()
}

private fun chosen(value: Value<*>, choice: String) = when (value) {
    is ListValue -> value.value.equals(choice, true)
    is MultiSelectValue -> value.isSelected(choice)
    else -> false
}

private class Piece(val value: Value<*>, val depth: Int, val kind: WidgetKind, val height: Float, val channel: Int)

private class Sheet(val font: FontRenderer, val width: Int) {
    val widgets = ArrayList<SettingWidget>()
    var cursor = 0f
}

private class ChoiceLine(val font: FontRenderer, val label: String, val x: Float, val top: Float, val right: Float)

private fun visit(line: ChoiceLine, options: List<String>, paintComma: Boolean, block: (String, Float, Float) -> Unit) {
    val font = line.font
    var cx = line.x + font.getStringWidth(line.label)
    var cy = line.top
    val indent = cx
    options.forEachIndexed { index, choice ->
        val word = font.getStringWidth(choice)
        val sep = if (index < options.lastIndex) font.getStringWidth(", ") else 0
        if (cx + word + sep > line.right && cx > indent) {
            cy += font.FONT_HEIGHT + 1
            cx = indent
        }
        block(choice, cx, cy)
        if (paintComma && sep > 0) font.drawString(", ", cx + word, cy, TEXT, false)
        cx += word + sep
    }
}

private fun numberLabel(widget: SettingWidget): String {
    val end = if (widget.channel == 0) " min" else if (widget.channel == 1) " max" else ""
    return "${widget.value.name}$end: "
}

private fun numberText(widget: SettingWidget): String = readable(amount(widget.value, widget.channel))

private fun sideText(value: Value<*>): String = when (value) {
    is TextValue -> value.value.ifBlank { "..." }
    is FileValue -> value.shortName
    is FontValue -> value.displayName
    is MutableListValue -> value.value.joinToString(", ").ifBlank { "None" }
    is Vec2Value -> "${num(value.x)}, ${num(value.y)}"
    is Vec3Value -> "${num(value.x)}, ${num(value.y)}, ${num(value.z)}"
    else -> ""
}

private fun textOf(value: Value<*>): String = when (value) {
    is Vec2Value -> "${value.x}, ${value.y}"
    is Vec3Value -> "${value.x}, ${value.y}, ${value.z}"
    is TextValue -> value.value
    else -> ""
}

private fun keyText(value: Value<*>): String {
    val bind = value as? KeyBindValue ?: return ""
    return if (listen === bind) "..." else bind.keyName
}

private fun fraction(value: Value<*>, channel: Int): Float? {
    val bounds = boundsOf(value) ?: return null
    if (!usable(bounds.first, bounds.second)) return null
    val current = amountNumber(value, channel)
    return ((current - bounds.first) / (bounds.second - bounds.first)).toFloat().coerceIn(0f, 1f)
}

private fun applyRatio(value: Value<*>, channel: Int, ratio: Float) {
    val bounds = boundsOf(value) ?: return
    if (!usable(bounds.first, bounds.second)) return
    writeNumber(value, channel, bounds.first + (bounds.second - bounds.first) * ratio)
}

private fun applyText(value: Value<*>, channel: Int, text: String) {
    when (value) {
        is TextValue -> value.set(text)
        is Vec2Value -> pairOf(text, 2)?.let { value.set(it) }
        is Vec3Value -> pairOf(text, 3)?.let { value.set(it) }
        else -> text.toDoubleOrNull()?.let { writeNumber(value, channel, it) }
    }
}

private fun writeNumber(value: Value<*>, channel: Int, raw: Double) {
    val bounds = boundsOf(value)
    val next = if (bounds != null && usable(bounds.first, bounds.second)) raw.coerceIn(bounds.first, bounds.second) else raw
    when (value) {
        is IntValue -> value.set(next.toInt())
        is LongValue -> value.set(next.toLong())
        is FloatValue -> value.set(next.toFloat())
        is DoubleValue -> value.set(next)
        is BlockValue -> value.set(next.toInt())
        is IntRangeValue -> writeIntRange(value, channel, next.toInt())
        is LongRangeValue -> writeLongRange(value, channel, next.toLong())
        is FloatRangeValue -> writeFloatRange(value, channel, next.toFloat())
        is DoubleRangeValue -> writeDoubleRange(value, channel, next)
        else -> Unit
    }
}

private fun writeIntRange(value: IntRangeValue, channel: Int, next: Int) {
    val current = value.value
    if (channel == 0) value.set(next.coerceAtMost(maxOf(current.last, next))..maxOf(current.last, next))
    else value.set(minOf(current.first, next)..next.coerceAtLeast(minOf(current.first, next)))
}

private fun writeLongRange(value: LongRangeValue, channel: Int, next: Long) {
    val current = value.value
    if (channel == 0) value.set(next.coerceAtMost(maxOf(current.last, next))..maxOf(current.last, next))
    else value.set(minOf(current.first, next)..next.coerceAtLeast(minOf(current.first, next)))
}

private fun writeFloatRange(value: FloatRangeValue, channel: Int, next: Float) {
    val current = value.value
    if (channel == 0) value.set(next.coerceAtMost(maxOf(current.endInclusive, next))..maxOf(current.endInclusive, next))
    else value.set(minOf(current.start, next)..next.coerceAtLeast(minOf(current.start, next)))
}

private fun writeDoubleRange(value: DoubleRangeValue, channel: Int, next: Double) {
    val current = value.value
    if (channel == 0) value.set(next.coerceAtMost(maxOf(current.endInclusive, next))..maxOf(current.endInclusive, next))
    else value.set(minOf(current.start, next)..next.coerceAtLeast(minOf(current.start, next)))
}

private fun amount(value: Value<*>, channel: Int): String = when (value) {
    is BlockValue -> blockName(value.value)
    is IntRangeValue -> if (channel == 0) value.value.first.toString() else value.value.last.toString()
    is LongRangeValue -> if (channel == 0) value.value.first.toString() else value.value.last.toString()
    is FloatRangeValue -> num(if (channel == 0) value.value.start.toDouble() else value.value.endInclusive.toDouble())
    is DoubleRangeValue -> num(if (channel == 0) value.value.start else value.value.endInclusive)
    else -> num(amountNumber(value, channel))
}

private fun amountNumber(value: Value<*>, channel: Int): Double = rangeNumber(value, channel) ?: scalarNumber(value)

private fun rangeNumber(value: Value<*>, channel: Int): Double? = when (value) {
    is IntRangeValue -> if (channel == 0) value.value.first.toDouble() else value.value.last.toDouble()
    is LongRangeValue -> if (channel == 0) value.value.first.toDouble() else value.value.last.toDouble()
    is FloatRangeValue -> if (channel == 0) value.value.start.toDouble() else value.value.endInclusive.toDouble()
    is DoubleRangeValue -> if (channel == 0) value.value.start else value.value.endInclusive
    else -> null
}

private fun scalarNumber(value: Value<*>): Double = when (value) {
    is IntValue -> value.value.toDouble()
    is LongValue -> value.value.toDouble()
    is FloatValue -> value.value.toDouble()
    is DoubleValue -> value.value
    is BlockValue -> value.value.toDouble()
    else -> 0.0
}

private fun boundsOf(value: Value<*>): Pair<Double, Double>? = when (value) {
    is IntValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is LongValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is FloatValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is DoubleValue -> value.minimum to value.maximum
    is BlockValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is IntRangeValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is LongRangeValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is FloatRangeValue -> value.minimum.toDouble() to value.maximum.toDouble()
    is DoubleRangeValue -> value.minimum to value.maximum
    else -> null
}

private fun usable(min: Double, max: Double) = max.isFinite() && min.isFinite() && max > min && max < 1.0e6

private fun paint(value: ColorValue, channel: Int, ratio: Float) {
    val hue = if (channel == 0) ratio else value.hueSliderY
    val sat = if (channel == 1) ratio else value.colorPickerPos.x
    val bri = if (channel == 2) ratio else 1f - value.colorPickerPos.y
    val alpha = if (channel == 3) (ratio * 255f).toInt() else (value.opacitySliderY * 255f).toInt()
    val rgb = Color(Color.HSBtoRGB(hue, sat.coerceIn(0f, 1f), bri.coerceIn(0f, 1f)))
    value.set(Color(rgb.red, rgb.green, rgb.blue, alpha.coerceIn(0, 255)))
}

private fun pairOf(text: String, size: Int): DoubleArray? {
    val parts = text.split(",").map { it.trim() }
    if (parts.size != size) return null
    val numbers = DoubleArray(size)
    for (index in parts.indices) {
        numbers[index] = parts[index].toDoubleOrNull() ?: return null
    }
    return numbers
}

private fun blockName(id: Int): String {
    val block = Block.getBlockById(id) ?: return id.toString()
    return block.localizedName.ifBlank { id.toString() }
}

private fun num(value: Double): String {
    val rounded = Math.round(value * 100.0) / 100.0
    return if (rounded % 1.0 == 0.0) rounded.toLong().toString() else rounded.toString()
}

private fun bar(x: Float, y: Float, fraction: Float, fill: Int) {
    RenderUtils.drawRect(x, y, x + span, y + 14f, HEADER)
    RenderUtils.drawRect(x + 1f, y + 1f, x + span - 1f, y + 13f, TRACK)
    val inner = (span - 4f) * fraction.coerceIn(0f, 1f)
    RenderUtils.drawRect(x + 2f, y + 2f, x + 2f + inner, y + 12f, fill)
}

private fun hueBar(x: Float, y: Float) {
    val step = span / 24f
    for (index in 0 until 24) {
        val rgb = Color.HSBtoRGB(index / 24f, 1f, 1f) or 0xFF000000.toInt()
        RenderUtils.drawRect(x + step * index, y, x + step * (index + 1), y + 20f, rgb)
    }
}

private fun satBar(x: Float, y: Float, hue: Float) {
    val step = span / 24f
    for (index in 0 until 24) {
        val rgb = Color.HSBtoRGB(hue, index / 24f, 1f) or 0xFF000000.toInt()
        RenderUtils.drawRect(x + step * index, y, x + step * (index + 1), y + 20f, rgb)
    }
}

private fun briBar(x: Float, y: Float, hue: Float, sat: Float) {
    val step = span / 24f
    for (index in 0 until 24) {
        val rgb = Color.HSBtoRGB(hue, sat, index / 24f) or 0xFF000000.toInt()
        RenderUtils.drawRect(x + step * index, y, x + step * (index + 1), y + 20f, rgb)
    }
}

private fun alphaBar(x: Float, y: Float, value: ColorValue) {
    val color = value.selectedColor()
    RenderUtils.drawRect(x, y, x + span, y + 20f, TRACK)
    RenderUtils.drawRect(x, y, x + span * value.opacitySliderY.coerceIn(0f, 1f), y + 20f, color.rgb)
}

private fun marker(x: Float, y: Float, fraction: Float) {
    val mark = x + (span - 4f) * fraction.coerceIn(0f, 1f)
    RenderUtils.drawRect(mark, y, mark + 2f, y + 20f, 0xFFFFFFFF.toInt())
}

private fun triangle(x: Float, y: Float, down: Boolean) {
    GL11.glPushMatrix()
    GL11.glDisable(GL11.GL_TEXTURE_2D)
    GL11.glEnable(GL11.GL_BLEND)
    GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
    GL11.glColor4f(0.72f, 0.73f, 0.75f, 1f)
    GL11.glBegin(GL11.GL_TRIANGLES)
    if (down) {
        GL11.glVertex2f(x, y)
        GL11.glVertex2f(x + 8f, y)
        GL11.glVertex2f(x + 4f, y + 6f)
    } else {
        GL11.glVertex2f(x, y + 6f)
        GL11.glVertex2f(x + 8f, y + 6f)
        GL11.glVertex2f(x + 4f, y)
    }
    GL11.glEnd()
    GL11.glEnable(GL11.GL_TEXTURE_2D)
    GL11.glColor4f(1f, 1f, 1f, 1f)
    GL11.glPopMatrix()
}

private var listen: KeyBindValue? = null

fun readable(text: String): String =
    text.replace(PACKAGE, "")
        .replace(ADDRESS, "")
        .replace(Regex("\\s+"), " ")
        .trim()
        .trim(',', '.', ':')

fun wrapLines(font: FontRenderer, text: String, width: Int): List<String> {
    val clean = readable(text)
    if (clean.isEmpty()) return emptyList()
    val lines = ArrayList<String>()
    var line = ""
    for (word in clean.split(' ')) {
        val next = if (line.isEmpty()) word else "$line $word"
        if (font.getStringWidth(next) > width && line.isNotEmpty()) {
            lines.add(line)
            line = word
        } else {
            line = next
        }
    }
    if (line.isNotEmpty()) lines.add(line)
    return lines
}

class TipAnchor(val mouseX: Int, val mouseY: Int, val screenWidth: Int, val screenHeight: Int)

fun drawTooltip(font: FontRenderer, text: String, anchor: TipAnchor) {
    val viewport = TooltipLayout.Viewport(0f, 0f, anchor.screenWidth.toFloat(), anchor.screenHeight.toFloat())
    val tip = TooltipLayout.measure(text, TooltipLayout.Point(anchor.mouseX, anchor.mouseY), viewport, font.FONT_HEIGHT,
        font::getStringWidth) ?: return
    drawTooltipOverlay {
        RenderUtils.drawRect(tip.x, tip.y, tip.right, tip.bottom, TOOLTIP)
        tip.lines.forEachIndexed { index, line ->
            font.drawString(line, tip.textX, tip.textY(index), TIP_TEXT, false)
        }
    }
}

fun bindKey(keyCode: Int) = if (keyCode == Keyboard.KEY_DELETE || keyCode == Keyboard.KEY_ESCAPE) Keyboard.KEY_NONE else keyCode

private var span = 180f

private class NumberBox(val barLeft: Float, val barWidth: Float, val textLeft: Float)

private fun numberBox(widget: SettingWidget, x: Float, columnWidth: Int, font: FontRenderer, shown: String): NumberBox {
    val textW = font.getStringWidth(shown) + 10
    val room = (columnWidth - widget.depth * 11 - textW - 8).coerceAtLeast(48)
    val barW = room.coerceAtMost(240).toFloat()
    return NumberBox(x, barW, x + barW + 6f)
}
private const val TEXT = 0xFFB9BBBE.toInt()
private const val HOVER = 0xFF2992DE.toInt()
private const val ENABLED = 0xFF00D600.toInt()
private const val DISABLED = 0xFFD60000.toInt()
private const val HEADER = 0xFF222222.toInt()
private const val TRACK = 0xFF1A1A1A.toInt()
private const val TREE = 0xFF3C4654.toInt()
private const val TOOLTIP = 0xF0141416.toInt()
private const val TIP_TEXT = 0xFFB9BBBE.toInt()
private val PACKAGE = Regex("\\bnet(?:\\.[A-Za-z0-9_]+)+")
private val ADDRESS = Regex("@[0-9a-fA-F]+")
