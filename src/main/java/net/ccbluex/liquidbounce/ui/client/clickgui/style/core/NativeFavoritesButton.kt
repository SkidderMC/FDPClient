package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import net.minecraft.client.gui.FontRenderer
import net.minecraft.client.gui.Gui
import org.lwjgl.input.Keyboard

internal object NativeFavoritesButton {
    private const val MARGIN = 8
    private const val WIDTH = 98
    private const val HEIGHT = 20
    private const val LABEL = "Favorites (Alt+F)"

    fun isShortcut(keyCode: Int, controlDown: Boolean): Boolean {
        if (keyCode != Keyboard.KEY_F || controlDown || Keyboard.isRepeatEvent()) return false
        return Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)
    }

    fun hovered(width: Int, height: Int, mouseX: Int, mouseY: Int) =
        mouseX in (width - MARGIN - WIDTH) until (width - MARGIN) &&
            mouseY in (height - MARGIN - HEIGHT) until (height - MARGIN)

    fun draw(font: FontRenderer, width: Int, height: Int, mouseX: Int, mouseY: Int) {
        val right = width - MARGIN
        val bottom = height - MARGIN
        val background = if (hovered(width, height, mouseX, mouseY)) 0xff383c47.toInt() else 0xff23262f.toInt()
        Gui.drawRect(right - WIDTH, bottom - HEIGHT, right, bottom, background)
        font.drawStringWithShadow(
            LABEL, (right - WIDTH / 2 - font.getStringWidth(LABEL) / 2).toFloat(),
            (bottom - (HEIGHT + font.FONT_HEIGHT) / 2).toFloat(), -1
        )
    }
}
