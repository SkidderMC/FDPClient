/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.font

import net.ccbluex.liquidbounce.event.Listenable
import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.kotlin.LruCache
import net.ccbluex.liquidbounce.utils.render.ColorUtils
import net.ccbluex.liquidbounce.utils.render.AtlasRegion
import net.ccbluex.liquidbounce.utils.render.DynamicAtlasAllocator
import net.minecraft.client.renderer.GlStateManager
import net.minecraft.client.renderer.GlStateManager.bindTexture
import net.minecraft.client.renderer.texture.TextureUtil
import net.minecraftforge.fml.relauncher.Side
import net.minecraftforge.fml.relauncher.SideOnly
import org.lwjgl.opengl.GL11.*
import org.lwjgl.opengl.GL12.GL_CLAMP_TO_EDGE
import org.lwjgl.BufferUtils
import java.awt.*
import java.awt.image.BufferedImage
import java.nio.Buffer
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * A memory-optimized bitmap-based font renderer using AWT [Font].
 *
 * @author opZywl
 */
@SideOnly(Side.CLIENT)
class AWTFontRenderer(
    val font: Font,
    startChar: Int = 0,
    stopChar: Int = 255,
    private val loadingScreen: Boolean = false
) : MinecraftInstance {

    companion object : Listenable {
        var assumeNonVolatile: Boolean = false

        /** All active font renderers (for GC tasks). */
        private val activeFontRenderers = mutableListOf<AWTFontRenderer>()

        /**
         * Runs a block with [assumeNonVolatile] = true, then restores it.
         */
        inline fun assumeNonVolatile(block: () -> Unit) {
            assumeNonVolatile = true
            try {
                block()
            } finally {
                assumeNonVolatile = false
            }
        }

        // Garbage collection constants
        private const val GC_TICKS = 600                    // Do GC every 600 frames
        private const val CACHED_FONT_REMOVAL_TIME = 30000L // 30s time-based eviction
        private const val MAX_CACHED_STRINGS = 255          // LRU cache size limit
        private const val MAX_DYNAMIC_GLYPHS = 2048         // cap for on-demand glyph textures
        private const val DYNAMIC_ATLAS_SIZE = 1024
        private const val MAX_DYNAMIC_ATLAS_PAGES = 4

        private var gcTicks = 0

        private var vanillaGlyphsUnavailable =
            java.lang.Boolean.getBoolean("fdpclient.lunar.early") || java.lang.Boolean.getBoolean("fdpclient.lunar.late")

        /**
         * Should be called each frame or so. Every 600 frames, we run garbage collection
         * on every active font renderer.
         */
        private val onRender2D = handler<Render2DEvent>(priority = Byte.MIN_VALUE) {
            if (++gcTicks > GC_TICKS) {
                activeFontRenderers.forEach { it.collectGarbage() }
                gcTicks = 0
            }
        }
    }

    /**
     * Info about each character's location in the texture.
     */
    private data class CharLocation(
        val x: Int,
        val y: Int,
        val width: Int,
        val height: Int
    )

    /**
     * Stores a compiled display list for a specific string, plus a "last usage" timestamp.
     */
    private data class CachedFont(
        val displayList: Int,
        var lastUsage: Long,
        var deleted: Boolean = false
    )

    private val charLocations = arrayOfNulls<CharLocation>(stopChar)

    /**
     * On-demand glyphs for characters outside the baked [charLocations] range, packed into a
     * bounded set of atlas pages. A null entry
     * means the font cannot display that character, so the vanilla unicode fallback is used.
     */
    private class DynamicGlyph(val textureId: Int, val region: AtlasRegion) {
        val width get() = region.width
        val height get() = region.height
    }

    private val dynamicGlyphs = HashMap<Char, DynamicGlyph?>()
    private val dynamicAtlas = DynamicAtlasAllocator(
        DYNAMIC_ATLAS_SIZE,
        DYNAMIC_ATLAS_SIZE,
        MAX_DYNAMIC_ATLAS_PAGES,
        padding = 1,
    )
    private val dynamicAtlasTextures = mutableListOf<Int>()

    /**
     * We store strings in an LRU-like map with time-based eviction:
     * - If the size exceeds [MAX_CACHED_STRINGS], we remove the eldest entry.
     * - If an entry hasn't been used for 30s, we remove it.
     */
    private val cachedStringFonts = LruCache<String, CachedFont>(MAX_CACHED_STRINGS) { evicted ->
        if (!evicted.deleted) {
            glDeleteLists(evicted.displayList, 1)
            evicted.deleted = true
        }
    }

    /**
     * We don't do GC for the cached widths because they are constant for each string
     */
    private val cachedStringWidths = LruCache<String, Int>(MAX_CACHED_STRINGS)

    private var textureID: Int = -1
    private var textureWidth: Int = 0
    private var textureHeight: Int = 0
    private var fontHeight: Int = -1

    /**
     * Typical "font height" to use in layout, derived from [fontHeight].
     * Adjust as needed.
     */
    val height: Int
        get() = (fontHeight - 8) / 2

    init {
        // Generate the large bitmap with all glyphs
        renderBitmap(startChar, stopChar)

        // Register for GC tasks
        activeFontRenderers += this
    }

    /**
     * Draw [text] at ([x], [y]) with [color]. Scales by 0.25 => typical UI text size.
     */
    fun drawString(text: String, x: Double, y: Double, color: Int) {
        val cached = cachedStringFonts[text]
        val needsVanillaGlyphs = cached == null && prepareGlyphs(text)

        glPushMatrix()
        try {
            glScaled(0.25, 0.25, 0.25)
            glTranslated(x * 2.0, y * 2.0 - 2.0, 0.0)
            bindAtlas()

            val (alpha, red, green, blue) = ColorUtils.unpackARGBFloatValue(color)
            glColor4f(red, green, blue, alpha)

            when {
                cached != null -> {
                    glCallList(cached.displayList)
                    cached.lastUsage = System.currentTimeMillis()
                }
                assumeNonVolatile && !needsVanillaGlyphs -> renderToDisplayList(text)
                else -> renderGlyphs(text)
            }
        } finally {
            glPopMatrix()
        }
    }

    private fun renderToDisplayList(text: String) {
        val listID = glGenLists(1)
        if (listID == 0) {
            renderGlyphs(text)
            return
        }
        glNewList(listID, GL_COMPILE_AND_EXECUTE)
        var compiled = false
        try {
            renderGlyphs(text)
            compiled = true
        } finally {
            glEndList()
            if (compiled) cachedStringFonts[text] = CachedFont(listID, System.currentTimeMillis())
            else glDeleteLists(listID, 1)
        }
    }

    private fun prepareGlyphs(text: String): Boolean {
        var needsVanillaGlyphs = false
        for (char in text) {
            if (charLocations.getOrNull(char.code) == null && getOrCreateDynamicGlyph(char) == null) {
                needsVanillaGlyphs = true
            }
        }
        return needsVanillaGlyphs
    }

    private fun renderGlyphs(text: String) {
        var currX = 0f
        var fallbackWidth = 0f
        var batching = true
        glBegin(GL_QUADS)
        try {
            for (char in text) {
                val drawX = currX + fallbackWidth * 4f
                val loc = charLocations.getOrNull(char.code)
                if (loc != null) {
                    drawChar(loc, drawX, 0f)
                    currX += loc.width - 8f
                    continue
                }

                glEnd()
                batching = false
                val glyph = dynamicGlyphs[char]
                if (glyph != null) {
                    drawDynamicChar(glyph, drawX, 0f)
                    currX += glyph.width - 8f
                } else {
                    fallbackWidth += drawVanillaGlyph(char, currX, fallbackWidth)
                }
                bindAtlas()
                glBegin(GL_QUADS)
                batching = true
            }
        } finally {
            if (batching) glEnd()
        }
    }

    private fun drawVanillaGlyph(char: Char, currX: Float, fallbackWidth: Float): Float {
        if (vanillaGlyphsUnavailable) return 0f
        GlStateManager.resetColor()
        glPushMatrix()
        return try {
            val rev = 4.0f
            glScalef(rev, rev, rev)
            val scale = font.size / 32.0f
            glScalef(scale, scale, 1.0f)
            mc.fontRendererObj.posY = 1.0f
            mc.fontRendererObj.posX = (currX / rev) + fallbackWidth
            mc.fontRendererObj.renderUnicodeChar(char, false).coerceAtLeast(0f)
        } catch (e: Throwable) {
            vanillaGlyphsUnavailable = true
            0f
        } finally {
            glPopMatrix()
        }
    }

    private fun bindAtlas() {
        if (loadingScreen) {
            glBindTexture(GL_TEXTURE_2D, textureID)
        } else {
            bindTexture(textureID)
        }
    }

    /**
     * Returns the pixel-width of [text]. If a character is not in [charLocations],
     * we fallback to MC's font (approx).
     */
    fun getStringWidth(text: String): Int = cachedStringWidths.getOrPut(text) {
        var myWidth = 0
        var fallbackWidth = 0f
        val fallbackScale = font.size / 32f

        for (char in text) {
            val loc = charLocations.getOrNull(char.code)
            if (loc != null) {
                myWidth += (loc.width - 8)
                continue
            }
            val glyph = getOrCreateDynamicGlyph(char)
            if (glyph != null) {
                myWidth += (glyph.width - 8)
                continue
            }
            if (vanillaGlyphsUnavailable) continue
            val w = mc.fontRendererObj.getCharWidth(char)
            fallbackWidth += ((w + 8) * fallbackScale).coerceAtLeast(0f)
        }

        (myWidth / 2) + fallbackWidth.roundToInt()
    }

    /**
     * Disposes of this font, removing it from the list and freeing texture memory.
     */
    fun dispose() {
        if (textureID != -1) {
            glDeleteTextures(textureID)
            textureID = -1
        }
        dynamicAtlasTextures.forEach(::glDeleteTextures)
        dynamicAtlasTextures.clear()
        dynamicAtlas.clear()
        dynamicGlyphs.clear()
        activeFontRenderers.remove(this)
    }

    /** If the user forgets to call [dispose], still free resources. */
    protected fun finalize() {
        dispose()
    }

    /**
     * Returns (creating + caching on first use) a high-quality glyph for [c], or null when the
     * AWT font cannot display it or the cache is full (caller then uses the vanilla fallback).
     */
    private fun getOrCreateDynamicGlyph(c: Char): DynamicGlyph? {
        if (dynamicGlyphs.containsKey(c)) return dynamicGlyphs[c]
        val source = glyphSource(c)
        if (dynamicGlyphs.size >= MAX_DYNAMIC_GLYPHS || source == null) {
            dynamicGlyphs[c] = null
            return null
        }
        val glyph = try {
            val img = drawCharToImage(c, source)
            if (img.width <= 0 || img.height <= 0) null
            else allocateDynamicGlyph(img)
        } catch (e: Throwable) {
            null
        }
        dynamicGlyphs[c] = glyph
        return glyph
    }

    private val fallbackFont: Font by lazy { Font(Font.DIALOG, Font.PLAIN, 1).deriveFont(font.style, font.size2D) }

    private fun glyphSource(c: Char): Font? = when {
        font.canDisplay(c) -> font
        fallbackFont.canDisplay(c) -> fallbackFont
        else -> null
    }

    /**
     * Draws an on-demand glyph from its atlas page as a single quad. Caller must end the
     * shared QUADS batch before and rebind the atlas + reopen the batch afterwards.
     */
    private fun drawDynamicChar(glyph: DynamicGlyph, x: Float, y: Float) {
        val w = glyph.width.toFloat()
        val h = glyph.height.toFloat()
        val region = glyph.region
        val u = region.x.toFloat() / DYNAMIC_ATLAS_SIZE
        val v = region.y.toFloat() / DYNAMIC_ATLAS_SIZE
        val u2 = (region.x + region.width).toFloat() / DYNAMIC_ATLAS_SIZE
        val v2 = (region.y + region.height).toFloat() / DYNAMIC_ATLAS_SIZE

        if (loadingScreen) {
            glBindTexture(GL_TEXTURE_2D, glyph.textureId)
        } else {
            bindTexture(glyph.textureId)
        }

        glBegin(GL_QUADS)
        glTexCoord2f(u, v)
        glVertex2f(x, y)
        glTexCoord2f(u, v2)
        glVertex2f(x, y + h)
        glTexCoord2f(u2, v2)
        glVertex2f(x + w, y + h)
        glTexCoord2f(u2, v)
        glVertex2f(x + w, y)
        glEnd()
    }

    private fun allocateDynamicGlyph(image: BufferedImage): DynamicGlyph? {
        val region = dynamicAtlas.allocate(image.width, image.height) ?: return null
        return try {
            val texture = ensureDynamicAtlasTexture(region.page)
            uploadToDynamicAtlas(texture, region, image)
            DynamicGlyph(texture, region)
        } catch (throwable: Throwable) {
            dynamicAtlas.free(region)
            throw throwable
        }
    }

    private fun ensureDynamicAtlasTexture(page: Int): Int {
        while (dynamicAtlasTextures.size <= page) {
            val texture = TextureUtil.glGenTextures()
            bindTexture(texture)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexImage2D(
                GL_TEXTURE_2D,
                0,
                GL_RGBA8,
                DYNAMIC_ATLAS_SIZE,
                DYNAMIC_ATLAS_SIZE,
                0,
                GL_RGBA,
                GL_UNSIGNED_BYTE,
                null as ByteBuffer?,
            )
            dynamicAtlasTextures += texture
        }
        return dynamicAtlasTextures[page]
    }

    private fun uploadToDynamicAtlas(texture: Int, region: AtlasRegion, image: BufferedImage) {
        val pixels = BufferUtils.createByteBuffer(region.width * region.height * 4)
        for (y in 0 until region.height) {
            for (x in 0 until region.width) {
                val argb = image.getRGB(x, y)
                pixels.put((argb ushr 16 and 0xFF).toByte())
                pixels.put((argb ushr 8 and 0xFF).toByte())
                pixels.put((argb and 0xFF).toByte())
                pixels.put((argb ushr 24 and 0xFF).toByte())
            }
        }
        (pixels as Buffer).flip()
        bindTexture(texture)
        val previousAlignment = glGetInteger(GL_UNPACK_ALIGNMENT)
        glPixelStorei(GL_UNPACK_ALIGNMENT, 1)
        glTexSubImage2D(
            GL_TEXTURE_2D,
            0,
            region.x,
            region.y,
            region.width,
            region.height,
            GL_RGBA,
            GL_UNSIGNED_BYTE,
            pixels,
        )
        glPixelStorei(GL_UNPACK_ALIGNMENT, previousAlignment)
    }

    private fun drawChar(loc: CharLocation, x: Float, y: Float) {
        val w = loc.width.toFloat()
        val h = loc.height.toFloat()

        val u = loc.x.toFloat() / textureWidth
        val v = loc.y.toFloat() / textureHeight
        val uw = w / textureWidth
        val vh = h / textureHeight

        // 4 corners
        glTexCoord2f(u, v)
        glVertex2f(x, y)

        glTexCoord2f(u, v + vh)
        glVertex2f(x, y + h)

        glTexCoord2f(u + uw, v + vh)
        glVertex2f(x + w, y + h)

        glTexCoord2f(u + uw, v)
        glVertex2f(x + w, y)
    }

    /**
     * Builds the single large texture with [startChar] to [stopChar] glyphs.
     */
    private fun renderBitmap(startChar: Int, stopChar: Int) {
        val fontImages = arrayOfNulls<BufferedImage>(stopChar)

        var rowHeight = 0
        var charX = 0
        var charY = 0

        for (charCode in startChar until stopChar) {
            val charImg = drawCharToImage(charCode.toChar())
            val cw = charImg.width
            val ch = charImg.height

            if (ch > fontHeight) {
                fontHeight = ch
            }

            val loc = CharLocation(charX, charY, cw, ch)
            charLocations[charCode] = loc
            fontImages[charCode] = charImg

            charX += cw
            if (cw > 0 && ch > rowHeight) {
                rowHeight = ch
            }
            // If exceeding ~2k width, break line
            if (charX > 2048) {
                if (charX > textureWidth)
                    textureWidth = charX
                charX = 0
                charY += rowHeight
                rowHeight = 0
            }
        }
        // finalize
        textureWidth = max(textureWidth, charX)
        textureHeight = charY + rowHeight

        // Big final image
        val bigImage = BufferedImage(textureWidth, textureHeight, BufferedImage.TYPE_INT_ARGB)
        val g = bigImage.createGraphics()
        g.font = font
        g.color = Color(255, 255, 255, 0) // transparent
        g.fillRect(0, 0, textureWidth, textureHeight)
        g.color = Color.WHITE

        // Draw each char subimage
        for (charCode in startChar until stopChar) {
            val subImg = fontImages[charCode] ?: continue
            val loc = charLocations[charCode] ?: continue
            g.drawImage(subImg, loc.x, loc.y, null)
        }

        // Upload to GPU
        textureID = TextureUtil.uploadTextureImageAllocate(TextureUtil.glGenTextures(), bigImage, true, true)
    }

    /**
     * Draws a single char [c] into a small [BufferedImage].
     */
    private fun drawCharToImage(c: Char, source: Font = font): BufferedImage {
        // measure to get width/height
        val measureImg = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        val measureG = measureImg.createGraphics()
        measureG.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        measureG.font = font

        val fm = measureG.fontMetrics
        val glyphMetrics = if (source === font) fm else measureG.getFontMetrics(source)
        measureG.dispose()
        var w = glyphMetrics.charWidth(c) + 8
        if (w <= 0) w = 7
        var h = fm.height + 3
        if (h <= 0) h = font.size

        // real
        val charImg = BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB)
        val g2d = charImg.createGraphics()
        g2d.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON)
        g2d.font = source
        g2d.color = Color.WHITE
        g2d.drawString(c.toString(), 3, 1 + fm.ascent)
        g2d.dispose()
        return charImg
    }

    /**
     * Removes unused / old strings from the cache. Called by global GC every so often.
     */
    private fun collectGarbage() {
        val now = System.currentTimeMillis()

        cachedStringFonts.entries.removeIf { (_, cached) ->
            if (!cached.deleted && (now - cached.lastUsage) > CACHED_FONT_REMOVAL_TIME) {
                glDeleteLists(cached.displayList, 1)
                cached.deleted = true
                true
            } else {
                false
            }
        }
    }
}
