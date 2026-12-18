/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.fdpdropdown.impl
import net.ccbluex.liquidbounce.utils.input.safeKeyName

import net.ccbluex.liquidbounce.config.*
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule.colormode
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule.generateColor
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.BlackStyle.chosenText
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.BlackStyle.sliderValueHeld
import net.ccbluex.liquidbounce.utils.animations.Animation
import net.ccbluex.liquidbounce.utils.animations.Direction
import net.ccbluex.liquidbounce.utils.animations.impl.DecelerateAnimation
import net.ccbluex.liquidbounce.utils.animations.impl.EaseInOutQuad
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.fdpdropdown.utils.normal.Main
import net.ccbluex.liquidbounce.utils.render.*
import net.ccbluex.liquidbounce.utils.render.RenderTexture.drawTexture
import net.ccbluex.liquidbounce.utils.render.RenderTexture.updateTextureCache
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawCustomShapeWithRadius
import net.ccbluex.liquidbounce.utils.render.RenderPrimitives.drawRect
import net.ccbluex.liquidbounce.utils.render.RenderColor.resetColor
import net.ccbluex.liquidbounce.utils.render.RenderHelper.scissor
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawClickGuiArrow
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.fdpdropdown.utils.render.GuiEvents
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.KeyCapture
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.RangeController
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.SliderMath
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.ValueDispatcher
import net.ccbluex.liquidbounce.utils.ui.EditableText
import net.ccbluex.liquidbounce.ui.font.Fonts
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.render.ColorUtils
import net.ccbluex.liquidbounce.utils.render.ColorUtils.blendColors
import net.ccbluex.liquidbounce.utils.block.BlockUtils
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.TooltipLayout
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.drawTooltipOverlay
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.ScaledResolution
import net.minecraft.client.renderer.GlStateManager
import net.minecraft.client.renderer.OpenGlHelper
import org.lwjgl.input.Keyboard
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL11.glAlphaFunc
import java.awt.Color
import kotlin.math.*

class SettingComponents(private val module: Module) : Component() {
    var settingHeightScissor: Animation? = null
    private val keySettingAnimMap = HashMap<Module, Array<Animation>>()
    private val sliderintMap = HashMap<IntValue, Float>()
    private val sliderintAnimMap = HashMap<IntValue, Array<Animation>>()
    private val sliderBlockMap = HashMap<BlockValue, Float>()
    private val sliderBlockAnimMap = HashMap<BlockValue, Array<Animation>>()
    private val sliderfloatMap = HashMap<FloatValue, Float>()
    private val sliderfloatAnimMap = HashMap<FloatValue, Array<Animation>>()
    private val toggleAnimation = HashMap<BoolValue, Array<Animation>>()
    private val modeSettingAnimMap = HashMap<ListValue, Array<Animation>>()
    private val modeSettingClick = HashMap<ListValue, Boolean>()
    private val modesHoverAnimation = HashMap<ListValue, HashMap<String, Animation>>()
    private val sliderFloatRangeMap = HashMap<FloatRangeValue, Float>()
    private val sliderFloatRangeAnimMap = HashMap<FloatRangeValue, Array<Animation>>()
    private val sliderIntegerRangeMap = HashMap<IntRangeValue, Float>()
    private val sliderIntegerRangeAnimMap = HashMap<IntRangeValue, Array<Animation>>()
    private val fontValueMap = HashMap<FontValue, Float>()
    private val fontValueAnimMap = HashMap<FontValue, Array<Animation>>()
    private var binding: Module? = null
    private var bindingKeyValue: KeyBindValue? = null
    private var editingVec3: Vec3Value? = null
    private var editingVec3Component: Int = 0
    private var vec3Buffer: String = ""
    private var draggingNumber: Value<*>? = null
    var x: Float = 0f
    var y: Float = 0f
    var width: Float = 0f
    var rectHeight: Float = 0f
    var panelLimitY: Float = 0f
    var alphaAnimation: Int = 0
    var settingSize: Double = 0.0

    private val colorSettingAnimMap = HashMap<ColorValue, Array<Animation>>()
    private val colorPickerAnimationMap = HashMap<ColorValue, Animation>()

    init {
        keySettingAnimMap[module] = arrayOf(
            EaseInOutQuad(250, 1.0, Direction.BACKWARDS),
            DecelerateAnimation(225, 1.0, Direction.BACKWARDS)
        )

        for (setting in ValueDispatcher.allDeep(module)) {
            if (setting is FloatValue) {
                sliderfloatMap[setting] = 0f
                sliderfloatAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is IntValue) {
                sliderintMap[setting] = 0f
                sliderintAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is BlockValue) {
                sliderBlockMap[setting] = 0f
                sliderBlockAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is FloatRangeValue) {
                sliderFloatRangeMap[setting] = 0f
                sliderFloatRangeAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is IntRangeValue) {
                sliderIntegerRangeMap[setting] = 0f
                sliderIntegerRangeAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is BoolValue) {
                toggleAnimation[setting] = arrayOf(
                    DecelerateAnimation(225, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
            if (setting is ListValue) {
                modeSettingClick[setting] = false
                modeSettingAnimMap[setting] = arrayOf(
                    DecelerateAnimation(225, 1.0, Direction.BACKWARDS),
                    EaseInOutQuad(250, 1.0, Direction.BACKWARDS)
                )

                val modeMap = HashMap<String, Animation>()
                for (mode in setting.values) {
                    modeMap[mode] = DecelerateAnimation(225, 1.0, Direction.BACKWARDS)
                }
                modesHoverAnimation[setting] = modeMap
            }
            if (setting is ColorValue) {
                colorSettingAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
                colorPickerAnimationMap[setting] = DecelerateAnimation(300, 1.0, Direction.FORWARDS)

                setting.showPicker = false
                setting.hueSliderY
            }
            if (setting is FontValue) {
                fontValueMap[setting] = 0f
                fontValueAnimMap[setting] = arrayOf(
                    DecelerateAnimation(250, 1.0, Direction.BACKWARDS),
                    DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                )
            }
        }
    }

    override fun initGui() {
        chosenText = null
    }

    override fun keyTyped(typedChar: Char, keyCode: Int) {
        val bindingModule = binding
        if (bindingModule != null) {
            bindingModule.keyBind = KeyCapture.resolve(keyCode)
            binding = null
            return
        }

        val keyValue = bindingKeyValue
        if (keyValue != null) {
            if (!keyValue.isSupported()) {
                bindingKeyValue = null
                return
            }
            keyValue.set(KeyCapture.resolve(keyCode))
            bindingKeyValue = null
            return
        }

        if (editingVec3 != null) {
            if (editingVec3?.isSupported() == false) {
                editingVec3 = null
                vec3Buffer = ""
                return
            }
            when (keyCode) {
                Keyboard.KEY_ESCAPE, Keyboard.KEY_RETURN -> {
                    commitVec3()
                    editingVec3 = null
                }
                Keyboard.KEY_BACK -> {
                    if (vec3Buffer.isNotEmpty()) vec3Buffer = vec3Buffer.dropLast(1)
                }
                else -> {
                    if (!typedChar.isISOControl() && (typedChar.isDigit() || typedChar == '.' || typedChar == '-')) {
                        vec3Buffer += typedChar
                    }
                }
            }
            return
        }

        if (keyCode == Keyboard.KEY_RETURN) {
            chosenText = null
            return
        }

        val text = chosenText
        if (text != null) {
            if (!text.value.isSupported()) {
                chosenText = null
                return
            }
            if (keyCode == Keyboard.KEY_ESCAPE) {
                chosenText = null
                return
            }
            when (keyCode) {
                Keyboard.KEY_LEFT -> {
                    text.cursorIndex = max(text.cursorIndex - 1, 0)
                }
                Keyboard.KEY_RIGHT -> {
                    text.cursorIndex = min(text.cursorIndex + 1, text.string.length)
                }
                Keyboard.KEY_BACK -> {
                    if (text.string.isNotEmpty()) {
                        text.cursorIndex = text.cursorIndex.coerceIn(0, text.string.length)
                        if (text.cursorIndex > 0) {
                            val removalStart = text.cursorIndex - 1
                            val removalEnd = text.cursorIndex
                            if (removalStart < removalEnd && removalEnd <= text.string.length) {
                                text.string = text.string.removeRange(removalStart, removalEnd)
                                text.cursorIndex = removalStart
                            }
                        }
                    }
                }
                Keyboard.KEY_DELETE -> {
                    if (text.string.isNotEmpty()) {
                        text.cursorIndex = text.cursorIndex.coerceIn(0, text.string.length - 1)
                        if (text.cursorIndex < text.string.length) {
                            val removalStart = text.cursorIndex
                            val removalEnd = text.cursorIndex + 1
                            if (removalStart < removalEnd && removalEnd <= text.string.length) {
                                text.string = text.string.removeRange(removalStart, removalEnd)
                            }
                        }
                    }
                }
                else -> {
                    if (!typedChar.isISOControl()) {
                        text.cursorIndex = text.cursorIndex.coerceIn(0, text.string.length)
                        val insertionIndex = text.cursorIndex
                        text.string =
                            text.string.substring(0, insertionIndex) +
                                    typedChar +
                                    text.string.substring(insertionIndex)
                        text.cursorIndex = insertionIndex + 1
                    }
                }
            }

            val value = text.value
            if (value is TextValue || value is ColorValue) {
                when (value) {
                    is TextValue -> value.set(text.string, true)
                    is ColorValue -> {
                        try {
                            val numericString = text.string.filter { it.isDigit() }
                            if (numericString.isNotEmpty()) {
                                val intValue = numericString.toInt().coerceIn(0, 255)
                                text.string = intValue.toString()
                                when (value.rgbaIndex) {
                                    0 -> value.set(Color(intValue, value.get().green, value.get().blue, value.get().alpha), true)
                                    1 -> value.set(Color(value.get().red, intValue, value.get().blue, value.get().alpha), true)
                                    2 -> value.set(Color(value.get().red, value.get().green, intValue, value.get().alpha), true)
                                    3 -> value.set(Color(value.get().red, value.get().green, value.get().blue, intValue), true)
                                }
                            } else {
                                text.string = "0"
                            }
                        } catch (e: NumberFormatException) {
                            text.string = "0"
                        }
                    }
                    else -> { }
                }
            }

            return
        }
    }

    fun handle(mouseX: Int, mouseY: Int, button: Int, type: GuiEvents) {
        val textColor = Color(255, 255, 255, alphaAnimation)
        val inactiveTextColor = Color(145, 150, 158, alphaAnimation)
        val darkRectColor = Color(48, 50, 55, alphaAnimation)
        val darkRectHover = RenderColor.brighter(darkRectColor, .8f)

        val accent = colormode.equals("Color", ignoreCase = true)
        val index = 0
        val color2 = Color(generateColor(index).rgb)
        val colors = arrayOf(color2, color2)

        val accentedColor = RenderColor.applyOpacity(colors[0], alphaAnimation / 255f)
        val accentedColor2 = RenderColor.applyOpacity(colors[1], alphaAnimation / 255f)

        var count = 0.0
        var hoverDescription: String? = null

        fun renderSetting(setting: Value<*>): Boolean {
            val supported = setting.isSupported()
            val normalTextColor = textColor
            val normalAccentColor = accentedColor
            val normalAccentColor2 = accentedColor2
            val textColor = if (supported) normalTextColor else inactiveTextColor
            val accentedColor = if (supported) normalAccentColor else inactiveTextColor
            val accentedColor2 = if (supported) normalAccentColor2 else inactiveTextColor
            val eventType = if (supported) type else GuiEvents.DRAW

            if (!supported) {
                if (draggingNumber === setting) draggingNumber = null
                if (setting is ColorValue && sliderValueHeld === setting) {
                    sliderValueHeld = null
                    setting.lastChosenSlider = null
                }
                if (setting is KeyBindValue && bindingKeyValue === setting) bindingKeyValue = null
                if (setting is Vec3Value && editingVec3 === setting) {
                    editingVec3 = null
                    vec3Buffer = ""
                }
                if (chosenText?.value === setting) chosenText = null
            }

            val settingY = roundToHalf(y + (count * rectHeight)).toFloat()
            val desc = setting.description
            val reason = setting.unsupportedReason
            val hasTooltip = desc != null || reason != null
            if (hasTooltip && isClickable(settingY)
                && RenderHelper.isHovering(x, settingY, width, rectHeight, mouseX, mouseY)
            ) {
                hoverDescription = when {
                    reason != null && desc != null -> "$desc — $reason"
                    reason != null -> reason
                    else -> desc
                }
            }
            // ----- FloatValue -----
            if (setting is FloatValue) {

                val value = round(setting.value.toDouble(), 0.01).toFloat().toString() +
                        (setting.suffix?.let { " $it" } ?: "")
                val regularFontWidth = Fonts.InterMedium_18.stringWidth(setting.name + ": ").toFloat()
                val valueFontWidth = Fonts.InterMedium_18.stringWidth(value).toFloat()

                val titleX = x + width / 2f - (regularFontWidth + valueFontWidth) / 2f
                val titleY = (settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight)
                        - Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f + 1)

                GlStateManager.color(1f, 1f, 1f, 1f)
                Fonts.InterMedium_18.drawString(setting.name + ": ", titleX, titleY, textColor.rgb)
                Fonts.InterBold_18.drawString(value, titleX + regularFontWidth, titleY, textColor.rgb)

                val hoverAnimation = sliderfloatAnimMap[setting]!![0]
                val selectAnimtion = sliderfloatAnimMap[setting]!![1]

                val totalSliderWidth = width - 10
                val hoveringSlider = isClickable(settingY + 17)
                        && RenderHelper.isHovering(x + 5, settingY + 17, totalSliderWidth, 6f, mouseX, mouseY)

                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }
                hoverAnimation.direction = if (hoveringSlider || draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                selectAnimtion.direction = if (draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                if (eventType == GuiEvents.CLICK && hoveringSlider && button == 0) {
                    draggingNumber = setting
                }

                val currentValue = setting.value.toDouble()
                if (supported && draggingNumber != null && draggingNumber === setting) {
                    val percent = SliderMath.percentFromMouse(mouseX.toDouble(), (x + 5).toDouble(), totalSliderWidth.toDouble())
                    val newValue = SliderMath.valueFromPercent(percent, setting.minimum.toDouble(), setting.maximum.toDouble())
                    setting.set(newValue)
                }

                val sliderMath = SliderMath.percentOf(
                    currentValue, setting.minimum.toDouble(), setting.maximum.toDouble()
                )

                // Animate the slider position
                val oldSlider = sliderfloatMap[setting]!!
                val targetSlider = totalSliderWidth * sliderMath
                sliderfloatMap[setting] =
                    RenderUtils.animate(targetSlider.toDouble(), oldSlider.toDouble(), .1).toFloat()

                val sliderY = (settingY + 18)
                drawCustomShapeWithRadius(
                    x + 5, sliderY, totalSliderWidth, 3f, 1.5f,
                    RenderColor.applyOpacity(darkRectHover, (.4f + (.2 * hoverAnimation.output)).toFloat())
                )
                drawCustomShapeWithRadius(
                    x + 5, sliderY, max(4.0, sliderfloatMap[setting]!!.toDouble()).toFloat(), 3f, 1.5f,
                    if (accent) accentedColor2 else textColor
                )

                RenderHelper.setAlphaLimit(0f)
                RenderEffects.fakeCircleGlow(
                    (x + 4 + max(4.0, sliderfloatMap[setting]!!.toDouble())).toFloat(),
                    sliderY + 1.5f, 6f, Color.BLACK, .3f
                )
                RenderUtils.drawGoodCircle(
                    (x + 4 + max(4.0, sliderfloatMap[setting]!!.toDouble())),
                    (sliderY + 1.5f).toDouble(), 3.75f,
                    if (accent) accentedColor2.rgb else textColor.rgb
                )

                count += .5
            }

            // ----- FloatRangeValue -----
            if (setting is FloatRangeValue) {
                val slider1 = setting.get().start
                val slider2 = setting.get().endInclusive

                val text = "${setting.name}: ${round(slider1)} - ${round(slider2)}" +
                        (setting.suffix?.let { " $it" } ?: "")
                val regularFontWidth = Fonts.InterMedium_18.stringWidth(text).toFloat()

                val titleX = x + width / 2f - regularFontWidth / 2f
                val titleY = settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f

                Fonts.InterMedium_18.drawString(text, titleX, titleY, textColor.rgb)

                val totalSliderWidth = width - 10
                val sliderPosY = settingY + 18
                val color = if (accent) accentedColor2 else textColor

                val rangeMin = setting.minimum
                val rangeMax = setting.maximum

                val percent1 = (slider1 - rangeMin) / (rangeMax - rangeMin)
                val percent2 = (slider2 - rangeMin) / (rangeMax - rangeMin)

                val pixelPos1 = totalSliderWidth * percent1
                val pixelPos2 = totalSliderWidth * percent2

                val hoveringSlider = isClickable(sliderPosY - 1)
                        && RenderHelper.isHovering(x + 5, sliderPosY - 2, totalSliderWidth, 6f, mouseX, mouseY)

                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }

                if (eventType == GuiEvents.CLICK && hoveringSlider && button == 0) {
                    draggingNumber = setting
                }

                if (supported && draggingNumber == setting) {
                    val mousePercent = SliderMath.percentFromMouse(mouseX.toDouble(), (x + 5).toDouble(), totalSliderWidth.toDouble())
                    val newVal = (rangeMin + (rangeMax - rangeMin) * mousePercent)
                    if (RangeController.nearerThumb(newVal.toDouble(), slider1.toDouble(), slider2.toDouble()) == 0) {
                        setting.setFirst(newVal.coerceIn(rangeMin, slider2), false)
                    } else {
                        setting.setLast(newVal.coerceIn(slider1, rangeMax), false)
                    }
                }

                val updatedRange = setting.get()
                val newStart = updatedRange.start
                val newEnd = updatedRange.endInclusive

                val newPercent1 = (newStart - rangeMin) / (rangeMax - rangeMin)
                val newPercent2 = (newEnd - rangeMin) / (rangeMax - rangeMin)


                val pixel1 = totalSliderWidth * newPercent1
                val pixel2 = totalSliderWidth * newPercent2

                drawCustomShapeWithRadius(
                    x + 5, sliderPosY, totalSliderWidth, 3f, 1.5f,
                    RenderColor.applyOpacity(darkRectHover, (.4f))
                )
                drawCustomShapeWithRadius(
                    x + 5 + min(pixel1, pixel2), sliderPosY, abs(pixel2 - pixel1), 3f, 1.5f,
                    color
                )

                fun drawSliderCircle(px: Float) {
                    RenderEffects.fakeCircleGlow(x + 4 + px, sliderPosY + 1.5f, 6f, Color.BLACK, .3f)
                    RenderUtils.drawGoodCircle(
                        (x + 4 + px).toDouble(), sliderPosY + 1.5, 3.75f,
                        color.rgb
                    )
                }
                drawSliderCircle(pixel1)
                drawSliderCircle(pixel2)

                count += .5
            }

            // ----- IntValue -----
            if (setting is IntValue) {
                val value = roundX(setting.value.toDouble(), 1.0).toFloat().toString() +
                        (setting.suffix?.let { " $it" } ?: "")

                val regularFontWidth = Fonts.InterMedium_18.stringWidth(setting.name + ": ").toFloat()
                val valueFontWidth = Fonts.InterMedium_18.stringWidth(value).toFloat()

                val titleX = x + width / 2f - (regularFontWidth + valueFontWidth) / 2f
                val titleY = (settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight)
                        - Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f + 1)

                GlStateManager.color(1f, 1f, 1f, 1f)
                Fonts.InterMedium_18.drawString(setting.name + ": ", titleX, titleY, textColor.rgb)
                Fonts.InterBold_18.drawString(value, titleX + regularFontWidth, titleY, textColor.rgb)

                val hoverAnimation = sliderintAnimMap[setting]!![0]
                val selectAnimtion = sliderintAnimMap[setting]!![1]

                val totalSliderWidth = width - 10
                val hoveringSlider = isClickable(settingY + 17)
                        && RenderHelper.isHovering(x + 5, settingY + 17, totalSliderWidth, 6f, mouseX, mouseY)

                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }
                hoverAnimation.direction = if (hoveringSlider || draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                selectAnimtion.direction = if (draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                if (eventType == GuiEvents.CLICK && hoveringSlider && button == 0) {
                    draggingNumber = setting
                }

                val currentValue = setting.value.toDouble()
                if (supported && draggingNumber != null && draggingNumber === setting) {
                    val percent = SliderMath.percentFromMouse(mouseX.toDouble(), (x + 5).toDouble(), totalSliderWidth.toDouble())
                    val newValue = SliderMath.valueFromPercent(percent, setting.minimum.toDouble(), setting.maximum.toDouble()).roundToInt()
                    setting.set(newValue)
                }

                val sliderMath = SliderMath.percentOf(
                    currentValue, setting.minimum.toDouble(), setting.maximum.toDouble()
                )

                // Animate the slider position
                val oldSlider = sliderintMap[setting]!!
                val targetSlider = totalSliderWidth * sliderMath
                sliderintMap[setting] =
                    RenderUtils.animate(targetSlider.toDouble(), oldSlider.toDouble(), .1).toFloat()

                val sliderY = (settingY + 18)
                drawCustomShapeWithRadius(
                    x + 5, sliderY, totalSliderWidth, 3f, 1.5f,
                    RenderColor.applyOpacity(darkRectHover, (.4f + (.2 * hoverAnimation.output)).toFloat())
                )
                drawCustomShapeWithRadius(
                    x + 5, sliderY, max(4.0, sliderintMap[setting]!!.toDouble()).toFloat(), 3f, 1.5f,
                    if (accent) accentedColor2 else textColor
                )

                RenderHelper.setAlphaLimit(0f)
                RenderEffects.fakeCircleGlow(
                    (x + 4 + max(4.0, sliderintMap[setting]!!.toDouble())).toFloat(),
                    sliderY + 1.5f, 6f, Color.BLACK, .3f
                )
                RenderUtils.drawGoodCircle(
                    (x + 4 + max(4.0, sliderintMap[setting]!!.toDouble())),
                    (sliderY + 1.5f).toDouble(), 3.75f,
                    if (accent) accentedColor2.rgb else textColor.rgb
                )

                count += .5
            }

            // ----- BlockValue -----
            if (setting is BlockValue) {
                val blockId = setting.get()
                val blockName = BlockUtils.getBlockName(blockId)
                val value = "$blockName ($blockId)"

                val regularFontWidth = Fonts.InterMedium_18.stringWidth(setting.name + ": ").toFloat()
                val valueFontWidth = Fonts.InterMedium_18.stringWidth(value).toFloat()

                val titleX = x + width / 2f - (regularFontWidth + valueFontWidth) / 2f
                val titleY = (settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight)
                        - Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f + 1)

                GlStateManager.color(1f, 1f, 1f, 1f)
                Fonts.InterMedium_18.drawString(setting.name + ": ", titleX, titleY, textColor.rgb)
                Fonts.InterBold_18.drawString(value, titleX + regularFontWidth, titleY, textColor.rgb)

                val hoverAnimation = sliderBlockAnimMap[setting]!![0]
                val selectAnimtion = sliderBlockAnimMap[setting]!![1]

                val totalSliderWidth = width - 10
                val hoveringSlider = isClickable(settingY + 17)
                        && RenderHelper.isHovering(x + 5, settingY + 17, totalSliderWidth, 6f, mouseX, mouseY)

                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }
                hoverAnimation.direction = if (hoveringSlider || draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                selectAnimtion.direction = if (draggingNumber === setting) Direction.FORWARDS else Direction.BACKWARDS

                if (eventType == GuiEvents.CLICK && hoveringSlider && button == 0) {
                    draggingNumber = setting
                }

                val currentValue = setting.get().toDouble()
                if (supported && draggingNumber != null && draggingNumber === setting) {
                    val percent = SliderMath.percentFromMouse(mouseX.toDouble(), (x + 5).toDouble(), totalSliderWidth.toDouble())
                    val newValue = SliderMath.valueFromPercent(percent, setting.minimum.toDouble(), setting.maximum.toDouble()).roundToInt()
                    setting.set(newValue)
                }

                val sliderMath = SliderMath.percentOf(
                    currentValue, setting.minimum.toDouble(), setting.maximum.toDouble()
                )

                // Animate the slider position
                val oldSlider = sliderBlockMap[setting]!!
                val targetSlider = totalSliderWidth * sliderMath
                sliderBlockMap[setting] =
                    RenderUtils.animate(targetSlider.toDouble(), oldSlider.toDouble(), .1).toFloat()

                val sliderY = (settingY + 18)
                drawCustomShapeWithRadius(
                    x + 5, sliderY, totalSliderWidth, 3f, 1.5f,
                    RenderColor.applyOpacity(darkRectHover, (.4f + (.2 * hoverAnimation.output)).toFloat())
                )
                drawCustomShapeWithRadius(
                    x + 5, sliderY, max(4.0, sliderBlockMap[setting]!!.toDouble()).toFloat(), 3f, 1.5f,
                    if (accent) accentedColor2 else textColor
                )

                RenderHelper.setAlphaLimit(0f)
                RenderEffects.fakeCircleGlow(
                    (x + 4 + max(4.0, sliderBlockMap[setting]!!.toDouble())).toFloat(),
                    sliderY + 1.5f, 6f, Color.BLACK, .3f
                )
                RenderUtils.drawGoodCircle(
                    (x + 4 + max(4.0, sliderBlockMap[setting]!!.toDouble())),
                    (sliderY + 1.5f).toDouble(), 3.75f,
                    if (accent) accentedColor2.rgb else textColor.rgb
                )

                count += .5
            }

            // ----- IntegerRangeValue -----
            if (setting is IntRangeValue) {
                val slider1 = setting.get().first
                val slider2 = setting.get().last

                val text = "${setting.name}: $slider1 - $slider2" +
                        (setting.suffix?.let { " $it" } ?: "")
                val regularFontWidth = Fonts.InterMedium_18.stringWidth(text).toFloat()
                val color = if (accent) accentedColor2 else textColor

                val titleX = x + width / 2f - regularFontWidth / 2f
                val titleY = settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f

                Fonts.InterMedium_18.drawString(text, titleX, titleY, textColor.rgb)


                val totalSliderWidth = width - 10
                val sliderPosY = settingY + 18

                val rangeMin = setting.minimum
                val rangeMax = setting.maximum

                val percent1 = (slider1 - rangeMin) / (rangeMax - rangeMin)
                val percent2 = (slider2 - rangeMin) / (rangeMax - rangeMin)

                val pixelPos1 = totalSliderWidth * percent1
                val pixelPos2 = totalSliderWidth * percent2

                val hoveringSlider = isClickable(sliderPosY - 1)
                        && RenderHelper.isHovering(x + 5, sliderPosY - 2, totalSliderWidth, 6f, mouseX, mouseY)


                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }

                if (eventType == GuiEvents.CLICK && hoveringSlider && button == 0) {
                    draggingNumber = setting
                }

                if (supported && draggingNumber == setting) {
                    val mousePercent = SliderMath.percentFromMouse(mouseX.toDouble(), (x + 5).toDouble(), totalSliderWidth.toDouble())
                    val newVal = (rangeMin + (rangeMax - rangeMin) * mousePercent).toInt()
                    if (RangeController.nearerThumb(newVal.toDouble(), slider1.toDouble(), slider2.toDouble()) == 0) {
                        setting.setFirst(newVal.coerceIn(rangeMin, slider2), false)
                    } else {
                        setting.setLast(newVal.coerceIn(slider1, rangeMax), false)
                    }
                }

                val updatedRange = setting.get()
                val newStart = updatedRange.first
                val newEnd = updatedRange.last

                val newPercent1 = (newStart - rangeMin) / (rangeMax - rangeMin).toFloat()
                val newPercent2 = (newEnd - rangeMin) / (rangeMax - rangeMin).toFloat()

                val pixel1 = totalSliderWidth * newPercent1
                val pixel2 = totalSliderWidth * newPercent2



                drawCustomShapeWithRadius(
                    x + 5, sliderPosY, totalSliderWidth, 3f, 1.5f,
                    RenderColor.applyOpacity(darkRectHover, (.4f))
                )

                drawCustomShapeWithRadius(
                    x + 5 + min(pixel1, pixel2), sliderPosY, abs(pixel2 - pixel1), 3f, 1.5f,
                    color
                )

                fun drawSliderCircle(px: Float) {
                    RenderEffects.fakeCircleGlow(x + 4 + px, sliderPosY + 1.5f, 6f, Color.BLACK, .3f)
                    RenderUtils.drawGoodCircle(
                        (x + 4 + px).toDouble(), sliderPosY + 1.5, 3.75f,
                        color.rgb
                    )
                }
                drawSliderCircle(pixel1)
                drawSliderCircle(pixel2)

                count += .5
            }

            // ----- BoolValue -----
            if (setting is BoolValue) {
                val toggleAnims = toggleAnimation.getOrPut(setting) {
                    arrayOf(
                        DecelerateAnimation(225, 1.0, Direction.BACKWARDS),
                        DecelerateAnimation(200, 1.0, Direction.BACKWARDS)
                    )
                }
                val toggleAnim = toggleAnims[0]
                val hoverAnim = toggleAnims[1]

                RenderColor.resetColor()
                OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO)
                GlStateManager.enableBlend()

                Fonts.InterMedium_18.drawString(
                    setting.name,
                    roundToHalf((x + 4).toDouble()).toInt().toFloat(),
                    settingY + 5,
                    textColor.rgb
                )

                val switchWidth = 16f
                val hoveringSwitch = isClickable(settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) - 1)
                        && RenderHelper.isHovering(
                    x + width - (switchWidth + 6),
                    settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) - 1,
                    switchWidth, 8f, mouseX, mouseY
                )

                hoverAnim.direction = if (hoveringSwitch) Direction.FORWARDS else Direction.BACKWARDS

                if (eventType == GuiEvents.CLICK && hoveringSwitch && button == 0) {
                    setting.toggle()
                }

                toggleAnim.direction = if (setting.get()) Direction.FORWARDS else Direction.BACKWARDS
                RenderColor.resetColor()

                val accentCircle = if (accent)
                    RenderColor.applyOpacity(accentedColor, .8f)
                else
                    RenderColor.darker(textColor, .8f)

                drawCustomShapeWithRadius(
                    x + width - (switchWidth + 5.5f),
                    settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) + 2,
                    switchWidth, 4.5f, 2f,
                    RenderColor.interpolateColorC(
                        RenderColor.applyOpacity(darkRectHover, .5f),
                        accentCircle, toggleAnim.output.toFloat()
                    )
                )

                RenderEffects.fakeCircleGlow(
                    ((x + width - (switchWidth + 3))
                            + ((switchWidth - 5) * toggleAnim.output)).toFloat(),
                    settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) + 4,
                    6f, Color.BLACK, .3f
                )

                RenderColor.resetColor()
                drawCustomShapeWithRadius(
                    (x + width - (switchWidth + 6) + ((switchWidth - 5) * toggleAnim.output)).toFloat(),
                    settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) + 1,
                    6.5f, 6.5f, 3f, textColor
                )
            }

            // ----- ListValue -----
            if (setting is ListValue) {
                val hoverAnim = modeSettingAnimMap[setting]!![0]
                val openAnim = modeSettingAnimMap[setting]!![1]

                val hoveringModeRect = isClickable(settingY + 5)
                        && RenderHelper.isHovering(x + 5, settingY + 5, width - 10, rectHeight + 7, mouseX, mouseY)

                if (eventType == GuiEvents.CLICK && hoveringModeRect && button == 1) {
                    modeSettingClick[setting] = !modeSettingClick[setting]!!
                }
                hoverAnim.direction = if (hoveringModeRect) Direction.FORWARDS else Direction.BACKWARDS
                openAnim.direction = if (modeSettingClick[setting]!!) Direction.FORWARDS else Direction.BACKWARDS

                val math = (setting.values.size - 1) * rectHeight
                drawCustomShapeWithRadius(
                    x + 5,
                    (settingY + rectHeight + 2 + (12 * openAnim.output)).toFloat(),
                    width - 10,
                    (math * openAnim.output).toFloat(),
                    3f,
                    RenderColor.applyOpacity(darkRectHover, (.35f * openAnim.output).toFloat())
                )

                if (!openAnim.isDone && type == GuiEvents.DRAW) {
                    GL11.glEnable(GL11.GL_SCISSOR_TEST)
                    RenderHelper.scissor(
                        (x + 5).toDouble(),
                        (settingY + 7 + rectHeight + (3 * openAnim.output)).toFloat().toDouble(),
                        (width - 10).toDouble(),
                        (math * openAnim.output).toFloat().toDouble()
                    )
                }

                var modeCount = 0f
                for (mode in setting.values) {
                    if (mode.equals(setting.get(), ignoreCase = true)) continue

                    val modeY = ((settingY + rectHeight + 11
                            + ((8 + (modeCount * rectHeight)) * openAnim.output))
                            ).toFloat()
                    RenderColor.resetColor()

                    val hoveringMode = isClickable(modeY - 5)
                            && openAnim.direction == Direction.FORWARDS
                            && RenderHelper.isHovering(x + 5, modeY - 5, width - 10, rectHeight, mouseX, mouseY)

                    val modeHover = modesHoverAnimation[setting]!![mode]
                    modeHover!!.direction = if (hoveringMode) Direction.FORWARDS else Direction.BACKWARDS

                    if (modeHover.finished(Direction.FORWARDS) || !modeHover.isDone) {
                        drawCustomShapeWithRadius(
                            x + 5, modeY - 5, width - 10, rectHeight, 3f,
                            RenderColor.applyOpacity(textColor, (.2f * modeHover.output).toFloat())
                        )
                    }

                    if (eventType == GuiEvents.CLICK && button == 0 && hoveringMode) {
                        modeSettingClick[setting] = !modeSettingClick[setting]!!
                        setting.set(mode, true)
                    }
                    if (openAnim.isDone && openAnim.direction == Direction.FORWARDS || !openAnim.isDone) {
                        Fonts.InterMedium_18.drawString(
                            mode,
                            x + 13,
                            modeY,
                            RenderColor.applyOpacity(textColor, openAnim.output.toFloat()).rgb
                        )
                    }
                    modeCount++
                }

                if (!openAnim.isDone && type == GuiEvents.DRAW) {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST)
                }
                if (settingHeightScissor!!.isDone
                    && openAnim.isDone
                    && GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
                ) {
                    GL11.glDisable(GL11.GL_SCISSOR_TEST)
                }

                drawCustomShapeWithRadius(
                    x + 5, settingY + 5, width - 10, rectHeight + 7, 3f,
                    RenderColor.applyOpacity(darkRectHover, .45f)
                )

                if (!hoverAnim.isDone || hoverAnim.finished(Direction.FORWARDS)) {
                    drawCustomShapeWithRadius(
                        x + 5, settingY + 5, width - 10, rectHeight + 7, 3f,
                        RenderColor.applyOpacity(textColor, (.2f * hoverAnim.output).toFloat())
                    )
                }

                val selectRectWidth = ((width - 10) * openAnim.output).toFloat()
                if (openAnim.isDone && openAnim.direction == Direction.FORWARDS
                    || !openAnim.isDone
                ) {
                    drawCustomShapeWithRadius(
                        x + 5 + ((width - 10) / 2f - selectRectWidth / 2f),
                        settingY + rectHeight + 10.5f,
                        max(2.0, selectRectWidth.toDouble()).toFloat(), 1.5f, .5f,
                        if (accent) accentedColor2 else textColor
                    )
                }

                Fonts.InterMedium_14.drawString(
                    setting.name,
                    x + 13,
                    settingY + 9,
                    textColor.rgb
                )

                RenderColor.resetColor()
                Fonts.InterBold_18.drawString(
                    setting.get(),
                    x + 13,
                    (settingY + 17.5).toFloat(),
                    textColor.rgb
                )

                RenderColor.resetColor()
                RenderUtils.drawClickGuiArrow(
                    x + width - 15,
                    settingY + 17,
                    5f,
                    openAnim,
                    textColor.rgb
                )

                count += 1 + ((math / rectHeight) * openAnim.output)
            }

            // ----- TextValue -----
            if (setting is TextValue) {
                val startText = setting.name + ": "
                val valueText = setting.get()
                val titleX = x + 5f
                val textY = settingY + 4f
                val textX = titleX + Fonts.InterMedium_18.stringWidth(startText).toFloat()
                if (eventType == GuiEvents.CLICK) {
                    chosenText = if (mouseX.toFloat() in textX..(x + width) && mouseY.toFloat() in (textY - 2)..(textY + Fonts.InterMedium_18.height)) {
                        EditableText.forTextValue(setting)
                    } else null
                }
                var highlightCursor: (Float) -> Unit = {}
                chosenText?.let {
                    if (it.value == setting) {
                        val input = it.string
                        if (it.selectionActive()) {
                            val start = textX - 1 + Fonts.InterMedium_18.stringWidth(input.take(it.selectionStart!!)).toFloat()
                            val end = textX - 1 + Fonts.InterMedium_18.stringWidth(input.take(it.selectionEnd!!)).toFloat()
                            drawRect(start, textY - 3f, end, textY + Fonts.InterMedium_18.height - 2f, Color(7, 152, 252).rgb)
                        }
                        highlightCursor = { tx ->
                            val cursorX = tx + Fonts.InterMedium_18.stringWidth(input.take(it.cursorIndex)).toFloat()
                            drawRect(cursorX, textY - 3f, cursorX + 1f, textY + Fonts.InterMedium_18.height - 2f, Color.WHITE.rgb)
                        }
                    }
                }
                Fonts.InterMedium_18.drawString(startText, titleX, textY, textColor.rgb)
                Fonts.InterMedium_18.drawString(valueText, textX, textY, textColor.rgb)
                highlightCursor(textX)
                if (supported) setting.set(chosenText?.string ?: valueText, true)
                count++
            }

            // ----- FileValue -----
            if (setting is FileValue) {
                val startText = setting.name + ": "
                val valueText = setting.shortName
                val titleX = x + 5f
                val textY = settingY + 4f
                val textX = titleX + Fonts.InterMedium_18.stringWidth(startText).toFloat()

                val rowHovered = isClickable(textY - 2)
                        && RenderHelper.isHovering(
                    titleX,
                    textY - 2,
                    width - 10,
                    Fonts.InterMedium_18.height + 4f,
                    mouseX,
                    mouseY
                )

                if (rowHovered) {
                    drawCustomShapeWithRadius(
                        titleX, textY - 2, width - 10, Fonts.InterMedium_18.height + 4f, 2f,
                        RenderColor.applyOpacity(textColor, .15f)
                    )
                }

                if (eventType == GuiEvents.CLICK && rowHovered && button == 0) {
                    setting.openDialog()
                }

                Fonts.InterMedium_18.drawString(startText, titleX, textY, textColor.rgb)
                Fonts.InterMedium_18.drawString(valueText, textX, textY, textColor.rgb)
                count++
            }

            // ----- CurveValue -----
            if (setting is CurveValue) {
                Fonts.InterMedium_18.drawString(
                    setting.name,
                    x + 5,
                    settingY + 5,
                    textColor.rgb
                )

                val graphLeft = x + 5
                val graphRight = x + width - 5
                val graphWidth = graphRight - graphLeft
                val graphTop = settingY + 16
                val graphHeight = rectHeight * 1.6f
                val graphBottom = graphTop + graphHeight

                val color = if (accent) accentedColor2 else textColor

                drawCustomShapeWithRadius(
                    graphLeft, graphTop, graphWidth, graphHeight, 2f,
                    RenderColor.applyOpacity(darkRectHover, .4f)
                )
                RenderUtils.drawBorder(
                    graphLeft, graphTop, graphRight, graphBottom, 1f,
                    RenderColor.applyOpacity(textColor, .25f).rgb
                )

                val pointCount = setting.pointCount

                val hoveringGraph = isClickable(graphTop)
                        && RenderHelper.isHovering(graphLeft, graphTop, graphWidth, graphHeight, mouseX, mouseY)

                if (type == GuiEvents.RELEASE) {
                    draggingNumber = null
                }
                if (eventType == GuiEvents.CLICK && hoveringGraph && button == 0) {
                    draggingNumber = setting
                }
                if (supported && draggingNumber === setting && pointCount > 1) {
                    val rel = ((mouseX - graphLeft) / graphWidth).coerceIn(0f, 1f)
                    val nearest = (rel * (pointCount - 1)).roundToInt().coerceIn(0, pointCount - 1)
                    val newY = (1f - ((mouseY - graphTop) / graphHeight)).coerceIn(0f, 1f)
                    setting.setPoint(nearest, newY.toDouble())
                }

                val samples = max(2, graphWidth.roundToInt())
                var prevX = graphLeft.toDouble()
                var prevY = (graphTop + (1f - setting.sample(0f)) * graphHeight).toDouble()
                for (sampleIndex in 1..samples) {
                    val t = sampleIndex / samples.toFloat()
                    val curX = (graphLeft + t * graphWidth).toDouble()
                    val curY = (graphTop + (1f - setting.sample(t)) * graphHeight).toDouble()
                    RenderHelper.drawLine(prevX, prevY, curX, curY, 1f)
                    prevX = curX
                    prevY = curY
                }

                for (i in 0 until pointCount) {
                    val pt = if (pointCount > 1) i / (pointCount - 1f) else 0f
                    val dotX = (graphLeft + pt * graphWidth).toDouble()
                    val dotY = (graphTop + (1f - setting.getPoint(i)) * graphHeight).toDouble()
                    RenderUtils.drawGoodCircle(dotX, dotY, 2.5f, color.rgb)
                }

                count += 2
            }

            // ----- ColorValue -----
            if (setting is ColorValue) {
                val currentColor = setting.selectedColor()
                val labelText = setting.name + ":"
                Fonts.InterMedium_18.drawString(labelText, x + 5, settingY + 3, textColor.rgb)
                val colorCodeText = "#%08X".format(currentColor.rgb)
                Fonts.InterMedium_18.drawString(
                    colorCodeText,
                    x + 5,
                    settingY + 3 + Fonts.InterMedium_18.height + 2,
                    textColor.rgb
                )
                val previewSize = 9
                val previewX2 = x + width - 10
                val previewX1 = previewX2 - previewSize
                val previewY1 = settingY + 2
                val previewY2 = previewY1 + previewSize
                val previewColor = if (supported) currentColor else RenderColor.interpolateColorC(currentColor, inactiveTextColor, .55f)
                drawRect(previewX1, previewY1, previewX2, previewY2, previewColor.rgb)
                val rainbowPreviewX2 = previewX1 - previewSize
                val rainbowPreviewX1 = rainbowPreviewX2 - previewSize
                if (rainbowPreviewX1 > x + 4) {
                    val rainbowColor = ColorUtils.rainbow(setting.opacitySliderY)
                    drawRect(
                        rainbowPreviewX1,
                        previewY1,
                        rainbowPreviewX2,
                        previewY2,
                        if (supported) rainbowColor.rgb else RenderColor.interpolateColorC(rainbowColor, inactiveTextColor, .55f).rgb
                    )
                }
                val rainbow = setting.rainbow
                val hoveringColorPreview = isClickable(settingY + 2) &&
                        RenderHelper.isHovering(
                            previewX1,
                            previewY1,
                            previewSize.toFloat(),
                            previewSize.toFloat(),
                            mouseX,
                            mouseY
                        )
                val hoveringRainbowPreview = isClickable(settingY + 2) &&
                        (rainbowPreviewX1 > x + 4) &&
                        RenderHelper.isHovering(
                            rainbowPreviewX1,
                            previewY1,
                            previewSize.toFloat(),
                            previewSize.toFloat(),
                            mouseX,
                            mouseY
                        )
                if (eventType == GuiEvents.CLICK && button in arrayOf(0, 1)) {
                    if (hoveringColorPreview) {
                        if (button == 0 && rainbow) setting.rainbow = false
                        if (button == 1) setting.showPicker = !setting.showPicker
                    }
                    if (hoveringRainbowPreview) {
                        if (button == 0) setting.rainbow = true
                        if (button == 1) setting.showPicker = !setting.showPicker
                    }
                }
                val hexTextWidth = Fonts.InterMedium_18.stringWidth(colorCodeText).toFloat()
                val hexTextX = x + 5
                val hexTextY = settingY + 3 + Fonts.InterMedium_18.height + 2
                val hoveringHex = RenderHelper.isHovering(
                    hexTextX,
                    hexTextY,
                    hexTextWidth,
                    Fonts.InterMedium_18.height.toFloat(),
                    mouseX,
                    mouseY
                )
                if (eventType == GuiEvents.CLICK && button == 1 && hoveringHex) {
                    setting.showOptions = !setting.showOptions
                }

                val extraOptionsHeight: Float = if (setting.showOptions && !setting.showPicker) {
                    val rgbaLabels = listOf("R", "G", "B", "A")
                    GL11.glDisable(GL11.GL_SCISSOR_TEST)
                    OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO)
                    GlStateManager.disableBlend()
                    GlStateManager.disableAlpha()
                    GlStateManager.enableAlpha()
                    glAlphaFunc(GL11.GL_GREATER, 0.1f)
                    GlStateManager.color(1f, 1f, 1f, 1f)
                    val labelWidth = rgbaLabels.maxOf { Fonts.InterMedium_18.stringWidth(it).toFloat() }
                    val optionStartY = settingY + 3 + Fonts.InterMedium_18.height * 2 + 4
                    var optionY = optionStartY
                    rgbaLabels.forEachIndexed { index, label ->
                        val valueText = when (index) {
                            0 -> currentColor.red.toString()
                            1 -> currentColor.green.toString()
                            2 -> currentColor.blue.toString()
                            else -> currentColor.alpha.toString()
                        }
                        Fonts.InterMedium_18.drawString("$label:", x + 5, optionY, textColor.rgb)
                        val valueTextColor = if (chosenText?.value == setting && setting.rgbaIndex == index) {
                            Color.WHITE
                        } else {
                            Color.LIGHT_GRAY
                        }
                        Fonts.InterMedium_18.drawString(valueText, x + 5 + labelWidth + 10, optionY, valueTextColor.rgb)
                        val valueWidth = Fonts.InterMedium_18.stringWidth(valueText).toFloat()
                        val rgbaTextX = x + 5 + labelWidth + 10
                        val rgbaTextY = optionY - 2
                        val rgbaTextWidth = valueWidth
                        val rgbaTextHeight = Fonts.InterMedium_18.height + 4
                        val rgbaClicked = eventType == GuiEvents.CLICK && button == 0 &&
                            mouseX.toFloat() in rgbaTextX..rgbaTextX + rgbaTextWidth &&
                            mouseY.toFloat() in rgbaTextY..rgbaTextY + rgbaTextHeight
                        if (rgbaClicked) {
                            chosenText = EditableText.forRGBA(setting, index)
                            setting.rgbaIndex = index
                        }
                        optionY += Fonts.InterMedium_18.height + 4
                    }
                    optionY - optionStartY
                } else {
                    0f
                }
                val colorPickerWidth = 75
                val colorPickerHeight = 50
                val hueSliderWidth = 7
                val hueSliderHeight = 50
                val spacingBetweenSliders = 5
                val colorPickerStartX = (x + 5).toInt()
                val colorPickerStartY = (settingY + 15 + extraOptionsHeight).toInt()
                val colorPickerEndX = colorPickerStartX + colorPickerWidth
                val colorPickerEndY = colorPickerStartY + colorPickerHeight
                val hueSliderX = colorPickerEndX + spacingBetweenSliders
                val hueSliderEndY = colorPickerStartY + hueSliderHeight
                val opacityStartX = hueSliderX + hueSliderWidth + spacingBetweenSliders
                val opacityEndX = opacityStartX + hueSliderWidth
                val hueVal = if (rainbow) {
                    Color.RGBtoHSB(currentColor.red, currentColor.green, currentColor.blue, null)[0]
                } else {
                    setting.hueSliderY
                }
                if (setting.showPicker) {
                    drawRect(colorPickerStartX, colorPickerStartY, colorPickerEndX, colorPickerEndY, RenderColor.applyOpacity(Color(48, 50, 55, alphaAnimation), 0.8f).rgb)
                    setting.updateTextureCache(
                        id = 0,
                        hue = hueVal,
                        width = colorPickerWidth,
                        height = colorPickerHeight,
                        generateImage = { image, _ ->
                            for (px in 0 until colorPickerWidth) {
                                for (py in 0 until colorPickerHeight) {
                                    val localS = px / colorPickerWidth.toFloat()
                                    val localB = 1.0f - (py / colorPickerHeight.toFloat())
                                    val rgb = Color.HSBtoRGB(hueVal, localS, localB)
                                    image.setRGB(px, py, rgb)
                                }
                            }
                        },
                        drawAt = { id ->
                            drawTexture(id, colorPickerStartX, colorPickerStartY, colorPickerWidth, colorPickerHeight)
                        }
                    )
                    val markerX = (colorPickerStartX..colorPickerEndX).lerpWith(setting.colorPickerPos.x)
                    val markerY = (colorPickerStartY..colorPickerEndY).lerpWith(setting.colorPickerPos.y)
                    RenderUtils.drawBorder(markerX - 2f, markerY - 2f, markerX + 3f, markerY + 3f, 1.5f, Color.WHITE.rgb)
                    setting.updateTextureCache(
                        id = 1,
                        hue = hueVal,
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
                            drawTexture(id, hueSliderX, colorPickerStartY, hueSliderWidth, hueSliderHeight)
                        }
                    )
                    setting.updateTextureCache(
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
                                    val checkerboardColor = if ((gridY + gridX) % 2 == 0) Color.WHITE.rgb else Color.BLACK.rgb
                                    val alphaVal = ((1 - y.toFloat() / hueSliderHeight.toFloat()) * 255).roundToInt()
                                    val finalColor = blendColors(Color(checkerboardColor), currentColor.withAlpha(alphaVal))
                                    image.setRGB(x, y, finalColor.rgb)
                                }
                            }
                        },
                        drawAt = { id ->
                            drawTexture(id, opacityStartX, colorPickerStartY, hueSliderWidth, hueSliderHeight)
                        }
                    )
                    val hueMarkerY = (colorPickerStartY..(colorPickerStartY + hueSliderHeight)).lerpWith(hueVal)
                    RenderUtils.drawBorder(hueSliderX - 1f, hueMarkerY - 1f, hueSliderX + hueSliderWidth + 1f, hueMarkerY + 1f, 1.5f, Color.WHITE.rgb)
                    val opacityMarkerY = (colorPickerStartY..(colorPickerStartY + hueSliderHeight)).lerpWith(1 - setting.opacitySliderY)
                    RenderUtils.drawBorder(opacityStartX - 1f, opacityMarkerY - 1f, opacityEndX + 1f, opacityMarkerY + 1f, 1.5f, Color.WHITE.rgb)
                    val inColorPicker = (mouseX in colorPickerStartX until colorPickerEndX &&
                            mouseY in colorPickerStartY until colorPickerEndY)
                    val inHueSlider = (mouseX in (hueSliderX - 1)..(hueSliderX + hueSliderWidth + 1) &&
                            mouseY in colorPickerStartY until (colorPickerStartY + hueSliderHeight))
                    val inOpacitySlider = (mouseX in (opacityStartX - 1)..(opacityEndX + 1) &&
                            mouseY in colorPickerStartY until (colorPickerStartY + hueSliderHeight))
                    val sliderType = setting.lastChosenSlider
                    val clickedColourSlider = eventType == GuiEvents.CLICK && button == 0 &&
                        (inColorPicker || inHueSlider || inOpacitySlider)
                    val draggingColourSlider = sliderValueHeld == setting && setting.lastChosenSlider != null
                    if (supported && (clickedColourSlider || draggingColourSlider)) {
                        if (inColorPicker && (sliderType == null || sliderType == ColorValue.SliderType.COLOR)) {
                            val newS = ((mouseX - colorPickerStartX) / colorPickerWidth.toFloat()).coerceIn(0f, 1f)
                            val newB = (1.0f - (mouseY - colorPickerStartY) / colorPickerHeight.toFloat()).coerceIn(0f, 1f)
                            setting.colorPickerPos.x = newS
                            setting.colorPickerPos.y = 1 - newB
                        }
                        var finalColor = Color(Color.HSBtoRGB(setting.hueSliderY, setting.colorPickerPos.x, 1 - setting.colorPickerPos.y))
                        if (inHueSlider && (sliderType == null || sliderType == ColorValue.SliderType.HUE)) {
                            setting.hueSliderY = ((mouseY - colorPickerStartY) / hueSliderHeight.toFloat()).coerceIn(0f, 1f)
                            finalColor = Color(Color.HSBtoRGB(setting.hueSliderY, setting.colorPickerPos.x, 1 - setting.colorPickerPos.y))
                        }
                        if (inOpacitySlider && (sliderType == null || sliderType == ColorValue.SliderType.OPACITY)) {
                            setting.opacitySliderY = 1 - ((mouseY - colorPickerStartY) / hueSliderHeight.toFloat()).coerceIn(0f, 1f)
                        }
                        finalColor = finalColor.withAlpha((setting.opacitySliderY * 255).roundToInt())
                        sliderValueHeld = setting
                        withDelayedSave {
                            setting.set(finalColor, true)
                        }
                        if (button == 0) {
                            setting.lastChosenSlider = when {
                                inColorPicker -> ColorValue.SliderType.COLOR
                                inHueSlider -> ColorValue.SliderType.HUE
                                inOpacitySlider -> ColorValue.SliderType.OPACITY
                                else -> null
                            }
                        }
                    }
                    count += ((colorPickerHeight +  extraOptionsHeight) / rectHeight) + 0.5f
                } else {
                    count += ( extraOptionsHeight / rectHeight) + 0.2f
                }
                GL11.glDisable(GL11.GL_SCISSOR_TEST)
                OpenGlHelper.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO)
                GlStateManager.disableBlend()
                GlStateManager.disableAlpha()
                GlStateManager.enableAlpha()
                glAlphaFunc(GL11.GL_GREATER, 0.1f)
                GlStateManager.color(1f, 1f, 1f, 1f)
            }

            // ----- FontValue -----
            if (setting is FontValue) {
                val displayText = setting.displayName

                val regularFontWidth = Fonts.InterMedium_18.stringWidth(displayText).toFloat()

                val titleX = x + width / 2f - regularFontWidth / 2f
                val titleY = settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f

                Fonts.InterMedium_18.drawString(displayText, titleX, titleY, textColor.rgb)

                val hoverWidth = regularFontWidth + 10f
                val hoverHeight = rectHeight
                val hoveringFont = isClickable(settingY) &&
                        RenderHelper.isHovering(
                            titleX - 5f,
                            settingY,
                            hoverWidth,
                            hoverHeight,
                            mouseX,
                            mouseY
                        )

                if (eventType == GuiEvents.CLICK && hoveringFont) {
                    if (button == 0) {
                        setting.next()
                    } else if (button == 1) {
                        setting.previous()
                    }
                }

                count += 0.5
            }

            // ----- MultiSelectValue -----
            if (setting is MultiSelectValue) {
                Fonts.InterMedium_18.drawString(
                    setting.name,
                    roundToHalf((x + 4).toDouble()).toInt().toFloat(),
                    settingY + 5,
                    textColor.rgb
                )
                count += 0.5

                for (choice in setting.choices) {
                    val rowY = roundToHalf(y + (count * rectHeight)).toFloat()
                    val selected = setting.isSelected(choice)

                    val hoveringRow = isClickable(rowY + 2)
                            && RenderHelper.isHovering(x + 5, rowY + 2, width - 10, rectHeight - 1, mouseX, mouseY)

                    if (hoveringRow) {
                        drawCustomShapeWithRadius(
                            x + 5, rowY + 2, width - 10, rectHeight - 1, 2f,
                            RenderColor.applyOpacity(textColor, .15f)
                        )
                    }

                    if (eventType == GuiEvents.CLICK && hoveringRow && button == 0) {
                        setting.toggle(choice)
                    }

                    val boxSize = 6f
                    val boxX = x + width - (boxSize + 6)
                    val boxY = rowY + (rectHeight - boxSize) / 2f
                    drawCustomShapeWithRadius(
                        boxX, boxY, boxSize, boxSize, 1.5f,
                        if (selected) (if (accent) accentedColor2 else textColor)
                        else RenderColor.applyOpacity(darkRectHover, .5f)
                    )

                    Fonts.InterMedium_18.drawString(
                        choice,
                        x + 13,
                        rowY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f,
                        textColor.rgb
                    )

                    count += 0.5
                }
            }

            // ----- KeyBindValue -----
            if (setting is KeyBindValue) {
                val displayKey = if (bindingKeyValue === setting) "..." else setting.keyName
                val label = "${setting.name}: "

                Fonts.InterMedium_18.drawString(
                    label,
                    x + 5,
                    settingY + Fonts.InterMedium_18.getMiddleOfBox(rectHeight) / 2f,
                    textColor.rgb
                )

                val keyWidth = Fonts.InterBold_18.stringWidth(displayKey).toFloat()
                val keyBoxWidth = keyWidth + 10f
                val keyBoxX = x + width - (keyBoxWidth + 5)
                val keyBoxY = settingY + 3f
                val keyBoxHeight = Fonts.InterBold_18.height + 4f

                val hoveringKey = isClickable(keyBoxY)
                        && RenderHelper.isHovering(keyBoxX, keyBoxY, keyBoxWidth, keyBoxHeight, mouseX, mouseY)

                drawCustomShapeWithRadius(
                    keyBoxX, keyBoxY, keyBoxWidth, keyBoxHeight, 2f,
                    RenderColor.applyOpacity(darkRectHover, if (hoveringKey || bindingKeyValue === setting) .6f else .4f)
                )

                Fonts.InterBold_18.drawString(
                    displayKey,
                    keyBoxX + 5,
                    keyBoxY + 3,
                    if (accent) accentedColor2.rgb else textColor.rgb
                )

                if (eventType == GuiEvents.CLICK && hoveringKey && button == 0) {
                    bindingKeyValue = setting
                    return true
                }

                count += 0.5
            }

            // ----- Vec3Value -----
            if (setting is Vec3Value) {
                Fonts.InterMedium_18.drawString(
                    setting.name,
                    x + 5,
                    settingY + 5,
                    textColor.rgb
                )

                val labels = arrayOf("X", "Y", "Z")
                val fieldWidth = (width - 10 - 8) / 3f
                val fieldY = settingY + 16f
                val fieldHeight = Fonts.InterMedium_18.height + 4f

                for (i in 0 until 3) {
                    val fieldX = x + 5 + i * (fieldWidth + 4)
                    val editingThis = editingVec3 === setting && editingVec3Component == i
                    val componentText = if (editingThis) vec3Buffer
                        else round(setting.value[i], 0.01).toString()

                    val hoveringField = isClickable(fieldY)
                            && RenderHelper.isHovering(fieldX, fieldY, fieldWidth, fieldHeight, mouseX, mouseY)

                    if (eventType == GuiEvents.CLICK && hoveringField && button == 0) {
                        commitVec3()
                        editingVec3 = setting
                        editingVec3Component = i
                        vec3Buffer = round(setting.value[i], 0.01).toString()
                    }

                    drawCustomShapeWithRadius(
                        fieldX, fieldY, fieldWidth, fieldHeight, 2f,
                        RenderColor.applyOpacity(darkRectHover, if (editingThis) .6f else .4f)
                    )

                    Fonts.InterMedium_18.drawString(
                        labels[i],
                        fieldX + 3,
                        fieldY + 3,
                        RenderColor.applyOpacity(textColor, .6f).rgb
                    )

                    val displayText = if (editingThis) "$componentText|" else componentText
                    Fonts.InterMedium_18.drawString(
                        displayText,
                        fieldX + 11,
                        fieldY + 3,
                        textColor.rgb
                    )
                }

                count += 1
            }
            if (!supported) drawUnsupportedMarker(x + 2f, settingY + rectHeight / 2f, inactiveTextColor, darkRectColor)

            // Render the key bind
            val bind = (safeKeyName(module.keyBind) ?: "None")
            val hoveringBindRect = isClickable(
                y + Fonts.InterBold_18.getMiddleOfBox(rectHeight) - 1
            ) && RenderHelper.isHovering(
                x + width - (Fonts.InterBold_18.stringWidth(bind) + 10),
                y + Fonts.InterBold_18.getMiddleOfBox(rectHeight) - 1,
                (Fonts.InterBold_18.stringWidth(bind) + 8).toFloat(),
                (Fonts.InterBold_18.height + 6).toFloat(),
                mouseX, mouseY
            )

            if (type == GuiEvents.CLICK && hoveringBindRect && button == 0) {
                binding = module
                return true
            }

            val animations =
                keySettingAnimMap[module]!!
            animations[1].direction = if (binding === module) Direction.FORWARDS else Direction.BACKWARDS
            animations[0].direction = if (hoveringBindRect) Direction.FORWARDS else Direction.BACKWARDS

            // (Any extra code for rendering the bind rectangle is commented out below)
            /*
             int offsetX = 10;
             float bindButtonY = y + 4; // Adjust as needed

             RoundedUtil.drawRound(
                 x + width - (Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.stringWidth(bind) + 12) + offsetX,
                 bindButtonY,
                 (float) (Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.stringWidth(bind) + 8),
                 Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.getHeight() + 6,
                 5,
                 RenderColor.applyOpacity(darkRectHover, (float) (.4 + (.2 * animations[0].getOutput())))
             );

             Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.drawString(
                 bind,
                 x + width - (Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.stringWidth(bind) + 9) + offsetX,
                 bindButtonY + Fonts.SFBOLD.SFBOLD_18.SFBOLD_18.getMiddleOfBox(rectHeight) + 1,
                 RenderColor.interpolateColor(
                     textColor.getRGB(),
                     accentedColor2.getRGB(),
                     (float) animations[1].getOutput()
                 )
             );
            */
            count++
            return false
        }

        fun renderNode(setting: Value<*>): Boolean {
            if (setting is Configurable) {
                val groupY = roundToHalf(y + (count * rectHeight)).toFloat()
                val groupSupported = setting.isSupported()
                val groupTextColor = if (groupSupported) textColor else inactiveTextColor
                val groupAccentColor = if (groupSupported) {
                    if (accent) accentedColor2 else textColor
                } else {
                    inactiveTextColor
                }

                // Section bar behind the group header so nested settings read as a clear block.
                drawCustomShapeWithRadius(
                    x + 4, groupY + 2, width - 8, rectHeight * 0.8f - 2, 2f,
                    RenderColor.applyOpacity(darkRectHover, .5f)
                )
                drawCustomShapeWithRadius(
                    x + 4, groupY + 2, 2f, rectHeight * 0.8f - 2, 1f,
                    groupAccentColor
                )

                val arrow = if (setting.groupExpanded) "-" else "+"
                Fonts.InterBold_18.drawString(arrow, x + 9, groupY + 5, groupTextColor.rgb)
                Fonts.InterBold_18.drawString(setting.name, x + 17, groupY + 5, groupTextColor.rgb)

                // Hit-box must match the 0.8-row advance, otherwise it bleeds over the first
                // child row; consuming the toggle click keeps the same pass from re-entering
                // the freshly expanded children with the same event.
                val headerHover = isClickable(groupY + 2)
                        && RenderHelper.isHovering(x + 5, groupY + 2, width - 10, rectHeight * 0.8f - 2, mouseX, mouseY)
                val groupDescription = setting.description
                val groupReason = setting.unsupportedReason
                if (headerHover && (groupDescription != null || groupReason != null)) {
                    hoverDescription = when {
                        groupReason != null && groupDescription != null -> "$groupDescription — $groupReason"
                        groupReason != null -> groupReason
                        else -> groupDescription
                    }
                }
                if (!groupSupported) {
                    drawUnsupportedMarker(x + 2f, groupY + rectHeight * 0.4f, inactiveTextColor, darkRectColor)
                }
                if (type == GuiEvents.CLICK && headerHover && button == 0) {
                    setting.groupExpanded = !setting.groupExpanded
                    return true
                }

                count += 0.8

                if (setting.groupExpanded) {
                    for (child in setting.values) {
                        if (settingVisible(child) && renderNode(child)) return true
                    }
                }
                return false
            }
            return renderSetting(setting)
        }

        for (setting in ValueDispatcher.visible(module)) {
            if (settingVisible(setting) && renderNode(setting)) return
        }

        settingSize = count

        if (type == GuiEvents.DRAW) {
            hoverDescription?.let { drawSettingTooltip(it, mouseX, mouseY) }
        }
    }

    private fun drawSettingTooltip(text: String, mouseX: Int, mouseY: Int) {
        val resolution = ScaledResolution(Minecraft.getMinecraft())
        val viewport = TooltipLayout.Viewport.centered(
            resolution.scaledWidth.toFloat(), resolution.scaledHeight.toFloat(), scale.coerceAtLeast(0.01f)
        )
        val font = Fonts.InterMedium_18
        val tip = TooltipLayout.measure(text, TooltipLayout.Point(mouseX, mouseY), viewport, font.height, font::stringWidth) ?: return
        drawTooltipOverlay {
            drawRect(tip.x, tip.y, tip.right, tip.bottom, 0xF0141414.toInt())
            RenderUtils.drawBorder(tip.x, tip.y, tip.right, tip.bottom, 1f, 0xFF464646.toInt())
            tip.lines.forEachIndexed { index, line ->
                font.drawString(line, tip.textX, tip.textY(index), Color.WHITE.rgb)
            }
        }
    }

    override fun drawScreen(mouseX: Int, mouseY: Int) {
        handle(mouseX, mouseY, -1, GuiEvents.DRAW)
    }

    override fun mouseClicked(mouseX: Int, mouseY: Int, button: Int) {
        handle(mouseX, mouseY, button, GuiEvents.CLICK)
    }

    override fun mouseReleased(mouseX: Int, mouseY: Int, state: Int) {
        handle(mouseX, mouseY, state, GuiEvents.RELEASE)
    }

    private fun withDelayedSave(block: () -> Unit) {
        block()
    }

    private fun commitVec3() {
        val target = editingVec3 ?: return
        if (!target.isSupported()) {
            editingVec3 = null
            vec3Buffer = ""
            return
        }
        val parsed = vec3Buffer.toDoubleOrNull() ?: return
        when (editingVec3Component) {
            0 -> target.x = parsed
            1 -> target.y = parsed
            2 -> target.z = parsed
        }
    }

    /**
     * A setting renders when it passes its own visibility gate, and - for a nested group - only when it
     * has at least one visible descendant, so groups whose children are all hidden or excluded
     * disappear instead of leaving an empty header.
     */
    private fun settingVisible(value: Value<*>): Boolean =
        value.shouldDisplay() && (value !is Configurable || value.values.any { settingVisible(it) })

    private fun drawUnsupportedMarker(centerX: Float, centerY: Float, color: Color, background: Color) {
        RenderPrimitives.drawCircle(centerX, centerY, 2f, color.rgb)
        RenderPrimitives.drawCircle(centerX, centerY, 1f, background.rgb)
        RenderPrimitives.drawLine(
            (centerX - 1.4f).toDouble(),
            (centerY + 1.4f).toDouble(),
            (centerX + 1.4f).toDouble(),
            (centerY - 1.4f).toDouble(),
            color.rgb,
            1f
        )
    }

    private fun isClickable(y: Float): Boolean {
        return y > panelLimitY && y < panelLimitY + 17 + Main.allowedClickGuiHeight
    }

    companion object {
        var scale: Float = 0f
    }
}
