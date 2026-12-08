/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.inventory

import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Simulates cursor travel between chest slots to derive human-like click spacing.
 */
class ChestStealerMousePath(mode: String) {

    private val impl = when (mode) {
        "Linear" -> LinearPath()
        "Cubic" -> CubicPath()
        "Smooth" -> SmoothPath()
        else -> InstantPath()
    }

    private var cursorX = 0.0
    private var cursorY = 0.0

    fun reset(centerX: Double, centerY: Double) {
        cursorX = centerX
        cursorY = centerY
        impl.onReset()
    }

    fun travelDelayMs(fromSlot: Int, toSlot: Int, ignoreNeighbours: Boolean): Int {
        val (fromX, fromY) = slotCenter(fromSlot)
        val (toX, toY) = slotCenter(toSlot)

        if (ignoreNeighbours && distance(fromX, fromY, toX, toY) < NEIGHBOR_SNAP_DISTANCE) {
            cursorX = toX
            cursorY = toY
            return 0
        }

        return impl.advance(cursorX, cursorY, toX, toY).also { step ->
            cursorX += step.dx
            cursorY += step.dy
            if (distance(cursorX, cursorY, toX, toY) <= 3.0) {
                cursorX = toX
                cursorY = toY
            }
        }.delayMs
    }

    private fun slotCenter(slot: Int): Pair<Double, Double> {
        val col = slot % SLOT_COLUMNS
        val row = slot / SLOT_COLUMNS
        val x = col * SLOT_PITCH + SLOT_HALF
        val y = row * SLOT_PITCH + SLOT_HALF
        return x to y
    }

    private fun distance(ax: Double, ay: Double, bx: Double, by: Double): Double {
        val dx = ax - bx
        val dy = ay - by
        return sqrt(dx * dx + dy * dy)
    }

    private data class Step(val dx: Double, val dy: Double, val delayMs: Int)

    private interface PathImpl {
        fun onReset() {}
        fun advance(cx: Double, cy: Double, tx: Double, ty: Double): Step
    }

    private class InstantPath : PathImpl {
        override fun advance(cx: Double, cy: Double, tx: Double, ty: Double) =
            Step(tx - cx, ty - cy, 0)
    }

    private class LinearPath : PathImpl {
        private var speed = randomSpeed()

        override fun onReset() {
            speed = randomSpeed()
        }

        override fun advance(cx: Double, cy: Double, tx: Double, ty: Double): Step {
            val dx = tx - cx
            val dy = ty - cy
            val len = sqrt(dx * dx + dy * dy)
            if (len <= 5.0) {
                return Step(dx, dy, tickDelay(len))
            }

            speed = randomSpeed()
            val step = speed.toDouble()
            return Step(dx / len * step, dy / len * step, tickDelay(step))
        }
    }

    private class CubicPath : PathImpl {
        private var speed = randomSpeed()

        override fun onReset() {
            speed = randomSpeed()
        }

        override fun advance(cx: Double, cy: Double, tx: Double, ty: Double): Step {
            val dx = tx - cx
            val dy = ty - cy
            val len = sqrt(dx * dx + dy * dy)
            if (len <= 5.0) {
                return Step(dx, dy, tickDelay(len))
            }

            val scale = (1.0 / (len / 25.0).coerceAtLeast(1.0)).coerceIn(0.5, 1.0)
            speed = randomSpeed()
            val step = speed * scale
            return Step(dx / len * step, dy / len * step, tickDelay(step))
        }
    }

    private class SmoothPath : PathImpl {
        private var velocityX = 0.0
        private var velocityY = 0.0

        override fun onReset() {
            velocityX = 0.0
            velocityY = 0.0
        }

        override fun advance(cx: Double, cy: Double, tx: Double, ty: Double): Step {
            val dx = tx - cx
            val dy = ty - cy
            val len = sqrt(dx * dx + dy * dy)
            if (len <= 2.5) {
                velocityX = 0.0
                velocityY = 0.0
                return Step(dx, dy, tickDelay(len))
            }

            val targetVx = dx / len * randomSpeed()
            val targetVy = dy / len * randomSpeed()
            velocityX += (targetVx - velocityX) * 0.35
            velocityY += (targetVy - velocityY) * 0.35

            val moveLen = sqrt(velocityX * velocityX + velocityY * velocityY).coerceAtLeast(0.5)
            return Step(velocityX, velocityY, tickDelay(moveLen))
        }
    }

    private companion object {
        const val SLOT_COLUMNS = 9
        const val SLOT_PITCH = 18.0
        const val SLOT_HALF = 9.0
        const val NEIGHBOR_SNAP_DISTANCE = 20.0
        const val MS_PER_PIXEL = 6

        fun randomSpeed(): Int = RandomUtils.nextInt(4, 6)

        fun tickDelay(distance: Double): Int =
            (distance * MS_PER_PIXEL + RandomUtils.nextInt(0, 12)).roundToInt().coerceAtLeast(0)
    }
}
