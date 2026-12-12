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
