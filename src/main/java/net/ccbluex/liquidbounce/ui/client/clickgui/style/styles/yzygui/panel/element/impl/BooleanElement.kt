/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.yzygui.panel.element.impl

import net.ccbluex.liquidbounce.FDPClient
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.yzygui.category.yzyCategory
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.yzygui.panel.Panel
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.yzygui.panel.element.PanelElement
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.ccbluex.liquidbounce.config.BoolValue
import java.awt.Color

/**
 * Boolean Element - YZY GUI
 * @author opZywl
 */
class BooleanElement(
    private val element: ModuleElement,
    private val setting: BoolValue,
    parent: Panel,
    x: Int,
    y: Int,
    width: Int,
    height: Int
) : PanelElement(parent, x, y, width, height) {

    override fun drawScreen(mouseX: Int, mouseY: Int, partialTicks: Float) {
        val supported = setting.isSupported()
        val color = if (supported && setting.get()) {
            yzyCategory.of(element.module.category)?.color ?: Color(26, 26, 26)
        } else {
            Color(26, 26, 26)
        }

        RenderUtils.yzyRectangle(
            x.toFloat(), y.toFloat(),
            width.toFloat(), height.toFloat(),
            color
        )

        FDPClient.customFontManager["lato-bold-15"]?.drawString(
            setting.name,
            (x + if (supported) 1 else 11).toFloat(),
            y + (height / 4.0f) + 0.5f,
            if (supported) Color.WHITE.rgb else inactiveTextColor.rgb
        )

        if (!supported) {
            drawInactiveOverlay(x, y, width, height)
            drawInactiveMark(x + 2, y + 2)
        }
    }

    override fun mouseClicked(mouseX: Int, mouseY: Int, button: Int) {
        if (setting.isSupported() && isHovering(mouseX, mouseY)) {
            setting.toggle()
        }
    }

    override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {}

    override fun keyTyped(character: Char, code: Int) {}
}
