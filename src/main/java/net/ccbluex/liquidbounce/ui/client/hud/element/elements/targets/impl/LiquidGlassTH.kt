/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.hud.element.elements.targets.impl

import net.ccbluex.liquidbounce.ui.client.hud.element.Border
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Targets
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.targets.TargetStyle
import net.ccbluex.liquidbounce.ui.font.Fonts
import net.ccbluex.liquidbounce.utils.extensions.skin
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.render.GlassPanelShader
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.ccbluex.liquidbounce.utils.render.shader.Shader
import net.minecraft.entity.EntityLivingBase
import java.awt.Color
import kotlin.math.roundToInt

class LiquidGlassTH(owner: Targets) : TargetStyle("LiquidGlass", owner, true) {
    private var shaderFailed = false
    private val font get() = Fonts.fontSemibold35

    private fun width(entity: EntityLivingBase?) =
        (font.getStringWidth(entity?.name ?: "Target") + 122).coerceAtLeast(165).toFloat()

    override fun getBorder(entity: EntityLivingBase?) = Border(0f, 0f, width(entity), 52f)

    override fun drawTarget(entity: EntityLivingBase) {
        val w = width(entity)
        val max = entity.maxHealth.coerceAtLeast(1f)
        val hp = entity.health.coerceIn(0f, max)
        updateAnim(hp)
        fun glass(x: Float, y: Float, right: Float, bottom: Float, radius: Float, c: Color) {
            RenderUtils.drawRoundedCornerRect(x, y, right, bottom, radius, getColor(c).rgb)
        }
        if (!targetInstance.glassShader) shaderFailed = false
        val shaded = targetInstance.glassShader && !shaderFailed && Shader.shadersSupported && runCatching {
            val style = GlassPanelShader.Style(13f, targetInstance.glassBlur, targetInstance.glassTint,
                targetInstance.glassRim, targetInstance.glassShadow)
            GlassPanelShader.draw(w, 52f, style, getColor(Color.WHITE).alpha / 255f)
        }.getOrElse {
            shaderFailed = true
            GlassPanelShader.close()
            LOGGER.warn("Using the basic LiquidGlass panel", it)
            false
        }
        if (!shaded) {
            glass(0f, 0f, w, 52f, 13f, targetInstance.glassRim)
            glass(1f, 1f, w - 1, 51f, 12f, targetInstance.glassTint)
            glass(3f, 2f, w - 3, 23f, 10f, Color(255, 255, 255, 24))
        }
        glass(12f, 2f, w * 0.68f, 3f, 0.5f, Color(255, 255, 255, 165))
        glass(7f, 7f, 45f, 45f, 9f, Color(195, 244, 255, 82))
        RenderUtils.drawHead(entity.skin, 10, 10, 32, 32, getColor(Color.WHITE).rgb)
        font.drawString(entity.name, 53, 13, getColor(Color.WHITE).rgb)
        val text = hp.roundToInt().toString() + " HP"
        font.drawString(text, w.toInt() - 11 - font.getStringWidth(text), 13, getColor(Color(172, 248, 235)).rgb)
        val track = w - 65
        glass(53f, 32f, w - 12, 40f, 4f, Color(0, 12, 29, 145))
        fun level(amount: Float, color: Color) {
            val length = track * (amount / max).coerceIn(0f, 1f)
            if (length > 1f) glass(53f, 32f, 53 + length, 40f, minOf(4f, length / 2), color)
        }
        level(easingHealth, Color(255, 194, 164, 195))
        level(hp, Color(89, 228, 205, 226))
        glass(55f, 33f, w - 14, 35f, 1f, Color(255, 255, 255, 68))
    }
}
