/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.attack

import net.ccbluex.liquidbounce.utils.client.ClientUtils.runTimeTicks
import net.ccbluex.liquidbounce.injection.lunar.ForgeCompat
import org.lwjgl.input.Mouse
import java.nio.ByteBuffer

object CPSCounter {
    private const val MAX_CPS = 50
    private val TIMESTAMP_BUFFERS = Array(MouseButton.entries.size) { RollingArrayLongBuffer(MAX_CPS) }

    /**
     * Registers a mouse button click
     *
     * @param button The clicked button
     */
    fun registerClick(button: MouseButton) {
        TIMESTAMP_BUFFERS[button.ordinal].add(runTimeTicks.toLong())
        if (button == MouseButton.LEFT) net.ccbluex.liquidbounce.utils.timing.RecordedClicks.click()
    }

    /**
     * Gets the count of clicks that have occurred in the last 1000ms
     *
     * @param button The mouse button
     * @return The CPS
     */
    fun getCPS(button: MouseButton, timeStampsSince: Int = runTimeTicks - 20) =
        TIMESTAMP_BUFFERS[button.ordinal].getTimestampsSince(timeStampsSince.toLong())

    enum class MouseButton { LEFT, MIDDLE, RIGHT }


    fun mouseWithinBounds(mouseX: Int, mouseY: Int, x: Float, y: Float, x2: Float, y2: Float) = mouseX >= x && mouseX < x2 && mouseY >= y && mouseY < y2

    fun isHovering(mouseX: Int, mouseY: Int, x: Int, y: Int, width: Int, height: Int): Boolean {
        return mouseX in x..width && mouseY >= y && mouseY <= height
    }

    fun setMouseButtonState(mouseButton: Int, held: Boolean) {
        ForgeCompat.postMouseEvent(mouseButton, held)
        val field = Mouse::class.java.getDeclaredField("buttons").apply { isAccessible = true }
        val buttons = field.get(null) as ByteBuffer
        buttons.put(mouseButton, (if (held) 1 else 0).toByte())
    }
}
