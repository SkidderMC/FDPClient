/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.slate

import net.ccbluex.liquidbounce.config.Value
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.ModuleManager
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.GuiClickGuiFavorites
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.minecraft.client.gui.GuiButton
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.gui.ScaledResolution
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import org.lwjgl.opengl.GL11
import java.io.IOException
import kotlin.math.ceil
import kotlin.math.floor

/** Windowed module list: category tabs, module column, and a settings panel that names every value. */
@Suppress("TooManyFunctions")
class SlateClickGui : GuiScreen() {
    private var category = Category.COMBAT
    private var selected: Module? = null
    private var moduleScroll = 0
    private var settingScroll = 0
    private var query = ""
    private var searchFocus = false
    private var binding = false
    private lateinit var favoritesButton: GuiButton

    override fun initGui() {
        favoritesButton = GuiButton(0, (width - 104).coerceAtLeast(0), (height - 24).coerceAtLeast(0), 96, 16,
            "Favorites (Alt+F)")
    }

    override fun doesGuiPauseGame() = false

    override fun drawScreen(mouseX: Int, mouseY: Int, partialTicks: Float) {
        if (mc.theWorld == null) drawRect(0, 0, width, height, 0xff141419.toInt())
        val frame = frame()
        GL11.glPushMatrix()
        val tip = try {
            GL11.glScalef(frame.scale, frame.scale, 1f)
            drawWindow(frame, frame.pointer(mouseX, mouseY))
        } finally {
            GL11.glPopMatrix()
        }
        favoritesButton.drawButton(mc, mouseX, mouseY)
        // Keep help readable in screen coordinates, even when the panel must shrink.
        if (!tip.isNullOrBlank()) drawTooltip(fontRendererObj, tip, TipAnchor(mouseX, mouseY, width, height))
        super.drawScreen(mouseX, mouseY, partialTicks)
    }

    private fun drawWindow(frame: Frame, pointer: Pointer): String? {
        val (mouseX, mouseY) = pointer.x to pointer.y
        RenderUtils.drawRoundedRect(frame.x, frame.y, frame.right, frame.bottom, 6f, BACKGROUND)
        RenderUtils.drawRoundedRect(frame.x, frame.y, frame.right, frame.y + 28f, 6f, HEADER)
        drawTabs(frame, mouseX, mouseY)
        RenderUtils.drawRect(frame.x + 188f, frame.y + 32f, frame.x + 190f, frame.bottom - 8f, DIVIDER)
        drawModules(frame, mouseX, mouseY)
        drawSearch(frame)
        val hovered = drawSettings(frame, mouseX, mouseY)
        return hovered?.let { SlateSettings.help(it) } ?: moduleAt(frame, mouseX, mouseY)?.description
    }

    override fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int) {
        if (mouseButton == 0 && favoritesButton.mousePressed(mc, mouseX, mouseY)) {
            mc.displayGuiScreen(GuiClickGuiFavorites(this))
            return
        }
        val frame = frame()
        clickWindow(frame, frame.pointer(mouseX, mouseY), mouseButton)
    }

    private fun clickWindow(frame: Frame, pointer: Pointer, mouseButton: Int) {
        val (mouseX, mouseY) = pointer.x to pointer.y
        val tab = tabAt(frame, mouseX, mouseY)
        if (tab != null) {
            category = tab
            selected = null
            moduleScroll = 0
            settingScroll = 0
            return
        }
        if (inside(mouseX, mouseY, Box(frame.x + 8f, frame.y + 34f, 172f, 14f))) {
            searchFocus = true
            return
        }
        searchFocus = false
        val module = moduleAt(frame, mouseX, mouseY)
        if (module != null) {
            if (selected == module && mouseButton == 0) module.toggle() else selected = module
            settingScroll = 0
            binding = mouseButton == 1
            return
        }
        val shown = selected
        if (shown != null && mouseX >= frame.x + 198) {
            if (inside(mouseX, mouseY, Box(frame.right - 58f, frame.y + 34f, 48f, 14f))) SlateSettings.reset(shown)
            else if (mouseY >= frame.y + 64 && mouseY <= frame.bottom - 8) {
                SlateSettings.click(shown, fontRendererObj, column(frame), Pointer(mouseX, mouseY), mouseButton)
            }
        }
    }

    override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {
        SlateSettings.release()
    }

    @Throws(IOException::class)
    override fun handleMouseInput() {
        super.handleMouseInput()
        val wheel = Mouse.getEventDWheel()
        if (wheel == 0) return
        val frame = frame()
        val pointer = frame.pointer(
            Mouse.getEventX() * width / mc.displayWidth,
            height - Mouse.getEventY() * height / mc.displayHeight - 1
        )
        if (!inside(pointer.x, pointer.y, Box(frame.x, frame.y, WINDOW_WIDTH, WINDOW_HEIGHT))) return
        val step = if (wheel > 0) 18 else -18
        if (pointer.x < frame.x + 190) moduleScroll += step else settingScroll += step
    }

    override fun keyTyped(typedChar: Char, keyCode: Int) {
        if (SlateSettings.consumeKey(typedChar, keyCode)) return
        if (keyCode == Keyboard.KEY_ESCAPE) {
            when {
                binding -> binding = false
                searchFocus -> searchFocus = false
                else -> mc.displayGuiScreen(null)
            }
            return
        }
        if (binding && selected != null) {
            selected?.keyBind = bindKey(keyCode)
            binding = false
            return
        }
        if (searchFocus) {
            typeSearch(typedChar, keyCode)
            return
        }
        if (!binding && isFavoritesShortcut(keyCode)) mc.displayGuiScreen(GuiClickGuiFavorites(this))
    }

    private fun isFavoritesShortcut(keyCode: Int): Boolean {
        if (keyCode != Keyboard.KEY_F || Keyboard.isRepeatEvent()) return false
        val altDown = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)
        return altDown && !isCtrlKeyDown() && !isShiftKeyDown()
    }

    private fun drawSearch(frame: Frame) {
        RenderUtils.drawRect(frame.x + 6f, frame.y + 32f, frame.x + 184f, frame.y + 52f, BACKGROUND)
        RenderUtils.drawRect(frame.x + 8f, frame.y + 34f, frame.x + 180f, frame.y + 48f, HEADER)
        val label = when {
            query.isNotEmpty() -> query + if (searchFocus) "_" else ""
            searchFocus -> "_"
            else -> "Search"
        }
        fontRendererObj.drawString(label, frame.x + 12, frame.y + 37, if (query.isEmpty() && !searchFocus) MUTED else TEXT, false)
    }

    private fun drawTabs(frame: Frame, mouseX: Int, mouseY: Int) {
        var x = frame.x + 198
        for (tab in Category.entries) {
            if (!tab.showMods) continue
            val label = tab.displayName
            val tabWidth = fontRendererObj.getStringWidth(label) + 16
            val hovered = inside(mouseX, mouseY, Box(x, frame.y + 6f, tabWidth.toFloat(), 16f))
            val color = if (tab == category) HOVER else if (hovered) TEXT else MUTED
            fontRendererObj.drawString(label, x + 8, frame.y + 10, color, false)
            if (tab == category) RenderUtils.drawRect(x + 8f, frame.y + 22f, x + tabWidth - 8f, frame.y + 24f, HOVER)
            x += tabWidth
        }
    }

    private fun drawModules(frame: Frame, mouseX: Int, mouseY: Int) {
        val modules = visibleModules()
        val top = listTop(frame)
        val bottom = listBottom(frame)
        val view = (bottom - top).toInt()
        moduleScroll = moduleScroll.coerceIn(-(modules.size * 18 - view).coerceAtLeast(0), 0)
        clip(frame, Box(frame.x + 6f, top, 178f, bottom - top)) {
            var y = top + moduleScroll
            for (module in modules) {
                if (y + 18f >= top && y <= bottom) drawModule(frame, module, y, mouseX, mouseY)
                y += 18f
            }
        }
    }

    private fun drawModule(frame: Frame, module: Module, y: Float, mouseX: Int, mouseY: Int) {
        val hovered = inside(mouseX, mouseY, Box(frame.x + 8f, y, 172f, 16f)) && mouseY >= listTop(frame) && mouseY <= listBottom(frame)
        if (module == selected) RenderUtils.drawRect(frame.x + 8f, y, frame.x + 180f, y + 16f, SELECTED)
        val color = when {
            module.state -> HOVER
            hovered || module == selected -> TEXT
            else -> MUTED
        }
        fontRendererObj.drawString(trim(module.name, 150), frame.x + 14, y + 4, color, false)
    }

    private fun drawSettings(frame: Frame, mouseX: Int, mouseY: Int): Value<*>? {
        val module = selected ?: return null
        val panelWidth = (frame.right - frame.x - 210f).toInt()
        val content = SlateSettings.contentHeight(module, fontRendererObj, panelWidth)
        val top = frame.y + 64f
        val bottom = frame.bottom - 8f
        settingScroll = settingScroll.coerceIn(-(content - (bottom - top)).toInt().coerceAtLeast(0), 0)
        var hovered: Value<*>? = null
        clip(frame, Box(frame.x + 196f, top, frame.right - frame.x - 204f, bottom - top)) {
            hovered = SlateSettings.draw(module, fontRendererObj, column(frame), Pointer(mouseX, mouseY), Clip(top, bottom))
        }
        paintSettingsHead(frame, module)
        return hovered
    }

    private fun paintSettingsHead(frame: Frame, module: Module) {
        RenderUtils.drawRect(frame.x + 192f, frame.y + 30f, frame.right - 6f, frame.y + 63f, BACKGROUND)
        fontRendererObj.drawString("${module.name}:", frame.x + 200, frame.y + 34, HOVER, false)
        val bind = if (binding) "..." else Keyboard.getKeyName(module.keyBind)
        fontRendererObj.drawString(bind, frame.x + 200, frame.y + 48, MUTED, false)
        fontRendererObj.drawString("Reset", frame.right - 52, frame.y + 36, TEXT, false)
    }

    private fun column(frame: Frame) = Column(frame.x + 200f, frame.y + 68f, settingScroll, (frame.right - frame.x - 210f).toInt())

    private fun tabAt(frame: Frame, mouseX: Int, mouseY: Int): Category? {
        var x = frame.x + 198
        for (tab in Category.entries) {
            if (!tab.showMods) continue
            val tabWidth = fontRendererObj.getStringWidth(tab.displayName) + 16
            if (inside(mouseX, mouseY, Box(x, frame.y + 6f, tabWidth.toFloat(), 18f))) return tab
            x += tabWidth
        }
        return null
    }

    private fun moduleAt(frame: Frame, mouseX: Int, mouseY: Int): Module? {
        val top = listTop(frame)
        val bottom = listBottom(frame)
        if (mouseY < top || mouseY > bottom) return null
        var y = top + moduleScroll
        for (module in visibleModules()) {
            if (inside(mouseX, mouseY, Box(frame.x + 8f, y, 172f, 16f))) return module
            y += 18f
        }
        return null
    }

    private fun listTop(frame: Frame) = frame.y + 54f

    private fun listBottom(frame: Frame) = frame.bottom - 8f

    private fun clip(frame: Frame, box: Box, draw: () -> Unit) {
        // Minecraft's GUI projection uses this framebuffer scale; the Slate matrix
        // contributes the fit factor, and OpenGL's scissor origin is bottom-left.
        val factor = ScaledResolution(mc).scaleFactor * frame.scale
        val left = floor(box.x * factor).toInt().coerceIn(0, mc.displayWidth)
        val right = ceil((box.x + box.width) * factor).toInt().coerceIn(left, mc.displayWidth)
        val top = ceil((box.y + box.height) * factor).toInt().coerceIn(0, mc.displayHeight)
        val bottom = floor(box.y * factor).toInt().coerceIn(0, top)
        GL11.glPushAttrib(GL11.GL_SCISSOR_BIT)
        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST)
            GL11.glScissor(left, mc.displayHeight - top, right - left, top - bottom)
            draw()
        } finally {
            GL11.glPopAttrib()
        }
    }

    private fun visibleModules(): List<Module> {
        val modules = ModuleManager.getModuleInCategory(category).sortedBy { it.name.lowercase() }
        if (query.isBlank()) return modules
        return modules.filter { it.name.contains(query, true) }
    }

    private fun frame(): Frame {
        val contentHeight = (height - FAVORITES_GUTTER).coerceAtLeast(1f)
        val availableWidth = (width - WINDOW_MARGIN * 2).coerceAtLeast(1f)
        val availableHeight = (contentHeight - WINDOW_MARGIN * 2).coerceAtLeast(1f)
        val scale = minOf(1f, availableWidth / WINDOW_WIDTH, availableHeight / WINDOW_HEIGHT)
        val x = (width / scale - WINDOW_WIDTH) / 2f
        val y = (contentHeight / scale - WINDOW_HEIGHT) / 2f
        return Frame(x, y, scale)
    }

    private fun typeSearch(typedChar: Char, keyCode: Int) {
        when (keyCode) {
            Keyboard.KEY_BACK -> if (query.isNotEmpty()) query = query.dropLast(1)
            else -> if (typedChar.code >= 32) query += typedChar
        }
        moduleScroll = 0
    }

    private fun trim(text: String, pixels: Int): String {
        val room = pixels.coerceAtLeast(8)
        if (fontRendererObj.getStringWidth(text) <= room) return text
        var end = text.length
        while (end > 1 && fontRendererObj.getStringWidth(text.substring(0, end) + "...") > room) end--
        return text.substring(0, end) + "..."
    }

    private class Frame(val x: Float, val y: Float, val scale: Float) {
        val right: Float get() = x + WINDOW_WIDTH
        val bottom: Float get() = y + WINDOW_HEIGHT

        fun pointer(mouseX: Int, mouseY: Int) =
            Pointer(floor(mouseX / scale).toInt(), floor(mouseY / scale).toInt())
    }
}

private class Box(val x: Float, val y: Float, val width: Float, val height: Float)

private fun inside(mouseX: Int, mouseY: Int, box: Box) =
    mouseX >= box.x && mouseY >= box.y && mouseX < box.x + box.width && mouseY < box.y + box.height

private const val WINDOW_WIDTH = 640f
private const val WINDOW_HEIGHT = 380f
private const val WINDOW_MARGIN = 8f
private const val FAVORITES_GUTTER = 20f

private const val BACKGROUND = 0xF0141416.toInt()
private const val HEADER = 0xFF222222.toInt()
private const val SELECTED = 0x402992DE
private const val DIVIDER = 0xFF2892DE.toInt()
private const val TEXT = 0xFFB9BBBE.toInt()
private const val MUTED = 0xFF8B8D91.toInt()
private const val HOVER = 0xFF2992DE.toInt()
