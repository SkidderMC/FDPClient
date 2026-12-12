/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.event.ClientShutdownEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.render.WorldPostProcessor
import org.lwjgl.opengl.GLContext

object FXAA : Module("FXAA", Category.VISUAL, Category.SubCategory.RENDER_SELF, gameDetecting = false) {
    val threshold by float("Threshold", 0.125f, 0.04f..0.33f).describe("Minimum relative edge contrast to smooth.")
    override fun onDisable() = MotionBlur.releaseUnless(MotionBlur.state)
    override fun onEnable() = MotionBlur.retry()
}

object MotionBlur : Module("MotionBlur", Category.VISUAL, Category.SubCategory.RENDER_SELF, gameDetecting = false) {
    private val persistence by float("Persistence", 0.43f, 0.05f..0.85f).describe("Previous frame contribution at 60 FPS.")
    private val effect = WorldPostProcessor()
    private var failed = false

    fun retry() {
        failed = false
        effect.resetHistory()
    }

    fun render() {
        if (failed || (!handleEvents() && !FXAA.handleEvents())) return
        if (mc.theWorld == null || mc.gameSettings.anaglyph) return
        runCatching {
            check(GLContext.getCapabilities().OpenGL20) { "OpenGL 2.0 required" }
            effect.render(mc.displayWidth, mc.displayHeight, if (handleEvents()) persistence else 0f,
                if (FXAA.handleEvents()) FXAA.threshold else 0f)
        }.onFailure {
            failed = true
            effect.close()
            LOGGER.warn("Disabled world post-processing until the next toggle", it)
        }
    }

    fun releaseUnless(otherEnabled: Boolean) {
        if (!otherEnabled) effect.close()
    }

    override fun onEnable() = retry()
    override fun onDisable() {
        effect.resetHistory()
        releaseUnless(FXAA.state)
    }
    val onWorld = handler<WorldEvent>(always = true) { effect.resetHistory() }
    val onShutdown = handler<ClientShutdownEvent>(always = true) { effect.close() }
}
