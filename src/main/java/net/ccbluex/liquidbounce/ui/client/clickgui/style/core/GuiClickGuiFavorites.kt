package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import net.ccbluex.liquidbounce.features.module.ModuleManager
import net.minecraft.client.gui.FontRenderer
import net.minecraft.client.gui.Gui
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.gui.GuiTextField
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import java.text.Normalizer
import java.util.Locale

/** A theme-independent palette that changes only a module's pin, never its state. */
internal class GuiClickGuiFavorites(private val parent: GuiScreen) : GuiScreen() {
    private var search: GuiTextField? = null
    private var filterFocused = false
    private val palette = PaletteState()

    override fun initGui() {
        Keyboard.enableRepeatEvents(true)
        val previousQuery = search?.text.orEmpty()
        val box = bounds
        search = GuiTextField(0, fontRendererObj, box.x + PAD, box.y + SEARCH_Y, (box.w - PAD * 2).coerceAtLeast(1), 18)
            .apply {
                setMaxStringLength(80)
                text = previousQuery
                isFocused = !filterFocused
            }
        palette.catalog = ModuleManager.asSequence()
            .filter { it.category.showMods }
            .map { module ->
                val label = module.spacedName
                Entry(module.name, label, normalize(label + " " + module.name + " " + module.aliases.joinToString(" ")))
            }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
            .toList()
        palette.rebuild(previousQuery, box.capacity)
    }

    override fun doesGuiPauseGame() = false

    override fun onGuiClosed() {
        Keyboard.enableRepeatEvents(false)
    }

    override fun updateScreen() {
        search?.updateCursorCounter()
    }

    override fun drawScreen(mouseX: Int, mouseY: Int, partialTicks: Float) {
        if (mc.theWorld == null) drawRect(0, 0, width, height, SCREEN) else drawDefaultBackground()
        val box = bounds
        PalettePainter(fontRendererObj, box, Pointer(mouseX, mouseY)).draw(palette, filterFocused)
        search?.drawTextBox()
        if (search?.text.isNullOrEmpty() && search?.isFocused != true) {
            fontRendererObj.drawString("Find a module", box.x + PAD + 5, box.y + SEARCH_Y + 5, MUTED)
        }
    }

    override fun keyTyped(typedChar: Char, keyCode: Int) {
        if (keyCode in SINGLE_PRESS_KEYS && Keyboard.isRepeatEvent()) return
        when {
            keyCode == Keyboard.KEY_ESCAPE -> mc.displayGuiScreen(parent)
            keyCode == Keyboard.KEY_F && isCtrlKeyDown() -> focusFilter(false)
            keyCode == Keyboard.KEY_TAB -> focusFilter(!filterFocused)
            keyCode == Keyboard.KEY_SPACE && filterFocused -> applyFilter(!palette.onlyFavorites)
            keyCode == Keyboard.KEY_UP -> palette.select(palette.selected - 1, bounds.capacity)
            keyCode == Keyboard.KEY_DOWN -> palette.select(palette.selected + 1, bounds.capacity)
            keyCode in ENTER_KEYS -> palette.togglePin(search?.text.orEmpty(), bounds.capacity)
            else -> search?.updatedQuery(typedChar, keyCode)?.let { palette.rebuild(it, bounds.capacity) }
        }
    }

    private fun focusFilter(focused: Boolean) {
        filterFocused = focused
        search?.isFocused = !focused
    }

    override fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int) {
        if (mouseButton != 0) return
        val box = bounds
        val filterX = box.x + PAD
        val filterY = box.y + FILTER_Y
        val pointer = Pointer(mouseX, mouseY)
        when {
            pointer.inRect(filterX, filterY, CHIP_WIDTH, CHIP_HEIGHT) -> applyFilter(false)
            pointer.inRect(filterX + CHIP_WIDTH + CHIP_GAP, filterY, CHIP_WIDTH, CHIP_HEIGHT) ->
                applyFilter(true)
            box.containsList(pointer) -> palette.clickResult(box, pointer, search?.text.orEmpty())
            else -> {
                focusFilter(false)
                search?.mouseClicked(mouseX, mouseY, mouseButton)
            }
        }
    }

    override fun handleMouseInput() {
        super.handleMouseInput()
        val wheel = Mouse.getEventDWheel()
        if (wheel == 0) return
        val box = bounds
        val x = Mouse.getEventX() * width / mc.displayWidth
        val y = height - Mouse.getEventY() * height / mc.displayHeight - 1
        if (!box.containsList(Pointer(x, y))) return
        palette.scrollBy(if (wheel < 0) 3 else -3, box.capacity)
    }

    private fun applyFilter(onlyPinned: Boolean) {
        focusFilter(true)
        if (palette.onlyFavorites == onlyPinned) return
        palette.onlyFavorites = onlyPinned
        palette.rebuild(search?.text.orEmpty(), bounds.capacity)
    }

    private val bounds: Bounds
        get() {
            val w = (width - PAD * 2).coerceIn(1, 352)
            val h = (height - PAD * 2).coerceIn(1, 272)
            return Bounds((width - w) / 2, (height - h) / 2, w, h)
        }

    private data class Entry(val name: String, val label: String, val searchKey: String)

    private class PaletteState {
        var onlyFavorites = true
        var catalog = emptyList<Entry>()
        var pins = emptySet<String>()
            private set
        var results = emptyList<Entry>()
            private set
        var selected = 0
            private set
        var scroll = 0
            private set
        var saveFailed = false
            private set

        fun rebuild(text: String, capacity: Int) {
            val previousName = results.getOrNull(selected)?.name
            val query = normalize(text).split(' ').filter(String::isNotBlank)
            pins = ClickGuiFavorites.snapshot().toHashSet()
            results = catalog.filter { row ->
                (!onlyFavorites || row.name in pins) && query.all { row.searchKey.contains(it) }
            }.sortedBy { it.name !in pins }
            val matchingSelection = results.indexOfFirst { it.name == previousName }
            select(if (matchingSelection >= 0) matchingSelection else selected, capacity)
        }

        fun togglePin(query: String, capacity: Int) {
            if (capacity == 0) return
            val row = results.getOrNull(selected) ?: return
            saveFailed = !ClickGuiFavorites.toggle(row.name)
            if (!saveFailed) rebuild(query, capacity)
        }

        fun clickResult(box: Bounds, pointer: Pointer, query: String) {
            val index = scroll + (pointer.y - box.listTop) / ROW_HEIGHT
            if (index !in results.indices) return
            select(index, box.capacity)
            if (pointer.x >= box.right - PAD - PIN_WIDTH) togglePin(query, box.capacity)
        }

        fun select(index: Int, capacity: Int) {
            if (capacity == 0) return
            selected = index.coerceIn(0, results.lastIndex.coerceAtLeast(0))
            if (selected < scroll) scroll = selected
            if (selected >= scroll + capacity) scroll = selected - capacity + 1
            scroll = scroll.coerceIn(0, maxScroll(capacity))
        }

        fun scrollBy(delta: Int, capacity: Int) {
            if (capacity == 0 || results.isEmpty()) return
            scroll = (scroll + delta).coerceIn(0, maxScroll(capacity))
            selected = selected.coerceIn(scroll, (scroll + capacity - 1).coerceAtMost(results.lastIndex))
        }

        private fun maxScroll(capacity: Int) = (results.size - capacity).coerceAtLeast(0)
    }

    private class PalettePainter(private val font: FontRenderer, private val box: Bounds, private val pointer: Pointer) {
        fun draw(palette: PaletteState, filterFocused: Boolean) {
            Gui.drawRect(box.x, box.y, box.right, box.bottom, PANEL)
            font.drawStringWithShadow("Module favorites", (box.x + PAD).toFloat(), (box.y + PAD).toFloat(), TEXT)
            drawFilter(palette, filterFocused)
            drawResults(palette)
            val hint = if (palette.saveFailed) "Could not save this pin. Try again." else "Up/Down: select   Enter: pin/unpin   Esc: back"
            font.drawString(trim(hint, box.w - PAD * 2), box.x + PAD, box.bottom - 15, if (palette.saveFailed) ERROR else MUTED)
        }

        private fun drawFilter(palette: PaletteState, filterFocused: Boolean) {
            val y = box.y + FILTER_Y
            val x = box.x + PAD
            drawChip(x, y, "All", !palette.onlyFavorites, filterFocused)
            drawChip(x + CHIP_WIDTH + CHIP_GAP, y, "Favorites", palette.onlyFavorites, filterFocused)
            val summary = palette.results.size.toString() + if (palette.results.size == 1) " module" else " modules"
            val summaryX = box.right - PAD - font.getStringWidth(summary)
            if (summaryX > x + CHIP_WIDTH * 2 + CHIP_GAP) font.drawString(summary, summaryX, y + 4, MUTED)
        }

        private fun drawChip(x: Int, y: Int, label: String, active: Boolean, filterFocused: Boolean) {
            val fill = when {
                active -> ACCENT_DARK
                pointer.inRect(x, y, CHIP_WIDTH, CHIP_HEIGHT) -> HOVER
                else -> ROW
            }
            if (active && filterFocused) Gui.drawRect(x - 1, y - 1, x + CHIP_WIDTH + 1, y + CHIP_HEIGHT + 1, ACCENT)
            Gui.drawRect(x, y, x + CHIP_WIDTH, y + CHIP_HEIGHT, fill)
            centerText(label, x + CHIP_WIDTH / 2, y + 4, if (active) TEXT else MUTED)
        }

        private fun drawResults(palette: PaletteState) {
            if (box.capacity == 0) return
            if (palette.results.isEmpty()) {
                val message = if (palette.onlyFavorites) "No matching pins. Try All." else "No matching modules."
                font.drawString(trim(message, box.w - PAD * 2), box.x + PAD, box.listTop + 4, MUTED)
                return
            }
            val last = (palette.scroll + box.capacity).coerceAtMost(palette.results.size)
            for (index in palette.scroll until last) drawRow(palette, index)
        }

        private fun drawRow(palette: PaletteState, index: Int) {
            val row = palette.results[index]
            val top = box.listTop + (index - palette.scroll) * ROW_HEIGHT
            val pinX = box.right - PAD - PIN_WIDTH
            val color = when {
                index == palette.selected -> ACCENT_DARK
                pointer.inRect(box.x + PAD, top, box.w - PAD * 2, ROW_HEIGHT) -> HOVER
                else -> ROW
            }
            Gui.drawRect(box.x + PAD, top, box.right - PAD, top + ROW_HEIGHT - 1, color)
            font.drawString(trim(row.label, pinX - box.x - PAD - 10), box.x + PAD + 5, top + 5, TEXT)
            if (pointer.inRect(pinX, top, PIN_WIDTH, ROW_HEIGHT)) {
                Gui.drawRect(pinX, top + 1, box.right - PAD - 1, top + ROW_HEIGHT - 2, HOVER)
            }
            val pinned = row.name in palette.pins
            centerText(if (pinned) "Unpin" else "Pin", pinX + PIN_WIDTH / 2, top + 5, if (pinned) ACCENT else MUTED)
        }

        private fun trim(text: String, width: Int): String = font.trimStringToWidth(text, width.coerceAtLeast(0))

        private fun centerText(text: String, center: Int, y: Int, color: Int) {
            font.drawStringWithShadow(text, center - font.getStringWidth(text) / 2F, y.toFloat(), color)
        }
    }

    private data class Pointer(val x: Int, val y: Int) {
        fun inRect(left: Int, top: Int, w: Int, h: Int): Boolean =
            x in left until left + w && y in top until top + h
    }

    private data class Bounds(val x: Int, val y: Int, val w: Int, val h: Int) {
        val right = x + w
        val bottom = y + h
        val listTop = y + LIST_Y
        val capacity = ((bottom - 21 - listTop) / ROW_HEIGHT).coerceAtLeast(0)

        fun containsList(pointer: Pointer): Boolean =
            pointer.inRect(x + PAD, listTop, w - PAD * 2, capacity * ROW_HEIGHT)
    }

    private companion object {
        const val PAD = 10
        const val SEARCH_Y = 29
        const val FILTER_Y = 53
        const val LIST_Y = 75
        const val ROW_HEIGHT = 19
        const val PIN_WIDTH = 42
        const val CHIP_WIDTH = 67
        const val CHIP_HEIGHT = 17
        const val CHIP_GAP = 4
        const val SCREEN = 0xff141419.toInt()
        const val PANEL = 0xff20242d.toInt()
        const val ROW = 0xff272d38.toInt()
        const val HOVER = 0xff354051.toInt()
        const val ACCENT_DARK = 0xff30445d.toInt()
        const val ACCENT = 0xff9dceff.toInt()
        const val TEXT = 0xfff3f5f9.toInt()
        const val MUTED = 0xffaeb9c9.toInt()
        const val ERROR = 0xffff9b9b.toInt()
        val ENTER_KEYS = intArrayOf(Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER)
        val SINGLE_PRESS_KEYS = intArrayOf(Keyboard.KEY_RETURN, Keyboard.KEY_NUMPADENTER, Keyboard.KEY_TAB, Keyboard.KEY_ESCAPE)
        val DIACRITICS = Regex("\\p{M}+")

        fun normalize(value: String): String =
            Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD).replace(DIACRITICS, "")
    }
}

private fun GuiTextField.updatedQuery(typedChar: Char, keyCode: Int): String? {
    val previousQuery = text
    return if (textboxKeyTyped(typedChar, keyCode) && text != previousQuery) text else null
}
