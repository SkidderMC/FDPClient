/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.client.renderer.GlStateManager
import net.minecraft.client.renderer.chunk.RenderChunk
import java.util.WeakHashMap

internal fun chunkOffset(elapsedMs: Long, duration: Int, distance: Float): Float {
    val rest = 1f - (elapsedMs.toFloat() / duration).coerceIn(0f, 1f)
    return distance * rest * rest * rest
}

object ChunkAnimator : Module("ChunkAnimator", Category.VISUAL, Category.SubCategory.RENDER_SELF, gameDetecting = false) {
    private val duration by int("Duration", 480, 100..2000).describe("Animation time in milliseconds.")
    private val distance by float("Distance", 12f, 1f..64f).describe("Initial vertical offset in blocks.")
    private val direction by choices("Direction", arrayOf("Rise", "Fall"), "Rise").describe("Animate chunks from below or above.")
    private data class Entry(val position: Long, val start: Long)
    private val visible = WeakHashMap<RenderChunk, Entry>()

    fun translate(chunk: RenderChunk) {
        if (!handleEvents()) return
        val pos = chunk.position.toLong()
        val now = System.nanoTime() / 1_000_000
        val entry = visible[chunk]?.takeIf { it.position == pos }
            ?: Entry(pos, now).also { visible[chunk] = it }
        val elapsed = now - entry.start
        if (elapsed >= duration) return
        val shift = chunkOffset(elapsed, duration, distance)
        GlStateManager.translate(0f, if (direction == "Rise") -shift else shift, 0f)
    }

    val onWorld = handler<WorldEvent> { visible.clear() }
    override fun onDisable() = visible.clear()
}
