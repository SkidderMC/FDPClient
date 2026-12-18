/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.render

import net.ccbluex.liquidbounce.features.module.modules.visual.GlStateSnapshot
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.*
import org.lwjgl.opengl.GL11.*

class WorldPostProcessorTest {
    @Test fun glassBlursAnEdgeWithoutDrawingOverTheRestOfTheHud() {
        val natives = System.getenv("FDP_TEST_NATIVES")
        assumeTrue("Requires an OpenGL driver and LWJGL natives", !natives.isNullOrBlank())
        System.setProperty("org.lwjgl.librarypath", natives)
        val surface = Pbuffer(96, 96, PixelFormat(), null)
        try {
            surface.makeCurrent()
            glViewport(0, 0, 96, 96)
            glMatrixMode(GL_PROJECTION)
            glLoadIdentity()
            glOrtho(0.0, 96.0, 0.0, 96.0, -1.0, 1.0)
            glMatrixMode(GL_MODELVIEW)
            glLoadIdentity()
            glTranslatef(16f, 16f, 0f)
            glClearColor(0f, 0f, 0f, 1f)
            glClear(GL_COLOR_BUFFER_BIT)
            glEnable(GL_SCISSOR_TEST)
            glScissor(48, 0, 48, 96)
            glClearColor(1f, 1f, 1f, 1f)
            glClear(GL_COLOR_BUFFER_BIT)
            glDisable(GL_SCISSOR_TEST)
            val start = GlStateSnapshot.capture()
            val clear = java.awt.Color(0, 0, 0, 0)
            assertTrue(GlassPanelShader.draw(64f, 64f, GlassPanelShader.Style(12f, 6f, clear, clear, 0f), 1f))
            assertEquals(emptyList<String>(), start.changes(GlStateSnapshot.capture()))
            fun red(x: Int, y: Int): Int {
                val bytes = BufferUtils.createByteBuffer(4)
                glReadPixels(x, y, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, bytes)
                return bytes[0].toInt() and 255
            }
            assertTrue("soft edge", red(47, 48) in 80..200)
            assertEquals(0, red(16, 16))
            assertEquals(255, red(95, 95))
            glTranslatef(-30f, 0f, 0f)
            assertTrue(GlassPanelShader.draw(40f, 40f, GlassPanelShader.Style(6f, 0f, clear, clear, 0.4f), 0.8f))
            assertEquals(GL_NO_ERROR, glGetError())
        } finally {
            GlassPanelShader.close()
            surface.destroy()
        }
    }

    @Test fun rendersOffscreenAndRestoresState() {
        val natives = System.getenv("FDP_TEST_NATIVES")
        assumeTrue("Requires an OpenGL driver and LWJGL natives", !natives.isNullOrBlank())
        System.setProperty("org.lwjgl.librarypath", natives)
        val surface = Pbuffer(96, 96, PixelFormat(), null)
        try {
            surface.makeCurrent()
            fun solid(r: Float, g: Float, b: Float) {
                glClearColor(r, g, b, 1f)
                glClear(GL_COLOR_BUFFER_BIT)
            }
            fun rgb(): List<Int> {
                val bytes = BufferUtils.createByteBuffer(4)
                glReadPixels(12, 12, 1, 1, GL_RGBA, GL_UNSIGNED_BYTE, bytes)
                return List(3) { bytes[it].toInt() and 255 }
            }
            WorldPostProcessor().use { post ->
                glEnable(GL_DEPTH_TEST)
                solid(1f, 0f, 0f)
                val start = GlStateSnapshot.capture()
                post.render(96, 96, 0.8f, 0.125f)
                assertEquals(listOf(255, 0, 0), rgb())
                assertEquals(emptyList<String>(), start.changes(GlStateSnapshot.capture()))
                solid(0f, 0f, 1f)
                post.render(96, 96, 0.8f, 0.125f)
                val blend = rgb()
                assertTrue("history blend " + blend, blend[0] > 0 && blend[2] > 0)
                solid(0f, 1f, 0f)
                post.render(48, 48, 0.8f, 0.125f)
                assertEquals(listOf(0, 255, 0), rgb())
                assertEquals(GL_NO_ERROR, glGetError())
            }
        } finally {
            surface.destroy()
        }
    }
}
