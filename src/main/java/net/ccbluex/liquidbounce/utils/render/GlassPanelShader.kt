package net.ccbluex.liquidbounce.utils.render

import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE
import org.lwjgl.opengl.GL13.*
import org.lwjgl.opengl.GL14.glBlendFuncSeparate
import org.lwjgl.opengl.GL20.*
import org.lwjgl.util.glu.GLU
import java.awt.Color
import kotlin.math.ceil
import kotlin.math.floor

/** Samples just the screen region behind the HUD, including the blur kernel's margin. */
object GlassPanelShader {
    private val projection = BufferUtils.createFloatBuffer(16)
    private val model = BufferUtils.createFloatBuffer(16)
    private val viewport = BufferUtils.createIntBuffer(16)
    private val point = BufferUtils.createFloatBuffer(3)
    private var program = 0
    private var texture = 0
    private var textureWidth = 0
    private var textureHeight = 0
    private val locations = mutableMapOf<String, Int>()

    private fun attach(type: Int, source: String) {
        val id = glCreateShader(type)
        try {
            glShaderSource(id, source)
            glCompileShader(id)
            check(glGetShaderi(id, GL_COMPILE_STATUS) != 0) { glGetShaderInfoLog(id, 2048) }
            glAttachShader(program, id)
        } finally {
            glDeleteShader(id)
        }
    }

    private fun prepare() {
        program = glCreateProgram()
        attach(GL_VERTEX_SHADER, """
            #version 120
            varying vec2 local;
            void main() {
                local = gl_Vertex.xy;
                gl_Position = ftransform();
            }
        """.trimIndent())
        val path = "/assets/minecraft/fdpclient/shaders/glass-panel.frag"
        attach(GL_FRAGMENT_SHADER, checkNotNull(javaClass.getResourceAsStream(path)).bufferedReader().use { it.readText() })
        glLinkProgram(program)
        check(glGetProgrami(program, GL_LINK_STATUS) != 0) { glGetProgramInfoLog(program, 2048) }
        texture = glGenTextures()
    }

    private fun uniform(name: String) = locations.getOrPut(name) { glGetUniformLocation(program, name) }

    data class Style(val radius: Float, val blur: Float, val tint: Color, val stroke: Color, val shadow: Float)
    private data class Region(val x: Int, val y: Int, val width: Int, val height: Int)

    private fun screenRegion(w: Float, h: Float, blur: Float): Region? {
        glGetFloat(GL_MODELVIEW_MATRIX, model)
        glGetFloat(GL_PROJECTION_MATRIX, projection)
        glGetInteger(GL_VIEWPORT, viewport)
        var left = Float.POSITIVE_INFINITY
        var bottom = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var top = Float.NEGATIVE_INFINITY
        for (i in 0..3) {
            if (!GLU.gluProject(if (i and 1 == 0) 0f else w, if (i < 2) 0f else h, 0f, model, projection, viewport, point))
                return null
            left = minOf(left, point[0])
            right = maxOf(right, point[0])
            bottom = minOf(bottom, point[1])
            top = maxOf(top, point[1])
        }
        val padding = ceil(blur).toInt() + 2
        val x = maxOf(viewport[0], floor(left).toInt() - padding)
        val y = maxOf(viewport[1], floor(bottom).toInt() - padding)
        val width = minOf(viewport[0] + viewport[2], ceil(right).toInt() + padding) - x
        val height = minOf(viewport[1] + viewport[3], ceil(top).toInt() + padding) - y
        return if (width > 0 && height > 0) Region(x, y, width, height) else null
    }

    fun draw(w: Float, h: Float, style: Style, opacity: Float): Boolean {
        if (w <= 0 || h <= 0 || opacity <= 0) return false
        val region = screenRegion(w, h, style.blur) ?: return false
        val width = region.width
        val height = region.height
        val previous = glGetInteger(GL_CURRENT_PROGRAM)
        val unit = glGetInteger(GL_ACTIVE_TEXTURE)
        glPushAttrib(GL_ALL_ATTRIB_BITS)
        try {
            if (program == 0) prepare()
            glActiveTexture(GL_TEXTURE0)
            glBindTexture(GL_TEXTURE_2D, texture)
            if (width > textureWidth || height > textureHeight) {
                textureWidth = maxOf(width, textureWidth)
                textureHeight = maxOf(height, textureHeight)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
                glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
                glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, textureWidth, textureHeight, 0, GL_RGBA, GL_UNSIGNED_BYTE, null as java.nio.ByteBuffer?)
            }
            glCopyTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, region.x, region.y, width, height)
            glDisable(GL_DEPTH_TEST)
            glDepthMask(false)
            glDisable(GL_ALPHA_TEST)
            glDisable(GL_CULL_FACE)
            glEnable(GL_BLEND)
            glBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA)
            glUseProgram(program)
            glUniform1i(uniform("scene"), 0)
            glUniform4f(uniform("region"), region.x.toFloat(), region.y.toFloat(), width.toFloat(), height.toFloat())
            glUniform2f(uniform("texel"), 1f / textureWidth, 1f / textureHeight)
            glUniform4f(uniform("panel"), w, h, style.radius, style.blur)
            glUniform2f(uniform("alpha"), opacity, style.shadow)
            fun color(name: String, c: Color) =
                glUniform4f(uniform(name), c.red / 255f, c.green / 255f, c.blue / 255f, c.alpha / 255f)
            color("tint", style.tint)
            color("stroke", style.stroke)
            glBegin(GL_QUADS)
            glVertex2f(-10f, -10f)
            glVertex2f(w + 10f, -10f)
            glVertex2f(w + 10f, h + 10f)
            glVertex2f(-10f, h + 10f)
            glEnd()
            return true
        } finally {
            glUseProgram(previous)
            glPopAttrib()
            glActiveTexture(unit)
        }
    }

    fun close() {
        if (program != 0) glDeleteProgram(program)
        if (texture != 0) glDeleteTextures(texture)
        locations.clear()
        program = 0
        texture = 0
        textureWidth = 0
        textureHeight = 0
    }
}
