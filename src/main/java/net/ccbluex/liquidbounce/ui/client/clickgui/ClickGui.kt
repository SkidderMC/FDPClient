/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui

import kotlinx.coroutines.*
import net.ccbluex.liquidbounce.FDPClient.CLIENT_NAME
import net.ccbluex.liquidbounce.FDPClient.moduleManager
import net.ccbluex.liquidbounce.config.SettingsUtils
import net.ccbluex.liquidbounce.handler.api.ClientApi
import net.ccbluex.liquidbounce.handler.api.autoSettingsList
import net.ccbluex.liquidbounce.handler.api.loadSettings
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule.scale
import net.ccbluex.liquidbounce.features.module.modules.client.ClickGUIModule.scrolls
import net.ccbluex.liquidbounce.features.module.modules.client.HUDModule.guiColor
import net.ccbluex.liquidbounce.file.FileManager.clickGuiConfig
import net.ccbluex.liquidbounce.file.FileManager.saveConfig
import net.ccbluex.liquidbounce.ui.client.clickgui.elements.ButtonElement
import net.ccbluex.liquidbounce.ui.client.clickgui.elements.ModuleElement
import net.ccbluex.liquidbounce.ui.client.clickgui.style.Style
import net.ccbluex.liquidbounce.ui.client.clickgui.style.core.GuiClickGuiFavorites
import net.ccbluex.liquidbounce.ui.client.clickgui.style.styles.BlackStyle
import net.ccbluex.liquidbounce.ui.client.hud.HUD
import net.ccbluex.liquidbounce.features.module.modules.client.HudDesigner
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Notification
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Type
import net.ccbluex.liquidbounce.ui.font.AWTFontRenderer.Companion.assumeNonVolatile
import net.ccbluex.liquidbounce.utils.client.ClientUtils
import net.ccbluex.liquidbounce.utils.client.asResourceLocation
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.client.playSound
import net.ccbluex.liquidbounce.utils.kotlin.SharedScopes
import net.ccbluex.liquidbounce.utils.render.RenderUtils.deltaTime
import net.ccbluex.liquidbounce.utils.render.RenderEffects.drawBloom
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawImage
import net.minecraft.client.gui.GuiButton
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.renderer.GlStateManager.disableLighting
import net.minecraft.client.renderer.RenderHelper
import net.minecraft.util.ResourceLocation
import org.lwjgl.input.Keyboard
import org.lwjgl.input.Mouse
import org.lwjgl.opengl.GL11.glPopMatrix
import org.lwjgl.opengl.GL11.glPushMatrix
import org.lwjgl.opengl.GL11.glScaled
import java.awt.Color
import kotlin.math.roundToInt

object ClickGui : GuiScreen() {

    // Note: hash key = [Panel.name]
    val panels = linkedSetOf<Panel>()
    private val hudIcon = ResourceLocation("${CLIENT_NAME.lowercase()}/custom_hud_icon.png")
    var style: Style = BlackStyle
    val search = ModuleSearch()
    private lateinit var favoritesButton: GuiButton
    private var mouseX = 0
        set(value) {
            field = value.coerceAtLeast(0)
        }
    private var mouseY = 0
        set(value) {
            field = value.coerceAtLeast(0)
        }

    private var autoScrollY: Int? = null

    // Used when closing ClickGui using its key bind, prevents it from getting closed instantly after getting opened.
    // Caused by keyTyped being called along with onKey that opens the ClickGui.
    private var ignoreClosing = false

    fun setDefault() {
        panels.clear()

        val width = 100
        val height = 18
        var yPos = 5

        for (category in Category.entries) {
            panels += Panel(
                category.displayName,
                x = 100,
                y = yPos,
                width,
                height,
                false,
                moduleManager[category].map(::ModuleElement)
            )

            yPos += 20
        }

        yPos += 20

        // Settings Panel
        yPos += 20
        panels += setupSettingsPanel(100, yPos, width, height)
    }

    private fun setupSettingsPanel(xPos: Int = 100, yPos: Int, width: Int, height: Int): Panel {
        val list = autoSettingsList?.map { setting ->
            ButtonElement(setting.name, { Integer.MAX_VALUE }) {
                SharedScopes.IO.launch {
                    try {
                        chat("Loading settings...")

                        // Load settings and apply them
                        val settings = ClientApi.getSettingsScript(settingId = setting.settingId)

                        chat("Applying settings...")
                        SettingsUtils.applyScript(settings)

                        chat("§6Settings applied successfully.")
                        HUD.addNotification(Notification("Updated Settings", "!!!", Type.INFO, 60))
                        mc.playSound("random.anvil_use".asResourceLocation())
                    } catch (e: Exception) {
                        ClientUtils.LOGGER.error("Failed to load settings", e)
                        chat("Failed to load settings: ${e.message}")
                    }
                }
            }.apply {
                this.hoverText = buildString {
                    appendLine("§7Description: §e${setting.description.ifBlank { "No description available" }}")
                    appendLine("§7Type: §e${setting.type.displayName}")
                    appendLine("§7Contributors: §e${setting.contributors}")
                    appendLine("§7Last updated: §e${setting.date}")
                    append("§7Status: §e${setting.statusType.displayName} §a(${setting.statusDate})")
                }
            }
        } ?: run {
            // Try load settings
            loadSettings(useCached = true) {
                mc.addScheduledTask {
                    setupSettingsPanel(xPos, yPos, width, height)
                }
            }

            emptyList()
        }

        return Panel("Auto Settings", xPos, yPos, width, height, false, list)
    }

    override fun drawScreen(x: Int, y: Int, partialTicks: Float) {
        // Panel coordinates are scaled, but the top-level launcher follows the real screen edges.
        glPushMatrix()
        try {
            drawPanels(x, y, partialTicks)
        } finally {
            glPopMatrix()
        }
        favoritesButton.drawButton(mc, x, y)
    }

    private fun drawPanels(x: Int, y: Int, partialTicks: Float) {
        // Enable DisplayList optimization
        assumeNonVolatile {
            mouseX = (x / scale).roundToInt()
            mouseY = (y / scale).roundToInt()

            drawDefaultBackground()
            drawImage(hudIcon, 9, height - 41, 32, 32)

            val scale = scale.toDouble()
            glScaled(scale, scale, scale)
            val blackStyle = style as? BlackStyle
            blackStyle?.resetSettingsHover()

            for (panel in panels) {
                panel.updateFade(deltaTime)
                panel.drawScreenAndClick(mouseX, mouseY)
            }

            style.drawPanelDescriptions(panels, mouseX, mouseY)
            blackStyle?.drawSettingsHoverText(mouseX, mouseY)

            if (Mouse.hasWheel()) {
                val wheel = autoScrollY?.let { it - y } ?: Mouse.getDWheel()
                if (wheel != 0 && !panels.consumePanelScroll(blackStyle, mouseX, mouseY, wheel)) {
                    handleScroll(wheel)
                }
            }

            disableLighting()
            RenderHelper.disableStandardItemLighting()
        }

        drawBloom(mouseX - 5, mouseY - 5, 10, 10, 16, Color(guiColor))
        search.draw(fontRendererObj, width, Color(guiColor).rgb)

        super.drawScreen(mouseX, mouseY, partialTicks)
    }

    private fun handleScroll(wheel: Int) {
        if (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL)) {
            scale += wheel * 0.0001f

            for (panel in panels) {
                panel.x = panel.parseX()
                panel.y = panel.parseY()
            }

        } else if (scrolls) {
            for (panel in panels) panel.y = panel.parseY(panel.y + wheel / 10)
        }
    }

    public override fun mouseClicked(x: Int, y: Int, mouseButton: Int) {
        if (mouseButton == 0 && favoritesButton.mousePressed(mc, x, y)) {
            mc.displayGuiScreen(GuiClickGuiFavorites(this))
            return
        }
        if (search.mouseClicked(x, y, mouseButton)) return

        if (mouseButton == 0 && x in 5..50 && y in height - 50..height - 5) {
            HudDesigner.openSelected()
            return
        }

        if (mouseButton == 2) {
            autoScrollY = y
        }

        mouseX = (x / scale).roundToInt()
        mouseY = (y / scale).roundToInt()

        // Handle foremost panel.
        panels.reversed().forEachIndexed { index, panel ->
            if (panel.mouseClicked(mouseX, mouseY, mouseButton)) return

            panel.drag = false

            if (mouseButton == 0 && panel.isHovered(mouseX, mouseY)) {
                panel.x2 = panel.x - mouseX
                panel.y2 = panel.y - mouseY
                panel.drag = true

                // Move dragged panel to top.
                panels.remove(panel)
                panels += panel
                return
            }
        }
    }

    public override fun mouseReleased(x: Int, y: Int, button: Int) {
        mouseX = (x / scale).roundToInt()
        mouseY = (y / scale).roundToInt()

        if (button == 2) {
            autoScrollY = null
        }

        for (panel in panels) panel.mouseReleased(mouseX, mouseY, button)
    }

    override fun updateScreen() {
        if (style is BlackStyle) {
            for (panel in panels) {
                for (element in panel.elements) {
                    if (element is ButtonElement) element.hoverTime += if (element.isHovered(mouseX, mouseY)) 1 else -1

                    if (element is ModuleElement) element.slowlyFade += if (element.module.state) 20 else -20
                }
            }
        }

        super.updateScreen()
    }

    override fun keyTyped(typedChar: Char, keyCode: Int) {
        val currentStyle = style
        if (currentStyle is BlackStyle && currentStyle.captureKey(keyCode)) {
            return
        }

        if (search.keyTyped(typedChar, keyCode, isCtrlKeyDown())) return
        if (currentStyle.chosenText == null && currentStyle.sliderValueHeld == null && isFavoritesShortcut(keyCode)) {
            mc.displayGuiScreen(GuiClickGuiFavorites(this))
            return
        }

        // Close ClickGUI by using its key bind.
        if (keyCode in arrayOf(ClickGUIModule.keyBind, Keyboard.KEY_ESCAPE)) {
            if (style.chosenText != null) {
                style.chosenText = null
                return
            }

            if (keyCode != Keyboard.KEY_ESCAPE) {
                if (ignoreClosing) {
                    ignoreClosing = false
                } else {
                    mc.displayGuiScreen(null)
                }

                return
            }
        }

        val editor = currentStyle.chosenText
        if (editor != null) {
            if (editor.value.isSupported()) {
                editor.processInput(typedChar, keyCode) { currentStyle.moveRGBAIndexBy(it) }
            } else {
                currentStyle.chosenText = null
            }
        }

        super.keyTyped(typedChar, keyCode)
    }

    private fun isFavoritesShortcut(keyCode: Int): Boolean {
        if (keyCode != Keyboard.KEY_F || Keyboard.isRepeatEvent()) return false
        val altDown = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)
        return altDown && !isCtrlKeyDown() && !isShiftKeyDown()
    }

    override fun onGuiClosed() {
        autoScrollY = null
        search.unfocus()
        saveConfig(clickGuiConfig)
        Keyboard.enableRepeatEvents(false)
        for (panel in panels) panel.fade = 0
    }

    override fun initGui() {
        favoritesButton = GuiButton(0, (width - 104).coerceAtLeast(0), (height - 24).coerceAtLeast(0), 96, 16,
            "Favorites (Alt+F)")
        ignoreClosing = true
        Keyboard.enableRepeatEvents(true)
    }

    fun Int.clamp(min: Int, max: Int): Int = this.coerceIn(min, max.coerceAtLeast(0))

    override fun doesGuiPauseGame() = false

}

/** Keep hover help scoped to the foremost panel or button under the pointer. */
private fun Style.drawPanelDescriptions(panels: Set<Panel>, mouseX: Int, mouseY: Int) {
    for (panel in panels.reversed()) {
        // A panel header hides the help of any panel behind it.
        if (panel.isHovered(mouseX, mouseY)) return
        val button = panel.elements.firstOrNull { element ->
            element is ButtonElement && element.isVisible && element.hoverText.isNotBlank() &&
                element.isHovered(mouseX, mouseY) && element.y <= panel.y + panel.fade
        } as? ButtonElement ?: continue
        drawHoverText(mouseX, mouseY, button.hoverText)
        return
    }
}

private fun Set<Panel>.consumePanelScroll(blackStyle: BlackStyle?, mouseX: Int, mouseY: Int, wheel: Int): Boolean {
    if (blackStyle?.handleSettingsScroll(mouseX, mouseY, wheel) == true) return true
    return reversed().any { panel -> panel.handleScroll(mouseX, mouseY, wheel) }
}
