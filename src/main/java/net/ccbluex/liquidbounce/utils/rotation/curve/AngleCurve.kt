/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.curve

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.ccbluex.liquidbounce.utils.rotation.math.SampleWindow
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.random.Random

fun unwrapAngles(samples: List<Double>): List<Double> {
    val unwrapped = ArrayList<Double>(samples.size)
    var previous = Double.NaN
    for (sample in samples) {
        var angle = sample
        if (previous.isFinite()) {
            val delta = angle - previous
            if (delta > 180.0) angle -= 360.0
            if (delta < -180.0) angle += 360.0
        }
        previous = angle
        unwrapped.add(angle)
    }
    return unwrapped
}

data class AngleForecast(
    val slope: Double,
    val intercept: Double,
    val predicted: Double,
    val base: Double,
    val ticks: Int,
)

data class ForecastWindow(val fromTick: Int, val toTick: Int, val size: Int, val boundIndex: Int)

fun forecastAngleBounds(
    playerPosition: (tick: Int) -> Vec3,
    targetPosition: (tick: Int) -> Vec3,
    target: EntityLivingBase,
    ticks: ForecastWindow,
): Array<AngleForecast>? {
    val samples = SampleWindow(ticks.size)
    val start = ticks.fromTick - ticks.size + 1
    var previous = 0.0
    var travelled = 0.0
    var origin = 0.0
    for (tick in start..ticks.fromTick) {
        val eyes = playerPosition(tick)
        val box = EntityBounds.boxAt(target, targetPosition(tick), true)
        val yaw = MathHelper.wrapAngleTo180_double(YawSpan.range(eyes, box)[ticks.boundIndex])
        val opening = tick == start
        if (opening) {
            previous = yaw
            origin = yaw
            samples.add(0.0)
        }
        if (!opening) {
            val delta = EntityBounds.signedDelta(previous, yaw)
            val inside = box.isVecInside(Vec3(eyes.xCoord, (box.minY + box.maxY) / 2.0, eyes.zCoord))
            if (inside || abs(delta) > 90.0) break
            travelled += delta
            previous = yaw
            samples.add(travelled)
        }
    }
    if (samples.samples.size < 2) return null
    val fit = samples.linearRegression()
    val ahead = ticks.toTick - start
    val slope = abs(fit[0])
    val intercept = abs(fit[1])
    return arrayOf(
        AngleForecast(slope, intercept, MathHelper.wrapAngleTo180_double(slope * ahead + intercept + origin), origin, ahead),
        AngleForecast(-slope, -intercept, MathHelper.wrapAngleTo180_double(-slope * ahead - intercept + origin), origin, ahead),
    )
}

class BezierPath {
    val points = ArrayList<Vec2>()
    var progress = 0.0
        private set
    var previousProgress = 0.0
        private set
    var speedScale = 1.0
    var stationary = false
    var durationTicks = 0

    fun evaluate(t: Double): Vec2 {
        if (stationary || points.isEmpty()) return Vec2.ZERO
        var level = points.toMutableList()
        while (level.size > 1) {
            val next = ArrayList<Vec2>(level.size - 1)
            for (index in 0 until level.lastIndex) {
                next.add(level[index].lerp(level[index + 1], t))
            }
            level = next
        }
        return level[0]
    }

    fun advance(amount: Double) {
        setProgress((progress + amount).coerceIn(0.0, 1.0))
    }

    fun setProgress(value: Double) {
        previousProgress = progress
        progress = value
    }
}

class CatmullRomSmoother {
    private var previousYaw = 0f
    private var previousPitch = 0f
    private val random = Random.Default

    fun smooth(history: List<Rotation>, secondary: List<Rotation>, target: Rotation): Rotation {
        val fallback = history.lastOrNull() ?: return target
        if (history.size < 4 || secondary.size < 4) return fallback
        val first = catmull(history.takeLast(4), 0.5f)
        val second = catmull(secondary.takeLast(4), 0.5f)
        return blend(first, second, target)
    }

    private fun catmull(points: List<Rotation>, t: Float): Rotation {
        val t2 = t * t
        val t3 = t2 * t
        val a = 0.5f * (-t3 + 2f * t2 - t)
        val b = 0.5f * (3f * t3 - 5f * t2 + 2f)
        val c = 0.5f * (-3f * t3 + 4f * t2 + t)
        val d = 0.5f * (t3 - t2)
        return Rotation(
            a * points[0].yaw + b * points[1].yaw + c * points[2].yaw + d * points[3].yaw,
            a * points[0].pitch + b * points[1].pitch + c * points[2].pitch + d * points[3].pitch,
        )
    }

    private fun blend(start: Rotation, mid: Rotation, target: Rotation): Rotation {
        val yaw = wrap(mid.yaw - start.yaw) + wrap(target.yaw - mid.yaw)
        val pitch = wrap(mid.pitch - start.pitch) + wrap(target.pitch - mid.pitch)
        val jitter = { (random.nextFloat() - 0.5f) * 0.2f }
        val result = Rotation(
            wrap360(start.yaw + (yaw + previousYaw) * 0.2f + jitter()),
            (start.pitch + (pitch + previousPitch) * 0.2f + jitter()).coerceIn(-90f, 90f),
        )
        previousYaw = yaw
        previousPitch = pitch
        return result
    }

    private fun wrap(angle: Float) = (angle + 180f) % 360f - 180f

    private fun wrap360(angle: Float) = (angle + 360f) % 360f
}
