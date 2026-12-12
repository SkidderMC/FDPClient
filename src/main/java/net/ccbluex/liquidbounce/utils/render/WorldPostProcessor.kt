/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.render

import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL20.*
import java.io.Closeable
import kotlin.math.pow

/** A single full-screen pass before the HUD. It never replaces Minecraft's shader group. */
class WorldPostProcessor : Closeable {
    private var program = 0
    private var scene = 0
    private var previous = 0
    private var width = 0
    private var height = 0
    private var lastFrame = 0L
    private var sceneUniform = -1
    private var previousUniform = -1
    private var pixelUniform = -1
    private var blurUniform = -1
    private var fxaaUniform = -1

    private fun attach(kind: Int, source: String) {
        val shader = glCreateShader(kind)
        try {
            glShaderSource(shader, source)
            glCompileShader(shader)
            check(glGetShaderi(shader, GL_COMPILE_STATUS) != 0) { glGetShaderInfoLog(shader, 2048) }
            glAttachShader(program, shader)
        } finally {
            glDeleteShader(shader)
        }
    }

    private fun prepare() {
        program = glCreateProgram()
        attach(GL_VERTEX_SHADER, """
            #version 120
            varying vec2 uv;
            void main() {
                uv = gl_Vertex.xy * 0.5 + 0.5;
                gl_Position = gl_Vertex;
            }
        """.trimIndent())
        val path = "/assets/minecraft/fdpclient/shaders/world-post.frag"
        attach(GL_FRAGMENT_SHADER, checkNotNull(javaClass.getResourceAsStream(path)).bufferedReader().use { it.readText() })
        glLinkProgram(program)
        check(glGetProgrami(program, GL_LINK_STATUS) != 0) { glGetProgramInfoLog(program, 2048) }
        sceneUniform = glGetUniformLocation(program, "scene")
        previousUniform = glGetUniformLocation(program, "history")
        pixelUniform = glGetUniformLocation(program, "pixel")
        blurUniform = glGetUniformLocation(program, "persistence")
        fxaaUniform = glGetUniformLocation(program, "threshold")
        scene = glGenTextures()
        previous = glGenTextures()
    }

    private fun allocate(id: Int) {
        glBindTexture(GL_TEXTURE_2D, id)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as java.nio.ByteBuffer?)
    }

    fun resetHistory() { lastFrame = 0L }

    fun render(w: Int, h: Int, blur: Float, threshold: Float) {
        if (w < 1 || h < 1) return
        val oldProgram = glGetInteger(GL_CURRENT_PROGRAM)
        val oldTexture = glGetInteger(GL_ACTIVE_TEXTURE)
        glPushAttrib(GL_ALL_ATTRIB_BITS)
        try {
            if (program == 0) prepare()
            glViewport(0, 0, w, h)
            glDisable(GL_BLEND)
            glDisable(GL_ALPHA_TEST)
            glDisable(GL_DEPTH_TEST)
            glDisable(GL_CULL_FACE)
            glDisable(GL_SCISSOR_TEST)
            glDepthMask(false)
            glColorMask(true, true, true, true)
            glActiveTexture(GL_TEXTURE0)
            if (w != width || h != height) {
                width = w
                height = h
                resetHistory()
                allocate(previous)
                allocate(scene)
            }
            glBindTexture(GL_TEXTURE_2D, scene)
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h)
            glActiveTexture(GL_TEXTURE1)
            glBindTexture(GL_TEXTURE_2D, previous)
            glUseProgram(program)
            val now = System.nanoTime()
            val dt = now - lastFrame
            val amount = if (blur > 0f && lastFrame != 0L && dt in 1..250_000_000L)
                blur.pow(dt / 16_666_667f).coerceIn(0f, 0.97f) else 0f
            glUniform1i(sceneUniform, 0)
            glUniform1i(previousUniform, 1)
            glUniform2f(pixelUniform, 1f / w, 1f / h)
            glUniform1f(blurUniform, amount)
            glUniform1f(fxaaUniform, threshold)
            glBegin(GL_QUADS)
            glVertex2f(-1f, -1f)
            glVertex2f(1f, -1f)
            glVertex2f(1f, 1f)
            glVertex2f(-1f, 1f)
            glEnd()
            if (blur > 0f) glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h)
            lastFrame = if (blur > 0f) now else 0
        } finally {
            glUseProgram(oldProgram)
            glPopAttrib()
            glActiveTexture(oldTexture)
        }
    }

    override fun close() {
        if (scene != 0) glDeleteTextures(scene)
        if (previous != 0) glDeleteTextures(previous)
        if (program != 0) glDeleteProgram(program)
        scene = 0
        previous = 0
        program = 0
        width = 0
        height = 0
        resetHistory()
    }
}
