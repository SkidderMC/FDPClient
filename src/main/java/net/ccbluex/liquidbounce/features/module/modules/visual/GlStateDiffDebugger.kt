/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE
import org.lwjgl.opengl.GL20.GL_CURRENT_PROGRAM
import org.lwjgl.opengl.GLContext

internal data class GlStateSnapshot(val values: Map<String, Int>) {
    fun changes(after: GlStateSnapshot) = values.mapNotNull { (key, old) ->
        val now = after.values[key]
        if (old == now) null else key + " " + old + " -> " + now
    }

    companion object {
        fun capture() = GlStateSnapshot(buildMap {
            put("blend", glGetInteger(GL_BLEND))
            put("depth", glGetInteger(GL_DEPTH_TEST))
            put("depthWrite", glGetInteger(GL_DEPTH_WRITEMASK))
            put("cull", glGetInteger(GL_CULL_FACE))
            put("alpha", glGetInteger(GL_ALPHA_TEST))
            put("texture", glGetInteger(GL_TEXTURE_BINDING_2D))
            put("activeTexture", glGetInteger(GL_ACTIVE_TEXTURE))
            put("matrixMode", glGetInteger(GL_MATRIX_MODE))
            put("modelStack", glGetInteger(GL_MODELVIEW_STACK_DEPTH))
            put("projectionStack", glGetInteger(GL_PROJECTION_STACK_DEPTH))
            if (GLContext.getCapabilities().OpenGL20) put("program", glGetInteger(GL_CURRENT_PROGRAM))
        })
    }
}

object GlStateDiffDebugger : Module("GlStateDiffDebugger", Category.VISUAL, Category.SubCategory.RENDER_OVERLAY, gameDetecting = false) {
    private val seconds by int("SampleSeconds", 3, 1..30).describe("Seconds between OpenGL comparisons across the world overlays.")
    private var next = 0L
    private var before: GlStateSnapshot? = null
    private var count = 0
    override val tag get() = count.toString() + " changes"

    fun begin() {
        if (!handleEvents() || System.nanoTime() < next) return
        next = System.nanoTime() + seconds * 1_000_000_000L
        before = GlStateSnapshot.capture()
    }

    fun end() {
        val start = before ?: return
        before = null
        val changes = start.changes(GlStateSnapshot.capture())
        count = changes.size
        if (changes.isNotEmpty()) LOGGER.info("[GlStateDiffDebugger] " + changes.joinToString())
    }

    override fun onDisable() {
        before = null
        count = 0
        next = 0
    }
}
