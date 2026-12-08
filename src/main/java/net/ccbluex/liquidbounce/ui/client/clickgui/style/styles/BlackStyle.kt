/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles

import net.ccbluex.liquidbounce.config.*
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule.scale
import net.ccbluex.liquidbounce.features.module.modules.exploit.packetdebugger.PacketCatalog
import net.ccbluex.liquidbounce.features.module.modules.exploit.packetdebugger.PacketFilter
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.ui.client.clickgui.ClickGui.clamp
import net.ccbluex.liquidbounce.ui.client.clickgui.Panel
import net.ccbluex.liquidbounce.ui.client.clickgui.ClickGui
import net.ccbluex.liquidbounce.ui.client.clickgui.elements.ButtonElement
import net.ccbluex.liquidbounce.ui.client.clickgui.elements.ModuleElement
import net.ccbluex.liquidbounce.ui.client.clickgui.style.Style
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.SliderMath
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.PacketFilterList
import net.ccbluex.liquidbounce.ui.font.AWTFontRenderer.Companion.assumeNonVolatile
import net.ccbluex.liquidbounce.ui.font.Fonts.fontSemibold35
import net.ccbluex.liquidbounce.utils.block.BlockUtils.getBlockName
import net.ccbluex.liquidbounce.utils.extensions.component1
import net.ccbluex.liquidbounce.utils.extensions.component2
import net.ccbluex.liquidbounce.utils.extensions.lerpWith
import net.ccbluex.liquidbounce.utils.render.ColorUtils
import net.ccbluex.liquidbounce.utils.render.ColorUtils.blendColors
import net.ccbluex.liquidbounce.utils.render.ColorUtils.withAlpha
import net.ccbluex.liquidbounce.utils.render.*
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawBorderedRect
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawFilledCircle
import net.ccbluex.liquidbounce.utils.render.RenderPrimitives.drawRect
import net.ccbluex.liquidbounce.utils.render.RenderTexture.drawTexture
import net.ccbluex.liquidbounce.utils.render.RenderTexture.updateTextureCache
import net.ccbluex.liquidbounce.utils.ui.EditableText
import net.minecraft.client.gui.ScaledResolution
import net.minecraft.util.StringUtils
import net.minecraftforge.fml.relauncher.Side
import net.minecraftforge.fml.relauncher.SideOnly
import org.lwjgl.input.Keyboard
import org.lwjgl.opengl.GL11
import java.awt.Color
import kotlin.math.abs
import kotlin.math.roundToInt

@SideOnly(Side.CLIENT)
@Suppress("TooManyFunctions") // One renderer per ClickGUI surface, plus the flyout interaction helpers.
object BlackStyle : Style() {
    private var bindingValue: KeyBindValue? = null
    private var hoveredSettingsReason: String? = null
    private val packetLists = mutableMapOf<PacketFilter, PacketFilterList>()

    private val unsupportedOverlayColor = Color(0, 0, 0, 72).rgb
    private val unsupportedMarkColor = Color(170, 170, 170, 230)
    private val unsupportedMarkHoleColor = Color(20, 20, 20)

    fun captureKey(keyCode: Int): Boolean {
        val value = bindingValue ?: return false
        if (!value.isSupported()) {
            bindingValue = null
            return false
        }

        value.set(if (keyCode == Keyboard.KEY_ESCAPE) Keyboard.KEY_NONE else keyCode)
        bindingValue = null
        return true
    }

    fun resetSettingsHover() {
        hoveredSettingsReason = null
    }

    fun drawSettingsHoverText(mouseX: Int, mouseY: Int) {
        hoveredSettingsReason?.takeIf { it.isNotBlank() }?.let { drawHoverText(mouseX, mouseY, it) }
    }

    fun handleSettingsScroll(mouseX: Int, mouseY: Int, wheel: Int): Boolean =
        ClickGui.panels.any { it.isVisible && scrollSettings(it, mouseX, mouseY, wheel) }

    private fun scrollSettings(panel: Panel, mouseX: Int, mouseY: Int, wheel: Int): Boolean {
        for (element in panel.elements.asReversed()) {
            val moduleElement = element as? ModuleElement ?: continue
            val active = moduleElement.isVisible && moduleElement.showSettings && moduleElement.settingsHeight > 0

            val minX = moduleElement.x + moduleElement.width + 4
            val maxX = moduleElement.x + moduleElement.width + moduleElement.settingsFlyoutWidth
            val top = moduleElement.y + 6
            val hovered = mouseX in minX..maxX && mouseY in top until top + moduleElement.settingsHeight

            if (active && hovered) {
                moduleElement.settingsScrollOffset =
                    (moduleElement.settingsScrollOffset - wheel / 4).coerceIn(
                        0,
                        (moduleElement.settingsContentHeight - moduleElement.settingsHeight).coerceAtLeast(0)
                    )
                return true
            }
        }

        return false
    }

    override fun drawPanel(mouseX: Int, mouseY: Int, panel: Panel) {
        drawBorderedRect(
            panel.x, panel.y - 3, panel.x + panel.width, panel.y + 17, 3, Color(20, 20, 20).rgb, Color(20, 20, 20).rgb
        )

        if (panel.fade > 0) {
            drawBorderedRect(
                panel.x,
                panel.y + 17,
                panel.x + panel.width,
                panel.y + 19 + panel.fade,
                3,
                Color(40, 40, 40).rgb,
                Color(40, 40, 40).rgb
            )
            drawBorderedRect(
                panel.x,
                panel.y + 17 + panel.fade,
                panel.x + panel.width,
                panel.y + 24 + panel.fade,
                3,
                Color(20, 20, 20).rgb,
                Color(20, 20, 20).rgb
            )
        }

        val xPos = panel.x - (fontSemibold35.getStringWidth("§f" + StringUtils.stripControlCodes(panel.name)) - 100) / 2
        fontSemibold35.drawString(panel.name, xPos, panel.y + 2, Color.WHITE.rgb)
    }

    override fun drawHoverText(mouseX: Int, mouseY: Int, text: String) {
        val lines = text.lines()

        val width = lines.maxOfOrNull { fontSemibold35.getStringWidth(it) + 14 }
            ?: return // Makes no sense to render empty lines
        val height = (fontSemibold35.fontHeight * lines.size) + 3

        // Don't draw hover text beyond window boundaries
        val (scaledWidth, scaledHeight) = ScaledResolution(mc)
        val x = mouseX.clamp(0, (scaledWidth / scale - width).roundToInt())
        val y = mouseY.clamp(0, (scaledHeight / scale - height).roundToInt())

        drawBorderedRect(x + 9, y, x + width, y + height, 3, Color(40, 40, 40).rgb, Color(40, 40, 40).rgb)

        lines.forEachIndexed { index, text ->
            fontSemibold35.drawString(text, x + 12, y + 3 + (fontSemibold35.fontHeight) * index, Color.WHITE.rgb)
        }
    }

    override fun drawButtonElement(mouseX: Int, mouseY: Int, buttonElement: ButtonElement) {
        drawRect(
            buttonElement.x - 1,
            buttonElement.y - 1,
            buttonElement.x + buttonElement.width + 1,
            buttonElement.y + buttonElement.height + 1,
            getHoverColor(
                if (buttonElement.color != Int.MAX_VALUE) Color(20, 20, 20) else Color(40, 40, 40),
                buttonElement.hoverTime
            )
        )

        fontSemibold35.drawString(buttonElement.displayName, buttonElement.x + 5, buttonElement.y + 5, Color.WHITE.rgb)
    }

    @Suppress("LongMethod", "CyclomaticComplexMethod", "NestedBlockDepth") // Flyout layout and hit-testing share one coordinate pass.
    override fun drawModuleElementAndClick(
        mouseX: Int, mouseY: Int, moduleElement: ModuleElement, mouseButton: Int?
    ): Boolean {
        if (moduleElement.isHovered(mouseX, mouseY)) hoveredSettingsReason = null
        drawRect(
            moduleElement.x - 1,
            moduleElement.y - 1,
            moduleElement.x + moduleElement.width + 1,
            moduleElement.y + moduleElement.height + 1,
            getHoverColor(Color(40, 40, 40), moduleElement.hoverTime)
        )
        drawRect(
            moduleElement.x - 1,
            moduleElement.y - 1,
            moduleElement.x + moduleElement.width + 1,
            moduleElement.y + moduleElement.height + 1,
            getHoverColor(
                Color(20, 20, 20, moduleElement.slowlyFade), moduleElement.hoverTime, !moduleElement.module.isActive
            )
        )

        fontSemibold35.drawString(
            moduleElement.displayName,
            moduleElement.x + 5,
            moduleElement.y + 5,
            if (moduleElement.module.state && !moduleElement.module.isActive) Color(255, 255, 255, 128).rgb
            else Color.WHITE.rgb
        )

        // Draw settings
        val moduleValues = moduleElement.module.values.filter { it.shouldDisplay() }.filter(::hasVisibleContent)
        moduleElement.settingsMarkerPadding = if (moduleValues.any(::hasExpandedUnsupportedLeaf)) 8 else 0
        if (moduleValues.isNotEmpty()) {
            fontSemibold35.drawString(
                if (moduleElement.showSettings) "<" else ">",
                moduleElement.x + moduleElement.width - 8,
                moduleElement.y + 5,
                Color.WHITE.rgb
            )

            if (moduleElement.showSettings) {
                val minX = moduleElement.x + moduleElement.width + 4
                val maxX = moduleElement.x + moduleElement.width + moduleElement.settingsFlyoutWidth
                val contentTop = moduleElement.y + 6
                val maxViewportHeight =
                    (ScaledResolution(mc).scaledHeight / scale - contentTop).roundToInt().coerceAtLeast(0)
                val viewportHeight = if (moduleElement.settingsContentHeight == 0) {
                    maxViewportHeight
                } else {
                    moduleElement.settingsHeight.coerceAtMost(maxViewportHeight)
                }
                moduleElement.settingsScrollOffset = moduleElement.settingsScrollOffset.coerceIn(
                    0,
                    (moduleElement.settingsContentHeight - viewportHeight).coerceAtLeast(0)
                )

                var yPos = contentTop - moduleElement.settingsScrollOffset
                val mouseInViewport =
                    mouseX in minX..maxX && mouseY in contentTop until contentTop + viewportHeight

                GL11.glPushAttrib(GL11.GL_SCISSOR_BIT or GL11.GL_ENABLE_BIT)
                GL11.glEnable(GL11.GL_SCISSOR_TEST)
                RenderHelper.scissor(
                    (minX * scale).toDouble(),
                    (contentTop * scale).toDouble(),
                    ((maxX - minX).coerceAtLeast(0) * scale).toDouble(),
                    (viewportHeight * scale).toDouble()
                )
                try {
                    if (moduleElement.settingsWidth > 0 && moduleElement.settingsHeight > 0) drawBorderedRect(
                        minX,
                        contentTop,
                        maxX,
                        contentTop + viewportHeight,
                        3,
                        Color(20, 20, 20).rgb,
                        Color(40, 40, 40).rgb
                    )
                @Suppress("ComplexCondition") // Existing slider/colour interaction matrix, guarded per row.
                fun renderLeaf(value: Value<*>): Boolean {
                    val supported = value.isSupported()
                    val rowTop = yPos
                    if (!supported) {
                        if (sliderValueHeld === value) sliderValueHeld = null
                        if (chosenText?.value === value) chosenText = null
                        if (bindingValue === value) bindingValue = null
                    }
                    val inputButton = mouseButton.takeIf { supported && mouseInViewport }
                    val valueHeld = supported && mouseInViewport && sliderValueHeld === value
                    assumeNonVolatile = value.get() is Number

                    val suffix = value.suffix ?: ""

                    when (value) {
                        is BoolValue -> {
                            val spec = if (value.owner?.owner is PacketFilter) PacketCatalog.bySimpleName(value.name) else null
                            val text = if (spec == null) value.name else "${if (value.get()) "[x]" else "[ ]"} ${value.name}"

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + if (spec == null) 8 else 42

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + 12) {
                                value.toggle()
                                clickSound()
                                return true
                            }

                            fontSemibold35.drawString(
                                text, minX + 2, yPos + 2, if (value.get()) Color.WHITE.rgb else Int.MAX_VALUE
                            )
                            if (spec != null) {
                                val direction = (moduleElement.module.findDeep("PacketType") as? ListValue)?.get()
                                val excluded = direction == "Client" && spec.direction.name != "C2S" ||
                                    direction == "Server" && spec.direction.name != "S2C"
                                fontSemibold35.drawString(
                                    (if (excluded) "§m" else "") + spec.direction.name,
                                    maxX - 27, yPos + 2, Color.GRAY.rgb
                                )
                                if (mouseInViewport && mouseY in yPos until yPos + 11) {
                                    hoveredSettingsReason = value.unsupportedReason ?: spec.label
                                }
                            }

                            yPos += 11
                        }

                        is ListValue -> {
                            val text = value.name

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 16

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + fontSemibold35.fontHeight) {
                                value.openList = !value.openList
                                clickSound()
                                return true
                            }

                            fontSemibold35.drawString(text, minX + 2, yPos + 2, Color.WHITE.rgb)
                            fontSemibold35.drawString(
                                if (value.openList) "-" else "+",
                                (maxX - if (value.openList) 5 else 6),
                                yPos + 2,
                                Color.WHITE.rgb
                            )

                            yPos += fontSemibold35.fontHeight + 1

                            for (valueOfList in value.values) {
                                moduleElement.settingsWidth = fontSemibold35.getStringWidth("> $valueOfList") + 12

                                if (value.openList) {
                                    if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + 9) {
                                        value.set(valueOfList)
                                        clickSound()
                                        return true
                                    }

                                    fontSemibold35.drawString(
                                        "> $valueOfList",
                                        minX + 2,
                                        yPos + 2,
                                        if (value.get() == valueOfList) Color.WHITE.rgb else Int.MAX_VALUE
                                    )

                                    yPos += fontSemibold35.fontHeight + 1
                                }
                            }
                            if (!value.openList) {
                                yPos += 1
                            }
                        }

                        is MultiSelectValue -> {
                            val selected = value.get()
                            val text = "${value.name} (${selected.size}/${value.choices.size})"
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 16

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + fontSemibold35.fontHeight) {
                                value.openList = !value.openList
                                clickSound()
                                return true
                            }

                            fontSemibold35.drawString(text, minX + 2, yPos + 2, Color.WHITE.rgb)
                            fontSemibold35.drawString(if (value.openList) "-" else "+", maxX - 6, yPos + 2, Color.WHITE.rgb)
                            yPos += fontSemibold35.fontHeight + 1

                            if (value.openList) {
                                value.choices.forEach { choice ->
                                    val choiceText = "${if (value.isSelected(choice)) "[x]" else "[ ]"} $choice"
                                    moduleElement.settingsWidth = maxOf(
                                        moduleElement.settingsWidth,
                                        fontSemibold35.getStringWidth(choiceText) + 12
                                    )
                                    if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + 10) {
                                        value.toggle(choice)
                                        clickSound()
                                        return true
                                    }
                                    fontSemibold35.drawString(
                                        choiceText,
                                        minX + 4,
                                        yPos + 1,
                                        if (value.isSelected(choice)) Color.WHITE.rgb else Color.GRAY.rgb
                                    )
                                    yPos += 10
                                }
                            }
                        }

                        is KeyBindValue -> {
                            val listening = bindingValue === value
                            val text = "${value.name}\u00A7f: ${if (listening) "Press a key..." else value.keyName} [${value.actionMode.name.lowercase()}]"
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            if (mouseX in minX..maxX && mouseY in yPos..yPos + 12) {
                                when (inputButton) {
                                    0 -> {
                                        bindingValue = if (listening) null else value
                                        clickSound()
                                        return true
                                    }
                                    1 -> {
                                        value.setActionMode(
                                            if (value.actionMode == KeyBindActionMode.TOGGLE) KeyBindActionMode.HOLD
                                            else KeyBindActionMode.TOGGLE
                                        )
                                        clickSound()
                                        return true
                                    }
                                }
                            }

                            fontSemibold35.drawString(text, minX + 2, yPos + 2, if (listening) Color.YELLOW.rgb else Color.WHITE.rgb)
                            yPos += 12
                        }

                        is Vec2Value, is Vec3Value, is MutableListValue -> {
                            val currentText = when (value) {
                                is MutableListValue -> value.get().joinToString(", ")
                                else -> value.toText()
                            }
                            val activeEditor = chosenText?.takeIf { it.value === value }
                            val shownText = activeEditor?.string ?: currentText
                            val prefix = "${value.name}\u00A7f: "
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(prefix + shownText) + 8
                            val valueX = minX + 2 + fontSemibold35.getStringWidth(prefix)

                            if (inputButton == 0 && mouseX in valueX..maxX && mouseY in yPos..yPos + 12) {
                                chosenText = EditableText(value, currentText, onUpdate = { input ->
                                    when (value) {
                                        is Vec2Value -> input.split(',').map(String::trim).takeIf { it.size == 2 }
                                            ?.mapNotNull(String::toDoubleOrNull)?.takeIf { it.size == 2 }
                                            ?.let { value.set(doubleArrayOf(it[0], it[1])) }
                                        is Vec3Value -> input.split(',').map(String::trim).takeIf { it.size == 3 }
                                            ?.mapNotNull(String::toDoubleOrNull)?.takeIf { it.size == 3 }
                                            ?.let { value.set(doubleArrayOf(it[0], it[1], it[2])) }
                                        is MutableListValue -> value.set(
                                            input.split(',').map(String::trim).filter(String::isNotEmpty)
                                        )
                                        else -> Unit
                                    }
                                })
                                return true
                            }

                            fontSemibold35.drawString(prefix, minX + 2, yPos + 2, Color.WHITE.rgb)
                            fontSemibold35.drawString(shownText, valueX, yPos + 2, if (activeEditor != null) Color.YELLOW.rgb else Color.WHITE.rgb)
                            yPos += 12
                        }

                        is FloatValue -> {
                            val text = value.name + "§f: " + round(value.get()) + " §7$suffix"

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            val x = minX + 4
                            val y = yPos + 14
                            val width = moduleElement.settingsWidth - 12
                            val color = Color(20, 20, 20)

                            val displayValue = value.get().coerceIn(value.range)
                            val sliderValue =
                                (x + width * (displayValue - value.minimum) / (value.maximum - value.minimum)).roundToInt()

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in y - 2..y + 5 || valueHeld) {
                                val percentage =
                                    SliderMath.percentFromMouse(mouseX.toDouble(), x.toDouble(), width.toDouble())
                                value.setAndSaveValueOnButtonRelease(
                                    round(value.minimum + (value.maximum - value.minimum) * percentage).coerceIn(
                                        value.range
                                    )
                                )

                                sliderValueHeld = value

                                if (inputButton == 0) return true
                            }

                            drawRect(x, y, x + width, y + 2, Int.MAX_VALUE)
                            drawRect(x, y, sliderValue, y + 2, color.rgb)
                            drawFilledCircle(sliderValue, y + 1, 3f, color)

                            fontSemibold35.drawString(text, minX + 2, yPos + 3, Color.WHITE.rgb)

                            yPos += 19
                        }

                        is BlockValue -> {
                            val text =
                                value.name + "§f: " + getBlockName(value.get()) + " (" + value.get() + ")" + " §7$suffix"

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            val x = minX + 4
                            val y = yPos + 14
                            val width = moduleElement.settingsWidth - 12
                            val color = Color(20, 20, 20)

                            val displayValue = value.get().coerceIn(value.range)
                            val sliderValue =
                                x + width * (displayValue - value.minimum) / (value.maximum - value.minimum)

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in y - 2..y + 5 || valueHeld) {
                                val percentage =
                                    SliderMath.percentFromMouse(mouseX.toDouble(), x.toDouble(), width.toDouble())
                                value.setAndSaveValueOnButtonRelease(
                                    value.range.lerpWith(percentage).roundToInt().coerceIn(value.range)
                                )

                                sliderValueHeld = value

                                if (inputButton == 0) return true
                            }

                            drawRect(x, y, x + width, y + 2, Int.MAX_VALUE)
                            drawRect(x, y, sliderValue, y + 2, color.rgb)
                            drawFilledCircle(sliderValue, y + 1, 3f, color)

                            fontSemibold35.drawString(text, minX + 2, yPos + 3, Color.WHITE.rgb)

                            yPos += 19
                        }

                        is IntValue -> {
                            val text = value.name + "§f: " + value.get() + " §7$suffix"

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            val x = minX + 4
                            val y = yPos + 14
                            val width = moduleElement.settingsWidth - 12
                            val color = Color(20, 20, 20)

                            val displayValue = value.get().coerceIn(value.range)
                            val sliderValue =
                                x + width * (displayValue - value.minimum) / (value.maximum - value.minimum)

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in y - 2..y + 5 || valueHeld) {
                                val percentage =
                                    SliderMath.percentFromMouse(mouseX.toDouble(), x.toDouble(), width.toDouble())
                                value.setAndSaveValueOnButtonRelease(value.lerpWith(percentage).coerceIn(value.range))

                                sliderValueHeld = value

                                if (inputButton == 0) return true
                            }

                            drawRect(x, y, x + width, y + 2, Int.MAX_VALUE)
                            drawRect(x, y, sliderValue, y + 2, color.rgb)
                            drawFilledCircle(sliderValue, y + 1, 3f, color)

                            fontSemibold35.drawString(text, minX + 2, yPos + 3, Color.WHITE.rgb)

                            yPos += 19
                        }

                        is IntRangeValue -> {
                            val slider1 = value.get().first
                            val slider2 = value.get().last

                            val text = "${value.name}§f: $slider1 - $slider2 §7$suffix"
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            val x = minX + 4
                            val y = yPos + 14
                            val width = moduleElement.settingsWidth - 12
                            val color = Color(20, 20, 20)
                            val endX = x + width

                            val currSlider = value.lastChosenSlider

                            if (inputButton == 0 && mouseX in x..endX && mouseY in y - 2..y + 5 || valueHeld) {
                                val leftSliderPos =
                                    x + (slider1 - value.minimum).toFloat() / (value.maximum - value.minimum) * (endX - x)
                                val rightSliderPos =
                                    x + (slider2 - value.minimum).toFloat() / (value.maximum - value.minimum) * (endX - x)

                                val distToSlider1 = mouseX - leftSliderPos
                                val distToSlider2 = mouseX - rightSliderPos

                                val closerToLeft = abs(distToSlider1) < abs(distToSlider2)

                                val isOnLeftSlider =
                                    (mouseX.toFloat() in x.toFloat()..leftSliderPos || closerToLeft) && rightSliderPos > x
                                val isOnRightSlider =
                                    (mouseX.toFloat() in rightSliderPos..endX.toFloat() || !closerToLeft) && leftSliderPos < endX

                                val percentage = (mouseX.toFloat() - x) / (endX - x)

                                if (isOnLeftSlider && currSlider == null || currSlider == RangeSlider.LEFT) {
                                    withDelayedSave {
                                        value.setFirst(
                                            value.lerpWith(percentage).coerceIn(value.minimum, slider2), false
                                        )
                                    }
                                }

                                if (isOnRightSlider && currSlider == null || currSlider == RangeSlider.RIGHT) {
                                    withDelayedSave {
                                        value.setLast(
                                            value.lerpWith(percentage).coerceIn(slider1, value.maximum), false
                                        )
                                    }
                                }

                                // Keep changing this slider until mouse is unpressed.
                                sliderValueHeld = value

                                // Stop rendering and interacting only when this event was triggered by a mouse click.
                                if (inputButton == 0) {
                                    value.lastChosenSlider = when {
                                        isOnLeftSlider -> RangeSlider.LEFT
                                        isOnRightSlider -> RangeSlider.RIGHT
                                        else -> null
                                    }
                                    return true
                                }
                            }

                            val sliderValue1 = x + width * (slider1 - value.minimum) / (value.maximum - value.minimum)
                            val sliderValue2 = x + width * (slider2 - value.minimum) / (value.maximum - value.minimum)

                            drawRect(x, y, x + width, y + 2, Int.MAX_VALUE)
                            drawRect(sliderValue1, y, sliderValue2, y + 2, color.rgb)
                            drawFilledCircle(sliderValue1, y + 1, 3f, color)
                            drawFilledCircle(sliderValue2, y + 1, 3f, color)

                            fontSemibold35.drawString(text, minX + 2, yPos + 4, Color.WHITE.rgb)

                            yPos += 19
                        }

                        is FloatRangeValue -> {
                            val slider1 = value.get().start
                            val slider2 = value.get().endInclusive

                            val text = "${value.name}§f: ${round(slider1)} - ${round(slider2)} §7$suffix"
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            val x = minX + 4
                            val y = yPos + 14
                            val width = moduleElement.settingsWidth - 12
                            val color = Color(20, 20, 20)

                            val endX = x + width

                            val currSlider = value.lastChosenSlider

                            if (inputButton == 0 && mouseX in x..endX && mouseY in y - 2..y + 5 || valueHeld) {
                                val leftSliderPos =
                                    x + (slider1 - value.minimum) / (value.maximum - value.minimum) * (endX - x)
                                val rightSliderPos =
                                    x + (slider2 - value.minimum) / (value.maximum - value.minimum) * (endX - x)

                                val distToSlider1 = mouseX - leftSliderPos
                                val distToSlider2 = mouseX - rightSliderPos

                                val closerToLeft = abs(distToSlider1) < abs(distToSlider2)

                                val isOnLeftSlider =
                                    (mouseX.toFloat() in x.toFloat()..leftSliderPos || closerToLeft) && rightSliderPos > x
                                val isOnRightSlider =
                                    (mouseX.toFloat() in rightSliderPos..endX.toFloat() || !closerToLeft) && leftSliderPos < endX

                                val percentage = (mouseX.toFloat() - x) / (endX - x)

                                if (isOnLeftSlider && currSlider == null || currSlider == RangeSlider.LEFT) {
                                    withDelayedSave {
                                        value.setFirst(
                                            value.lerpWith(percentage).coerceIn(value.minimum, slider2), false
                                        )
                                    }
                                }

                                if (isOnRightSlider && currSlider == null || currSlider == RangeSlider.RIGHT) {
                                    withDelayedSave {
                                        value.setLast(
                                            value.lerpWith(percentage).coerceIn(slider1, value.maximum), false
                                        )
                                    }
                                }

                                // Keep changing this slider until mouse is unpressed.
                                sliderValueHeld = value

                                // Stop rendering and interacting only when this event was triggered by a mouse click.
                                if (inputButton == 0) {
                                    value.lastChosenSlider = when {
                                        isOnLeftSlider -> RangeSlider.LEFT
                                        isOnRightSlider -> RangeSlider.RIGHT
                                        else -> null
                                    }
                                    return true
                                }
                            }

                            val sliderValue1 = x + width * (slider1 - value.minimum) / (value.maximum - value.minimum)
                            val sliderValue2 = x + width * (slider2 - value.minimum) / (value.maximum - value.minimum)

                            drawRect(x, y, x + width, y + 2, Int.MAX_VALUE)
                            drawRect(sliderValue1, y.toFloat(), sliderValue2, y + 2f, color.rgb)
                            drawFilledCircle(sliderValue1.roundToInt(), y + 1, 3f, color)
                            drawFilledCircle(sliderValue2.roundToInt(), y + 1, 3f, color)

                            fontSemibold35.drawString(text, minX + 2, yPos + 4, Color.WHITE.rgb)

                            yPos += 19
                        }

                        is FontValue -> {
                            val displayString = value.displayName
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(displayString) + 8

                            fontSemibold35.drawString(displayString, minX + 2, yPos + 2, Color.WHITE.rgb)

                            if (inputButton != null && mouseX in minX..maxX && mouseY in yPos..yPos + 12) {
                                if (inputButton == 0) value.next() else value.previous()
                                clickSound()
                                return true
                            }

                            yPos += 11
                        }

                        is ColorValue -> {
                            val currentColor = value.selectedColor()

                            val spacing = 12

                            val startX = moduleElement.x + moduleElement.width + 4
                            val startY = yPos - 1

                            // Color preview
                            val colorPreviewSize = 9
                            val colorPreviewX2 = maxX - colorPreviewSize
                            val colorPreviewX1 = colorPreviewX2 - colorPreviewSize
                            val colorPreviewY1 = startY + 1
                            val colorPreviewY2 = colorPreviewY1 + colorPreviewSize

                            val rainbowPreviewX2 = colorPreviewX1 - colorPreviewSize
                            val rainbowPreviewX1 = rainbowPreviewX2 - colorPreviewSize

                            // Text
                            val textX = startX + 2F
                            val textY = startY + 3F

                            // Sliders
                            val hueSliderWidth = 7
                            val hueSliderHeight = 50
                            val colorPickerWidth = 75
                            val colorPickerHeight = 50

                            val spacingBetweenSliders = 5

                            val rgbaOptionHeight = if (value.showOptions) fontSemibold35.height * 4 else 0

                            val colorPickerStartX = textX.toInt()
                            val colorPickerEndX = colorPickerStartX + colorPickerWidth
                            val colorPickerStartY = rgbaOptionHeight + colorPreviewY2 + spacing / 3
                            val colorPickerEndY = colorPickerStartY + colorPickerHeight

                            val hueSliderStartY = colorPickerStartY
                            val hueSliderEndY = colorPickerStartY + hueSliderHeight

                            val hueSliderX = colorPickerEndX + spacingBetweenSliders

                            val opacityStartX = hueSliderX + hueSliderWidth + spacingBetweenSliders
                            val opacityEndX = opacityStartX + hueSliderWidth

                            val rainbow = value.rainbow

                            if (inputButton in arrayOf(0, 1)) {
                                val isColorPreview =
                                    mouseX in colorPreviewX1..colorPreviewX2 && mouseY in colorPreviewY1..colorPreviewY2
                                val isRainbowPreview =
                                    mouseX in rainbowPreviewX1..rainbowPreviewX2 && mouseY in colorPreviewY1..colorPreviewY2

                                when {
                                    isColorPreview -> {
                                        if (inputButton == 0 && rainbow) value.rainbow = false
                                        if (inputButton == 1) value.showPicker = !value.showPicker
                                        clickSound()
                                        return true
                                    }

                                    isRainbowPreview -> {
                                        if (inputButton == 0) value.rainbow = true
                                        if (inputButton == 1) value.showPicker = !value.showPicker
                                        clickSound()
                                        return true
                                    }
                                }
                            }


                            val startText = "${value.name}: "
                            val valueText = "#%08X".format(currentColor.rgb)
                            val combinedText = startText + valueText

                            val combinedWidth = opacityEndX - colorPickerStartX
                            val optimalWidth = maxOf(fontSemibold35.getStringWidth(combinedText), combinedWidth)
                            moduleElement.settingsWidth = optimalWidth + spacing * 4

                            val valueX = startX + fontSemibold35.getStringWidth(startText)
                            val valueWidth = fontSemibold35.getStringWidth(valueText)

                            if (inputButton == 1 && mouseX in valueX..valueX + valueWidth && mouseY.toFloat() in textY - 2..textY + fontSemibold35.height - 3F) {
                                value.showOptions = !value.showOptions

                                if (!value.showOptions) {
                                    resetChosenText(value)
                                }
                            }

                            val widestLabel = rgbaLabels.maxOf { fontSemibold35.getStringWidth(it) }

                            var highlightCursor = {}

                            chosenText?.let {
                                if (it.value != value) {
                                    return@let
                                }

                                val startValueX = textX + widestLabel + 3
                                val cursorY = textY + value.rgbaIndex * fontSemibold35.height + 10

                                if (it.selectionActive()) {
                                    val start =
                                        startValueX + fontSemibold35.getStringWidth(it.string.take(it.selectionStart!!))
                                    val end =
                                        startValueX + fontSemibold35.getStringWidth(it.string.take(it.selectionEnd!!))
                                    drawRect(
                                        start,
                                        cursorY - 3f,
                                        end,
                                        cursorY + fontSemibold35.fontHeight - 2,
                                        Color(7, 152, 252).rgb
                                    )
                                }

                                highlightCursor = {
                                    val cursorX = startValueX + fontSemibold35.getStringWidth(it.cursorString)
                                    drawRect(
                                        cursorX,
                                        cursorY - 3F,
                                        cursorX + 1F,
                                        cursorY + fontSemibold35.fontHeight - 2,
                                        Color.WHITE.rgb
                                    )
                                }
                            }

                            if (value.showOptions) {
                                val mainColor = value.get()
                                val rgbaValues = listOf(mainColor.red, mainColor.green, mainColor.blue, mainColor.alpha)
                                val rgbaYStart = textY + 10

                                var noClickAmount = 0

                                val maxWidth = fontSemibold35.getStringWidth("255")

                                rgbaLabels.forEachIndexed { index, label ->
                                    val rgbaValueText = "${rgbaValues[index]}"
                                    val colorX = textX + widestLabel + 4
                                    val yPosition = rgbaYStart + index * fontSemibold35.height

                                    val isEmpty =
                                        chosenText?.value == value && value.rgbaIndex == index && chosenText?.string.isNullOrEmpty()

                                    val extraSpacing = if (isEmpty) maxWidth + 4 else 0
                                    val finalX = colorX + extraSpacing

                                    val defaultText = if (isEmpty) "($rgbaValueText)" else rgbaValueText
                                    fontSemibold35.drawString(label, textX, yPosition, Color.WHITE.rgb)
                                    fontSemibold35.drawString(defaultText, finalX, yPosition, Color.LIGHT_GRAY.rgb)

                                    if (inputButton == 0) {
                                        if (mouseX.toFloat() in finalX..finalX + maxWidth && mouseY.toFloat() in yPosition - 2..yPosition + 6) {
                                            chosenText = EditableText.forRGBA(value, index)
                                        } else {
                                            noClickAmount++
                                        }
                                    }
                                }

                                // Were none of these labels clicked on?
                                if (noClickAmount == rgbaLabels.size) {
                                    resetChosenText(value)
                                }
                            }

                            fontSemibold35.drawString(combinedText, textX, textY, Color.WHITE.rgb)

                            highlightCursor()

                            val normalBorderColor = if (rainbow) 0 else Color.BLUE.rgb
                            val rainbowBorderColor = if (rainbow) Color.BLUE.rgb else 0

                            val hue = if (rainbow) {
                                Color.RGBtoHSB(currentColor.red, currentColor.green, currentColor.blue, null)[0]
                            } else {
                                value.hueSliderY
                            }

                            if (value.showPicker) {
                                // Color Picker
                                value.updateTextureCache(
                                    id = 0,
                                    hue = hue,
                                    width = colorPickerWidth,
                                    height = colorPickerHeight,
                                    generateImage = { image, _ ->
                                        for (px in 0 until colorPickerWidth) {
                                            for (py in 0 until colorPickerHeight) {
                                                val localS = px / colorPickerWidth.toFloat()
                                                val localB = 1.0f - (py / colorPickerHeight.toFloat())
                                                val rgb = Color.HSBtoRGB(hue, localS, localB)
                                                image.setRGB(px, py, rgb)
                                            }
                                        }
                                    },
                                    drawAt = { id ->
                                        drawTexture(
                                            id,
                                            colorPickerStartX,
                                            colorPickerStartY,
                                            colorPickerWidth,
                                            colorPickerHeight
                                        )
                                    })

                                val markerX = (colorPickerStartX..colorPickerEndX).lerpWith(value.colorPickerPos.x)
                                val markerY = (colorPickerStartY..colorPickerEndY).lerpWith(value.colorPickerPos.y)

                                if (!rainbow) {
                                    RenderUtils.drawBorder(
                                        markerX - 2f, markerY - 2f, markerX + 3f, markerY + 3f, 1.5f, Color.WHITE.rgb
                                    )
                                }

                                // Hue slider
                                value.updateTextureCache(
                                    id = 1,
                                    hue = hue,
                                    width = hueSliderWidth,
                                    height = hueSliderHeight,
                                    generateImage = { image, _ ->
                                        for (y in 0 until hueSliderHeight) {
                                            for (x in 0 until hueSliderWidth) {
                                                val localHue = y / hueSliderHeight.toFloat()
                                                val rgb = Color.HSBtoRGB(localHue, 1.0f, 1.0f)
                                                image.setRGB(x, y, rgb)
                                            }
                                        }
                                    },
                                    drawAt = { id ->
                                        drawTexture(
                                            id, hueSliderX, colorPickerStartY, hueSliderWidth, hueSliderHeight
                                        )
                                    })

                                // Opacity slider
                                value.updateTextureCache(
                                    id = 2,
                                    hue = currentColor.rgb.toFloat(),
                                    width = hueSliderWidth,
                                    height = hueSliderHeight,
                                    generateImage = { image, _ ->
                                        val gridSize = 1

                                        for (y in 0 until hueSliderHeight) {
                                            for (x in 0 until hueSliderWidth) {
                                                val gridX = x / gridSize
                                                val gridY = y / gridSize

                                                val checkerboardColor = if ((gridY + gridX) % 2 == 0) {
                                                    Color.WHITE.rgb
                                                } else {
                                                    Color.BLACK.rgb
                                                }

                                                val alpha =
                                                    ((1 - y.toFloat() / hueSliderHeight.toFloat()) * 255).roundToInt()

                                                val finalColor = blendColors(
                                                    Color(checkerboardColor), currentColor.withAlpha(alpha)
                                                )

                                                image.setRGB(x, y, finalColor.rgb)
                                            }
                                        }
                                    },
                                    drawAt = { id ->
                                        drawTexture(
                                            id, opacityStartX, colorPickerStartY, hueSliderWidth, hueSliderHeight
                                        )
                                    })

                                val opacityMarkerY = (hueSliderStartY..hueSliderEndY).lerpWith(1 - value.opacitySliderY)
                                val hueMarkerY = (hueSliderStartY..hueSliderEndY).lerpWith(hue)

                                RenderUtils.drawBorder(
                                    hueSliderX.toFloat() - 1,
                                    hueMarkerY - 1f,
                                    hueSliderX + hueSliderWidth + 1f,
                                    hueMarkerY + 1f,
                                    1.5f,
                                    Color.WHITE.rgb,
                                )

                                RenderUtils.drawBorder(
                                    opacityStartX.toFloat() - 1,
                                    opacityMarkerY - 1f,
                                    opacityEndX + 1f,
                                    opacityMarkerY + 1f,
                                    1.5f,
                                    Color.WHITE.rgb,
                                )

                                val inColorPicker =
                                    mouseX in colorPickerStartX until colorPickerEndX && mouseY in colorPickerStartY until colorPickerEndY && !rainbow
                                val inHueSlider =
                                    mouseX in hueSliderX - 1..hueSliderX + hueSliderWidth + 1 && mouseY in hueSliderStartY until hueSliderEndY && !rainbow
                                val inOpacitySlider =
                                    mouseX in opacityStartX - 1..opacityEndX + 1 && mouseY in hueSliderStartY until hueSliderEndY

                                // Must be outside the if statements below since we check for mouse button state.
                                // If it's inside the statement, it will not update the mouse button state on time.
                                val sliderType = value.lastChosenSlider

                                if (inputButton == 0 && (inColorPicker || inHueSlider || inOpacitySlider) || valueHeld && value.lastChosenSlider != null) {
                                    if (inColorPicker && sliderType == null || sliderType == ColorValue.SliderType.COLOR) {
                                        val newS = ((mouseX - colorPickerStartX) / colorPickerWidth.toFloat()).coerceIn(
                                            0f, 1f
                                        )
                                        val newB =
                                            (1.0f - (mouseY - colorPickerStartY) / colorPickerHeight.toFloat()).coerceIn(
                                                0f, 1f
                                            )
                                        value.colorPickerPos.x = newS
                                        value.colorPickerPos.y = 1 - newB
                                    }

                                    var finalColor = Color(
                                        Color.HSBtoRGB(
                                            value.hueSliderY, value.colorPickerPos.x, 1 - value.colorPickerPos.y
                                        )
                                    )

                                    if (inHueSlider && sliderType == null || sliderType == ColorValue.SliderType.HUE) {
                                        value.hueSliderY =
                                            ((mouseY - hueSliderStartY) / hueSliderHeight.toFloat()).coerceIn(
                                                0f, 1f
                                            )

                                        finalColor = Color(
                                            Color.HSBtoRGB(
                                                value.hueSliderY, value.colorPickerPos.x, 1 - value.colorPickerPos.y
                                            )
                                        )
                                    }

                                    if (inOpacitySlider && sliderType == null || sliderType == ColorValue.SliderType.OPACITY) {
                                        value.opacitySliderY =
                                            1 - ((mouseY - hueSliderStartY) / hueSliderHeight.toFloat()).coerceIn(
                                                0f, 1f
                                            )
                                    }

                                    finalColor = finalColor.withAlpha((value.opacitySliderY * 255).roundToInt())

                                    sliderValueHeld = value

                                    value.setAndSaveValueOnButtonRelease(finalColor)

                                    if (inputButton == 0) {
                                        value.lastChosenSlider = when {
                                            inColorPicker && !rainbow -> ColorValue.SliderType.COLOR
                                            inHueSlider && !rainbow -> ColorValue.SliderType.HUE
                                            inOpacitySlider -> ColorValue.SliderType.OPACITY
                                            else -> null
                                        }
                                        return true
                                    }
                                }
                                yPos += colorPickerHeight + colorPreviewSize - 6
                            }
                            drawBorderedRect(
                                colorPreviewX1,
                                colorPreviewY1,
                                colorPreviewX2,
                                colorPreviewY2,
                                1.5,
                                normalBorderColor,
                                value.get().rgb
                            )

                            drawBorderedRect(
                                rainbowPreviewX1,
                                colorPreviewY1,
                                rainbowPreviewX2,
                                colorPreviewY2,
                                1.5f,
                                rainbowBorderColor,
                                ColorUtils.rainbow(alpha = value.opacitySliderY).rgb
                            )

                            yPos += spacing + rgbaOptionHeight
                        }

                        is FileValue -> {
                            val text = value.name + "§f: " + value.shortName

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            if (inputButton == 0 && mouseX in minX..maxX && mouseY in yPos..yPos + 12) {
                                value.openDialog()
                                clickSound()
                                return true
                            }

                            fontSemibold35.drawString(text, minX + 2, yPos + 2, Color.WHITE.rgb)

                            yPos += 12
                        }

                        is CurveValue -> {
                            val text = value.name

                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 8

                            fontSemibold35.drawString(text, minX + 2, yPos + 2, Color.WHITE.rgb)

                            val graphX = minX + 4
                            val graphTop = yPos + 13
                            val graphWidth = moduleElement.settingsWidth - 12
                            val graphHeight = 22
                            val graphRight = graphX + graphWidth
                            val graphBottom = graphTop + graphHeight

                            drawBorderedRect(
                                graphX, graphTop, graphRight, graphBottom, 1.5,
                                Color(40, 40, 40).rgb, Color(15, 15, 15).rgb
                            )

                            val pointCount = value.pointCount

                            if (graphWidth > 1 && pointCount >= 2) {
                                val segments = graphWidth.coerceAtMost(80)
                                var prevX = graphX.toDouble()
                                var prevY = graphBottom - value.sample(0f) * graphHeight

                                for (s in 1..segments) {
                                    val t = s.toFloat() / segments
                                    val curX = graphX + t * graphWidth
                                    val curY = graphBottom - value.sample(t) * graphHeight

                                    RenderHelper.drawLine(
                                        prevX, prevY.toDouble(),
                                        curX.toDouble(), curY.toDouble(),
                                        1f
                                    )

                                    prevX = curX.toDouble()
                                    prevY = curY
                                }

                                val color = Color(20, 20, 20)

                                for (i in 0 until pointCount) {
                                    val px = graphX + i.toFloat() / (pointCount - 1) * graphWidth
                                    val py = graphBottom - value.getPoint(i).toFloat() * graphHeight
                                    drawFilledCircle(px.roundToInt(), py.roundToInt(), 2.5f, color)
                                }

                                if (inputButton == 0 && mouseX in graphX..graphRight && mouseY in graphTop..graphBottom || valueHeld) {
                                    val t = ((mouseX - graphX).toFloat() / graphWidth).coerceIn(0f, 1f)
                                    val nearestIndex = (t * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
                                    val newY = (1f - (mouseY - graphTop).toFloat() / graphHeight).coerceIn(0f, 1f)

                                    withDelayedSave {
                                        value.setPoint(nearestIndex, newY.toDouble())
                                    }

                                    sliderValueHeld = value

                                    if (inputButton == 0) return true
                                }
                            }

                            yPos += graphHeight + 15
                        }

                        else -> {
                            val startText = value.name + "§f: "
                            var valueText = "${value.get()}"

                            val combinedWidth = fontSemibold35.getStringWidth(startText + valueText)

                            moduleElement.settingsWidth = combinedWidth + 8

                            val textY = yPos + 4
                            val startX = minX + 2
                            var textX = startX + fontSemibold35.getStringWidth(startText)

                            if (inputButton == 0) {
                                chosenText =
                                    if (mouseX in textX..maxX && mouseY in textY - 2..textY + 6 && value is TextValue) {
                                        packetLists.values.firstOrNull { it.search === value }?.let { list ->
                                            ClickGui.search.unfocus()
                                            EditableText(list.search, list.search.get(), onUpdate = {
                                                list.search.set(it, saveImmediately = false)
                                                moduleElement.settingsScrollOffset = 0
                                            })
                                        } ?: EditableText.forTextValue(value)
                                    } else {
                                        null
                                    }
                                if (chosenText != null) return true
                            }

                            val shouldPushToRight =
                                value is TextValue && chosenText?.value == value && chosenText?.string != value.get()

                            var highlightCursor: (Int) -> Unit = {}

                            chosenText?.let {
                                if (it.value != value) {
                                    return@let
                                }

                                val input = it.string

                                if (it.selectionActive()) {
                                    val start =
                                        textX - 1 + fontSemibold35.getStringWidth(input.take(it.selectionStart!!))
                                    val end = textX - 1 + fontSemibold35.getStringWidth(input.take(it.selectionEnd!!))
                                    drawRect(
                                        start,
                                        textY - 3,
                                        end,
                                        textY + fontSemibold35.fontHeight - 2,
                                        Color(7, 152, 252).rgb
                                    )
                                }

                                highlightCursor = { textX ->
                                    val cursorX = textX + fontSemibold35.getStringWidth(input.take(it.cursorIndex))
                                    drawRect(
                                        cursorX,
                                        textY - 3,
                                        cursorX + 1,
                                        textY + fontSemibold35.fontHeight - 2,
                                        Color.WHITE.rgb
                                    )
                                }
                            }

                            fontSemibold35.drawString(startText, startX, textY, Color.WHITE.rgb)

                            val defaultColor = if (shouldPushToRight) Color.LIGHT_GRAY else Color.WHITE

                            val originalX = textX - 1

                            // This usually happens when a value rejects a change and auto-sets it to a default value.
                            if (shouldPushToRight) {
                                valueText = "($valueText)"
                                val valueWidth = fontSemibold35.getStringWidth(valueText)
                                moduleElement.settingsWidth = combinedWidth + valueWidth + 12
                                fontSemibold35.drawString(chosenText!!.string, textX, textY, Color.WHITE.rgb)
                                textX += valueWidth + 4
                            }

                            fontSemibold35.drawString(valueText, textX, textY, defaultColor.rgb)

                            highlightCursor(originalX)

                            yPos += 12
                        }
                    }

                    if (!supported) {
                        if (yPos > rowTop && maxX > minX) {
                            drawRect(minX, rowTop, maxX, yPos, unsupportedOverlayColor)
                        }

                        drawUnsupportedMark(maxX - 4, rowTop + fontSemibold35.fontHeight / 2 + 1)
                        if (mouseInViewport && mouseY in rowTop until yPos) {
                            hoveredSettingsReason = value.unsupportedReason
                        }
                    }
                    return false
                }

                @Suppress("LongMethod") // Packet group, mode, search, and row layout stay in one pass.
                fun renderValue(value: Value<*>): Boolean {
                    if (value !is Configurable) return renderLeaf(value)

                    val filter = value as? PacketFilter ?: value.owner as? PacketFilter
                    val list = filter?.let { packetLists.getOrPut(it) { PacketFilterList(it) } }
                    val category = value.name.takeIf { value !is PacketFilter }
                    val searching = list?.search?.get()?.isNotBlank() == true
                    val choices = list?.visible(category)
                    val children = if (list != null && category != null) choices.orEmpty()
                        else value.values.filter(::hasVisibleContent)
                    if (children.isEmpty()) return false

                    val groupSupported = value.isSupported()
                    val groupTop = yPos
                    val count = choices?.let { if (category == null) filter!!.selection.size else it.count { choice -> choice.get() } }
                    val total = if (category == null) PacketCatalog.packets.size else choices?.size
                    val label = value.name + if (count != null) " ($count/$total)" else ""
                    val textX = minX + if (list != null) 19 else if (groupSupported) 2 else 10
                    moduleElement.settingsWidth = fontSemibold35.getStringWidth(label) +
                        (textX - minX) + if (list == null && groupSupported) 16 else 26
                    val inHeader = mouseInViewport && mouseY in groupTop until groupTop + fontSemibold35.fontHeight + 1
                    if (mouseButton == 0 && inHeader) {
                        if (list != null && mouseX < minX + 18) {
                            if (list.toggle(category)) {
                                FileManager.saveConfig(FileManager.valuesConfig)
                                clickSound()
                            }
                        } else if (!searching || category == null) {
                            value.groupExpanded = !value.groupExpanded
                            if (!value.groupExpanded && list != null && chosenText?.value === list.search) chosenText = null
                            clickSound()
                        }
                        return true
                    }

                    val expanded = value.groupExpanded || searching && category != null
                    drawRect(minX, yPos - 1, maxX, yPos + fontSemibold35.fontHeight, Color(30, 30, 30).rgb)
                    if (list != null) {
                        fontSemibold35.drawString(list.selectionMark(category), minX + 2, yPos + 2,
                            if (list.enabled) Color.WHITE.rgb else Color.GRAY.rgb)
                    }
                    fontSemibold35.drawString(label, textX, yPos + 2,
                        if (groupSupported) Color(7, 152, 252).rgb else Color.GRAY.rgb)
                    fontSemibold35.drawString(if (expanded) "-" else "+", maxX - 6, yPos + 2, Color.WHITE.rgb)
                    val selectionInactive = list != null && !list.enabled
                    if (!groupSupported || selectionInactive) {
                        if (!groupSupported) drawRect(minX, groupTop - 1, maxX, groupTop + fontSemibold35.fontHeight, unsupportedOverlayColor)
                        drawUnsupportedMark(if (list == null) minX + 5 else maxX - 15,
                            groupTop + fontSemibold35.fontHeight / 2 + 1)
                    } else if (list != null && filter!!.selection.isEmpty() && category == null) {
                        fontSemibold35.drawString("!", maxX - 15, yPos + 2, Color(226, 186, 120).rgb)
                    }
                    if (inHeader) {
                        hoveredSettingsReason = value.unsupportedReason ?: when {
                            selectionInactive -> "Requires Mode = Selected"
                            searching -> "Select matching packet types"
                            list != null -> "Select all packet types in this group"
                            else -> null
                        }
                    }
                    yPos += fontSemibold35.fontHeight + 1
                    if (expanded) {
                        if (value is PacketFilter) {
                            val mode = value.findDeep("Mode") as ListValue
                            val text = "Mode:  ${if (mode.get() == "All") "§f" else "§7"}> All   ${if (mode.get() == "Selected") "§f" else "§7"}> Selected"
                            moduleElement.settingsWidth = fontSemibold35.getStringWidth(text) + 16
                            if (mouseButton == 0 && mouseInViewport && mouseY in yPos until yPos + 12) {
                                val selectedX = minX + fontSemibold35.getStringWidth("Mode:  > All   ")
                                mode.set(if (mouseX < selectedX) "All" else "Selected")
                                clickSound()
                                return true
                            }
                            fontSemibold35.drawString(text, minX + 2, yPos + 2, Color.WHITE.rgb)
                            yPos += 12
                            if (renderLeaf(list!!.search)) return true
                            if (searching && list.visible().isEmpty()) {
                                fontSemibold35.drawString("No matching packets", minX + 2, yPos + 2, Color.GRAY.rgb)
                                yPos += 12
                            }
                            for (child in children) {
                                if (child is Configurable && list.visible(child.name).isNotEmpty() && renderValue(child)) return true
                            }
                        } else for (child in children) {
                            if (renderValue(child)) return true
                        }
                    }
                    return false
                }

                for (value in moduleValues) {
                    if (renderValue(value)) return true
                }

                moduleElement.adjustWidth()

                val contentHeight =
                    (yPos - contentTop + moduleElement.settingsScrollOffset).coerceAtLeast(0)
                moduleElement.settingsContentHeight = contentHeight
                moduleElement.settingsHeight = contentHeight.coerceAtMost(maxViewportHeight)
                moduleElement.settingsScrollOffset = moduleElement.settingsScrollOffset.coerceIn(
                    0,
                    (contentHeight - moduleElement.settingsHeight).coerceAtLeast(0)
                )

                if (mouseButton != null && mouseInViewport) return true
                } finally {
                    GL11.glPopAttrib()
                }
                if (moduleElement.settingsContentHeight > moduleElement.settingsHeight && moduleElement.settingsHeight > 0) {
                    val thumbHeight = (moduleElement.settingsHeight * moduleElement.settingsHeight /
                        moduleElement.settingsContentHeight).coerceAtLeast(5)
                    val thumbTop = contentTop + (moduleElement.settingsHeight - thumbHeight) *
                        moduleElement.settingsScrollOffset / (moduleElement.settingsContentHeight - moduleElement.settingsHeight)
                    drawRect(maxX - 2, thumbTop, maxX, thumbTop + thumbHeight, Color.GRAY.rgb)
                }
            }
        }

        if (mouseButton == -1) {
            sliderValueHeld = null
        }

        return false
    }

    private fun hasVisibleContent(value: Value<*>): Boolean =
        value.shouldDisplay() && (value !is Configurable || value.values.any(::hasVisibleContent))

    private fun hasExpandedUnsupportedLeaf(value: Value<*>): Boolean =
        value.shouldDisplay() && (if (value is Configurable) {
            value.groupExpanded && value.values.any(::hasExpandedUnsupportedLeaf)
        } else {
            !value.isSupported()
        })

    private fun drawUnsupportedMark(x: Int, y: Int) {
        drawFilledCircle(x, y, 3f, unsupportedMarkColor)
        drawFilledCircle(x, y, 1.5f, unsupportedMarkHoleColor)
        RenderColor.color(unsupportedMarkColor.rgb)
        RenderHelper.drawLine((x - 2).toDouble(), (y - 2).toDouble(), (x + 2).toDouble(), (y + 2).toDouble(), 1f)
        RenderColor.color(Color.WHITE.rgb)
    }
}
