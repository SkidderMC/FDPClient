/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui

import net.ccbluex.liquidbounce.config.*
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.NeverloseGui.Companion.getInstance
import net.ccbluex.liquidbounce.utils.render.RenderColor.applyOpacity
import net.ccbluex.liquidbounce.utils.render.RenderColor.brighter
import net.ccbluex.liquidbounce.utils.render.RenderColor.darker
import net.ccbluex.liquidbounce.utils.render.RenderEffects.fakeCircleGlow
import net.ccbluex.liquidbounce.utils.render.RenderColor.interpolateColorC
import net.ccbluex.liquidbounce.utils.render.RenderHelper.isHovering
import net.ccbluex.liquidbounce.utils.render.RenderColor.resetColor
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.BoolSetting
import net.ccbluex.liquidbounce.utils.animations.Animation
import net.ccbluex.liquidbounce.utils.animations.Direction
import net.ccbluex.liquidbounce.utils.animations.impl.DecelerateAnimation
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.round.RoundedUtil
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.round.RoundedUtil.Companion.drawRound
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.ColorSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.FontSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.Numbersetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.RangeSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.StringsSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.TextSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.MultiSelectSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.KeyBindSetting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.settings.Vec3Setting
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.nlclickgui.RenderUtil
import net.ccbluex.liquidbounce.ui.font.Fonts
import org.lwjgl.input.Mouse
import org.lwjgl.opengl.GL11
import java.awt.Color
import java.util.function.Consumer
import java.util.stream.Collectors
import kotlin.math.abs
import kotlin.math.max

class NlModule(var NlSub: NlSub, var module: Module, var lef: Boolean) {

    companion object {
        private val INACTIVE_OVERLAY = Color(0, 0, 0, 45)
        private val INACTIVE_MARK = Color(143, 151, 163)
    }

    var x: Int = 0
    var y: Int = 0
    var w: Int = 0
    var h: Int = 0

    var leftAdd: Int = 0
    var rightAdd: Int = 0


    var posx: Int
    var posy: Int = 0

    private var layoutY: Int = 0
    private var cardWidth: Float = 160f

    var height: Int = 0

    var downwards: MutableList<Downward<*>> = ArrayList<Downward<*>>()

    var scrollY: Int = 0

    private var toggleXPosition = 0f
    private var hoveredTooltipText: String? = null
    private var toggleYPosition = 0f

    var toggleAnimation: Animation = DecelerateAnimation(225, 1.0, Direction.BACKWARDS)

    var HoveringAnimation: Animation = DecelerateAnimation(225, 1.0, Direction.BACKWARDS)


    init {
        this.posx = if (lef) 0 else 170
        for (setting in module.values) {
            buildDownward(setting)?.let { this.downwards.add(it) }
        }
    }

    fun buildDownward(setting: Value<*>): Downward<*>? = when (setting) {
        is BoolValue -> BoolSetting(setting, this)
        is FloatValue, is IntValue, is BlockValue -> Numbersetting(setting, this)
        is FloatRangeValue, is IntRangeValue -> RangeSetting(setting, this)
        is ListValue -> StringsSetting(setting, this)
        is ColorValue -> ColorSetting(setting, this)
        is TextValue -> TextSetting(setting, this)
        is FileValue -> FileSetting(setting, this)
        is FontValue -> FontSetting(setting, this)
        is MultiSelectValue -> MultiSelectSetting(setting, this)
        is KeyBindValue -> KeyBindSetting(setting, this)
        is Vec3Value -> Vec3Setting(setting, this)
        is CurveValue -> CurveSetting(setting, this)
        is Configurable -> GroupDownward(setting, this)
        else -> null
    }

    /**
     * Structural visibility is controlled by shouldDisplay(); support only controls editability.
     */
    fun isVisible(downward: Downward<*>): Boolean =
        downward.setting.shouldDisplay() && (downward !is GroupDownward || downward.hasVisibleContent())

    fun calcHeight(): Int {
        var h = 30
        for (downward in downwards) {
            if (isVisible(downward)) {
                h += downward.rowHeight()
            }
        }
        if (downwards.isEmpty()) {
            h += 20
        }
        return h
    }


    fun setLayout(cardStartX: Float, layoutY: Int, cardWidth: Float, panelX: Int) {
        this.cardWidth = cardWidth
        this.layoutY = layoutY
        this.posx = (cardStartX - (panelX + 95)).toInt()
    }


    fun calcY(): Int {
        return layoutY
    }

    fun draw(mx: Int, my: Int) {
        posy = calcY()
        height = calcHeight()

        val cardStartX = (x + 95 + posx).toFloat()
        val cardStartY = y + posy + scrollY + NeverloseGui.HEADER_HEIGHT + 10

        toggleXPosition = cardStartX + cardWidth - 22f
        toggleYPosition = (cardStartY + 6).toFloat()

        drawRound(
            cardStartX,
            cardStartY.toFloat(),
            cardWidth,
            calcHeight().toFloat(),
            2f,
            if (getInstance().light) Color(245, 245, 245) else Color(3, 13, 26)
        )

        Fonts.Nl.Nl_18.Nl_18.drawString(
            module.name,
            (cardStartX + 5f),
            (cardStartY + 5).toFloat(),
            if (getInstance().light) Color(95, 95, 95).rgb else -1
        )

        drawRound(
            (cardStartX + 5f),
            (cardStartY + 15).toFloat(),
            cardWidth - 10f,
            0.7f,
            0f,
            if (getInstance().light) Color(213, 213, 213) else Color(9, 21, 34)
        )


        val toggleX = toggleXPosition
        val toggleY = toggleYPosition

        HoveringAnimation.direction = if (isHovering(
                toggleX,
                toggleY - 1,
                16f,
                6.5f,
                mx,
                my
            )
        ) Direction.FORWARDS else Direction.BACKWARDS


        hoveredTooltipText = null
        var cheigt = 42
        for (downward in downwards) {
            if (!isVisible(downward)) continue

            downward.setX(posx)
            downward.setY(calcY() + cheigt)
            val rowH = downward.rowHeight()

            updateHoveredTooltip(downward, mx, my)
            downward.draw(mx, my)
            drawUnsupportedState(downward)
            cheigt += rowH
        }
        rendertoggle()

        hoveredTooltipText?.let { drawDescriptionTooltip(it, mx, my) }

        if (downwards.isEmpty()) {
            Fonts.Nl.Nl_22.Nl_22!!.drawString(
                "No settings.",
                x + 100 + posx,
                y + posy + scrollY + NeverloseGui.HEADER_HEIGHT + 42,
                if (getInstance().light) Color(95, 95, 95).rgb else -1
            )
        }
    }

    private fun visibleRowHeight(downward: Downward<*>): Int =
        if (downward is GroupDownward) GroupDownward.HEADER_ROW else downward.rowHeight()

    private fun updateHoveredTooltip(downward: Downward<*>, mx: Int, my: Int) {
        val rowHeight = visibleRowHeight(downward)
        val rowX = getInstance().x + 100 + downward.x
        val rowY = (getInstance().y + (downward.y + scrollY).toInt() + 50).toFloat()
        val indent = (downward.x - posx).coerceAtLeast(0f)
        val rowWidth = (cardWidth - 10f - indent).coerceAtLeast(0f)

        val unsupportedReason = downward.setting.unsupportedReason
        val isHovered = isHovering(rowX, rowY, rowWidth, rowHeight.toFloat(), mx, my)
        if (isHovered || (unsupportedReason != null && downward.hasKeyboardFocus())) {
            hoveredTooltipText = unsupportedReason ?: downward.setting.description
        }
    }

    private fun drawUnsupportedState(downward: Downward<*>) {
        if (downward.setting.isSupported()) return

        val rowHeight = visibleRowHeight(downward)
        val rowX = getInstance().x + 100 + downward.x
        val rowY = (getInstance().y + (downward.y + scrollY).toInt() + 50).toFloat()
        val indent = (downward.x - posx).coerceAtLeast(0f)
        val rowWidth = (cardWidth - 10f - indent).coerceAtLeast(0f)
        RoundedUtil.drawRound(rowX, rowY, rowWidth, rowHeight.toFloat(), 1.5f, INACTIVE_OVERLAY)

        val iconX = rowX + rowWidth - 9f
        val iconY = rowY + (rowHeight - 7f) / 2f
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT or GL11.GL_LINE_BIT or GL11.GL_CURRENT_BIT)
        RenderUtil.startRender()
        GL11.glEnable(GL11.GL_LINE_SMOOTH)
        GL11.glLineWidth(1f)
        RenderUtil.color(INACTIVE_MARK)
        GL11.glBegin(GL11.GL_LINE_LOOP)
        GL11.glVertex2f(iconX + 3.5f, iconY + 0.5f)
        GL11.glVertex2f(iconX + 5.6f, iconY + 1.4f)
        GL11.glVertex2f(iconX + 6.5f, iconY + 3.5f)
        GL11.glVertex2f(iconX + 5.6f, iconY + 5.6f)
        GL11.glVertex2f(iconX + 3.5f, iconY + 6.5f)
        GL11.glVertex2f(iconX + 1.4f, iconY + 5.6f)
        GL11.glVertex2f(iconX + 0.5f, iconY + 3.5f)
        GL11.glVertex2f(iconX + 1.4f, iconY + 1.4f)
        GL11.glEnd()
        GL11.glBegin(GL11.GL_LINES)
        GL11.glVertex2f(iconX + 2f, iconY + 2f)
        GL11.glVertex2f(iconX + 5f, iconY + 5f)
        GL11.glEnd()
        RenderUtil.stopRender()
        GL11.glPopAttrib()
    }

    fun rendertoggle() {
        val darkRectColor = Color(29, 29, 39, 255)

        val darkRectHover = brighter(darkRectColor, .8f)

        val accentCircle = darker(NeverloseGui.neverlosecolor, .5f)


        toggleAnimation.direction = if (module.state) Direction.FORWARDS else Direction.BACKWARDS

        drawRound(
            toggleXPosition, toggleYPosition, 16f, 4.5f,
            2f, interpolateColorC(applyOpacity(darkRectHover, .5f), accentCircle, toggleAnimation.output.toFloat())
        )

        fakeCircleGlow(
            toggleXPosition + 3 + ((11) * toggleAnimation.output).toFloat(),
            toggleYPosition + 2, 6f, Color.BLACK, .3f
        )

        resetColor()

        drawRound(
            toggleXPosition + ((11) * toggleAnimation.output).toFloat(),
            toggleYPosition - 1,
            6.5f,
            6.5f,
            3f,
            if (module.state) NeverloseGui.neverlosecolor else if (getInstance().light) Color(
                255,
                255,
                255
            ) else Color(
                (68 - (28 * HoveringAnimation.output)).toInt(),
                (82 + (44 * HoveringAnimation.output)).toInt(),
                (87 + (83 * HoveringAnimation.output)).toInt()
            )
        )
    }

    private fun drawDescriptionTooltip(text: String, mx: Int, my: Int) {
        val width = Fonts.Nl_15.stringWidth(text) + 6
        val height = Fonts.Nl_15.height + 4
        val tipX = (mx + 8).toFloat()
        val tipY = (my - height - 2).toFloat()
        RenderUtil.drawRoundedRect(
            tipX, tipY, width.toFloat(), height.toFloat(), 2f,
            Color(0, 5, 19).rgb, 1f, Color(13, 24, 35).rgb
        )
        Fonts.Nl_15.drawString(text, tipX + 3f, tipY + 2f, Color.WHITE.rgb)
    }

    fun keyTyped(typedChar: Char, keyCode: Int) {
        downwards.forEach { downward ->
            if (isVisible(downward) && downward.setting.isSupported()) {
                downward.keyTyped(typedChar, keyCode)
            }
        }
    }

    fun released(mx: Int, my: Int, mb: Int) {
        downwards.filter(::isVisible).forEach { it.mouseReleased(mx, my, mb) }
    }

    fun click(mx: Int, my: Int, mb: Int) {
        if (my < y + NeverloseGui.HEADER_HEIGHT || my >= y + h) return

        downwards.filter(::isVisible).forEach { downward ->
            if (downward.setting.isSupported() || downward is GroupDownward) {
                downward.mouseClicked(mx, my, mb)
            }
        }

        if (isHovering(
                toggleXPosition,
                toggleYPosition - 1,
                16f,
                6.5f,
                mx,
                my
            ) && mb == 0
        ) {
            module.toggle()
        }
    }

    private class FileSetting(setting: FileValue, moduleRender: NlModule) : Downward<FileValue>(setting, moduleRender) {

        override fun draw(mouseX: Int, mouseY: Int) {
            val gui = NeverloseGui.getInstance()
            val mainx = gui.x
            val mainy = gui.y
            val textY = (y + getScrollY()).toInt()

            Fonts.Nl_16.drawString(
                setting.name,
                (mainx + 100 + x),
                (mainy + textY + 57).toFloat(),
                if (gui.light) Color(95, 95, 95).rgb else -1
            )

            val display = setting.shortName
            val stringWidth = Fonts.Nl_15.stringWidth(display) + 6

            RenderUtil.drawRoundedRect(
                (mainx + 170 + x),
                (mainy + textY + 54).toFloat(),
                max(80, stringWidth).toFloat(),
                14f,
                2f,
                if (gui.light) Color(255, 255, 255).rgb else Color(0, 5, 19).rgb,
                1f,
                Color(13, 24, 35).rgb
            )

            Fonts.Nl_15.drawString(
                display,
                mainx + 174 + x,
                (mainy + textY + 59).toFloat(),
                if (gui.light) Color(95, 95, 95).rgb else -1
            )
        }

        override fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int) {
            val gui = NeverloseGui.getInstance()
            val boxX = (gui.x + 170 + x)
            val boxY = (gui.y + (y + getScrollY()).toInt() + 54).toFloat()

            val display = setting.shortName
            val stringWidth = Fonts.Nl_15.stringWidth(display) + 6
            val boxWidth = max(80, stringWidth).toFloat()

            if (mouseButton == 0 && RenderUtil.isHovering(boxX, boxY, boxWidth, 14f, mouseX, mouseY)) {
                setting.openDialog()
            }
        }

        override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {}
    }

    private class CurveSetting(setting: CurveValue, moduleRender: NlModule) :
        Downward<CurveValue>(setting, moduleRender) {

        private val graphWidth = 80f
        private val graphHeight = 14f
        private var draggingPoint = -1

        private fun graphX(): Float = (NeverloseGui.getInstance().x + 170 + x)

        private fun graphY(): Float =
            (NeverloseGui.getInstance().y + (y + getScrollY()).toInt() + 54).toFloat()

        override fun draw(mouseX: Int, mouseY: Int) {
            val gui = NeverloseGui.getInstance()
            val mainx = gui.x
            val mainy = gui.y
            val textY = (y + getScrollY()).toInt()

            Fonts.Nl_16.drawString(
                setting.name,
                (mainx + 100 + x),
                (mainy + textY + 57).toFloat(),
                if (gui.light) Color(95, 95, 95).rgb else -1
            )

            val gx = graphX()
            val gy = graphY()

            RenderUtil.drawRoundedRect(
                gx,
                gy,
                graphWidth,
                graphHeight,
                2f,
                if (gui.light) Color(255, 255, 255).rgb else Color(0, 5, 19).rgb,
                1f,
                Color(13, 24, 35).rgb
            )

            if (draggingPoint != -1) {
                if (!setting.isSupported() || !Mouse.isButtonDown(0)) {
                    draggingPoint = -1
                } else {
                    val ratio = 1f - ((mouseY - gy) / graphHeight)
                    setting.setPoint(draggingPoint, ratio.toDouble())
                }
            }
            val lineColor = NeverloseGui.neverlosecolor.rgb
            val samples = 32
            var prevX = gx
            var prevY = gy + (1f - setting.sample(0f)) * graphHeight
            for (s in 1..samples) {
                val t = s.toFloat() / samples
                val curX = gx + t * graphWidth
                val curY = gy + (1f - setting.sample(t)) * graphHeight
                RenderUtil.drawRoundedRect(
                    prevX,
                    prevY - 0.5f,
                    curX,
                    curY + 0.5f,
                    0f,
                    lineColor
                )
                prevX = curX
                prevY = curY
            }

            val count = setting.pointCount
            val dotColor = if (gui.light) Color(95, 95, 95).rgb else -1
            for (i in 0 until count) {
                val px = if (count <= 1) gx else gx + (i.toFloat() / (count - 1)) * graphWidth
                val py = gy + (1f - setting.getPoint(i).toFloat()) * graphHeight
                RenderUtil.drawRoundedRect(
                    px - 1.5f,
                    py - 1.5f,
                    px + 1.5f,
                    py + 1.5f,
                    1.5f,
                    dotColor
                )
            }
        }

        override fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int) {
            if (mouseButton != 0) return
            val gx = graphX()
            val gy = graphY()
            if (!RenderUtil.isHovering(gx, gy, graphWidth, graphHeight, mouseX, mouseY)) return

            val count = setting.pointCount
            if (count <= 0) return

            var nearest = 0
            var nearestDist = Float.MAX_VALUE
            for (i in 0 until count) {
                val px = if (count <= 1) gx else gx + (i.toFloat() / (count - 1)) * graphWidth
                val dist = abs(px - mouseX)
                if (dist < nearestDist) {
                    nearestDist = dist
                    nearest = i
                }
            }

            draggingPoint = nearest
            val ratio = 1f - ((mouseY - gy) / graphHeight)
            setting.setPoint(nearest, ratio.toDouble())
        }

        override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {
            draggingPoint = -1
        }
    }

    private class GroupDownward(setting: Configurable, moduleRender: NlModule) :
        Downward<Configurable>(setting, moduleRender) {

        companion object {
            const val HEADER_ROW = 20
        }

        private val children = ArrayList<Downward<*>>()

        init {
            setting.values.forEach { v ->
                moduleRender.buildDownward(v)?.let { children.add(it) }
            }
        }

        private fun activeChildren() = children.filter { moduleRender.isVisible(it) }

        fun hasVisibleContent(): Boolean = activeChildren().isNotEmpty()

        override fun rowHeight(): Int {
            var h = HEADER_ROW
            if (setting.groupExpanded) {
                for (child in activeChildren()) h += child.rowHeight()
            }
            return h
        }

        private fun layoutChildren() {
            var offset = HEADER_ROW
            for (child in activeChildren()) {
                child.setX((x + 6).toInt())
                child.setY(y.toInt() + offset)
                offset += child.rowHeight()
            }
        }

        override fun draw(mouseX: Int, mouseY: Int) {
            val gui = NeverloseGui.getInstance()
            val mainx = gui.x
            val mainy = gui.y
            val textY = (y + getScrollY()).toInt()

            val label = (if (setting.groupExpanded) "- " else "+ ") + setting.name
            Fonts.Nl_16.drawString(
                label,
                (mainx + 100 + x),
                (mainy + textY + 57).toFloat(),
                if (gui.light) Color(120, 120, 120).rgb else NeverloseGui.neverlosecolor.rgb
            )

            if (setting.groupExpanded) {
                layoutChildren()
                for (child in activeChildren()) {
                    moduleRender.updateHoveredTooltip(child, mouseX, mouseY)
                    child.draw(mouseX, mouseY)
                    moduleRender.drawUnsupportedState(child)
                }
            }
        }

        override fun mouseClicked(mouseX: Int, mouseY: Int, mouseButton: Int) {
            val gui = NeverloseGui.getInstance()
            val rowTop = (gui.y + (y + getScrollY()).toInt() + 54).toFloat()
            if (mouseButton == 0 && RenderUtil.isHovering((gui.x + 100 + x), rowTop, 150f, 16f, mouseX, mouseY)) {
                setting.groupExpanded = !setting.groupExpanded
                return
            }
            if (setting.groupExpanded) {
                layoutChildren()
                for (child in activeChildren()) {
                    if (child.setting.isSupported() || child is GroupDownward) {
                        child.mouseClicked(mouseX, mouseY, mouseButton)
                    }
                }
            }
        }

        override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {
            layoutChildren()
            for (child in activeChildren()) child.mouseReleased(mouseX, mouseY, state)
        }

        override fun keyTyped(typedChar: Char, keyCode: Int) {
            if (!setting.groupExpanded) return
            for (child in activeChildren()) {
                if (child.setting.isSupported()) child.keyTyped(typedChar, keyCode)
            }
        }
    }
}
