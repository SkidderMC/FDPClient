/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles
import net.ccbluex.liquidbounce.utils.rotation.math.RandomizedSpan
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.sign

data class ForecastSample(
    val playerPos: Vec3,
    val targetPos: Vec3,
    val angularVelocity: Double,
    val angularAcceleration: Double,
    val predictedAngle: Double,
    val previousAngle: Double,
    val tickSpan: Int,
    var filtered: Boolean = false,
    var tooClose: Boolean = false,
)

data class GridRect(val minCol: Int, val maxCol: Int, val minRow: Int, val maxRow: Int)

class DelayedCache(private val delay: () -> Double) {
    var value: Any? = null
    private var remaining = 0

    fun reset() {
        remaining = 0
    }

    fun update(next: Any?) {
        if (remaining == 0) {
            value = next
            remaining = delay().toInt()
        } else if (remaining > 0) {
            remaining--
        }
    }
}

class ForceTicker {
    var interpolationDuration = 1
    var elapsedTicks = 0
    var lastRegenTick = 0
    var syncInterpolation = false
    val regenDelay = RandomizedSpan(1.0, 5.0)
    val interpolation = RandomizedSpan(1.0, 5.0)
    private var ticksUntilRegen = 0

    fun tick(worldTick: Int) {
        if (ticksUntilRegen == 0) {
            lastRegenTick = worldTick
            ticksUntilRegen = regenDelay.nextInt().coerceAtLeast(1)
            elapsedTicks = 0
            interpolationDuration = if (syncInterpolation) ticksUntilRegen else interpolation.nextInt().coerceAtLeast(1)
        }
        ticksUntilRegen--
        elapsedTicks++
    }
}

fun clampToBox(point: Vec3, box: net.minecraft.util.AxisAlignedBB) = Vec3(
    MathHelper.clamp_double(point.xCoord, box.minX, box.maxX),
    MathHelper.clamp_double(point.yCoord, box.minY, box.maxY),
    MathHelper.clamp_double(point.zCoord, box.minZ, box.maxZ),
)

fun extrapolate(origin: Vec3, motion: Vec3, ticks: Int): ArrayList<Vec3> {
    val points = ArrayList<Vec3>()
    var position = origin
    var velocity = motion
    var count = 0
    while (count < ticks) {
        velocity = Vec3(velocity.xCoord * 0.91, (velocity.yCoord - 0.08) * 0.98, velocity.zCoord * 0.91)
        position = position.add(velocity)
        points.add(position)
        count++
    }
    if (points.isEmpty()) points.add(origin)
    return points
}

fun clampedPoint(points: List<Vec3>, index: Int): Vec3 {
    if (points.isEmpty()) return Vec3(0.0, 0.0, 0.0)
    return points[index.coerceIn(0, points.lastIndex)]
}

fun overlapPitch(eyes: List<Vec3>, targets: List<Vec3>, entity: EntityLivingBase, eyeHeight: Double, current: Double): DoubleArray {
    val count = minOf(eyes.size, targets.size)
    if (count == 0) return doubleArrayOf(current, current)
    val ranges = ArrayList<DoubleArray>(count)
    val edges = ArrayList<Double>()
    for (index in 0 until count) {
        val box = EntityBounds.boxAt(entity, targets[index], false)
        val range = HitboxAngles.pitchRange(eyes[index].addVector(0.0, eyeHeight, 0.0), box)
        ranges.add(range)
        edges.add(range[0])
        edges.add(range[1])
    }
    val first = bestEdge(edges, ranges, current, -1)
    val second = bestEdge(edges, ranges, first.angle, first.index)
    return doubleArrayOf(minOf(first.angle, second.angle), maxOf(first.angle, second.angle))
}

private data class EdgePick(val angle: Double, val index: Int)

private fun bestEdge(edges: List<Double>, ranges: List<DoubleArray>, prefer: Double, skip: Int): EdgePick {
    var bestCount = -1
    var bestDistance = 0.0
    var angle = prefer
    var chosen = 0
    for (index in edges.indices) {
        val candidate = edges[index]
        val skipped = index == skip || skip >= 0 && candidate == prefer
        val count = if (skipped) -1 else ranges.count { candidate >= it[0] && candidate <= it[1] }
        val distance = abs(prefer - candidate)
        if (count > bestCount || count == bestCount && distance < bestDistance) {
            bestCount = count
            bestDistance = distance
            angle = candidate
            chosen = index
        }
    }
    return EdgePick(angle, chosen)
}

fun largestCell(grid: List<List<Vec2?>>): Pair<Vec2, Vec2>? {
    if (grid.isEmpty()) return null
    val rows = grid.maxOf { it.size }
    if (rows == 0) return null
    val heights = IntArray(grid.size)
    var bestArea = 0
    var best: GridRect? = null
    for (row in 0 until rows) {
        growHeights(grid, heights, row)
        val found = widestBar(heights, row)
        if (found != null && found.first > bestArea) {
            bestArea = found.first
            best = found.second
        }
    }
    val rect = best ?: return null
    val start = grid[rect.minCol].getOrNull(rect.minRow) ?: return null
    val end = grid[rect.maxCol].getOrNull(rect.maxRow) ?: return null
    return start to end
}

private fun growHeights(grid: List<List<Vec2?>>, heights: IntArray, row: Int) {
    for (col in grid.indices) {
        heights[col] = if (grid[col].getOrNull(row) != null) heights[col] + 1 else 0
    }
}

private fun widestBar(heights: IntArray, row: Int): Pair<Int, GridRect>? {
    val stack = ArrayList<Int>()
    var bestArea = 0
    var best: GridRect? = null
    for (col in 0..heights.size) {
        val height = if (col == heights.size) 0 else heights[col]
        while (stack.isNotEmpty() && height < heights[stack.last()]) {
            val popped = heights[stack.removeAt(stack.lastIndex)]
            val right = col - 1
            val left = if (stack.isEmpty()) 0 else stack.last() + 1
            val area = popped * (right - left + 1)
            if (area > bestArea) {
                bestArea = area
                best = GridRect(left, right, row - popped + 1, row)
            }
        }
        if (col < heights.size) stack.add(col)
    }
    val rect = best ?: return null
    return bestArea to rect
}

class SpanEnds(val player: Vec3, val target: Vec3, val previousPlayer: Vec3, val previousTarget: Vec3)

fun yawPair(ends: SpanEnds, entity: EntityLivingBase, stopped: Boolean): Array<ForecastSample> {
    val nowBox = EntityBounds.boxAt(entity, ends.target, false)
    val thenBox = EntityBounds.boxAt(entity, ends.previousTarget, false)
    val now = YawSpan.range(ends.player, nowBox)
    val then = YawSpan.range(ends.previousPlayer, thenBox)
    return anglePair(ends.player, ends.target, AngleEnds(now, then), stopped, true)
}

fun pitchPair(ends: SpanEnds, entity: EntityLivingBase, stopped: Boolean): Array<ForecastSample> {
    val now = HitboxAngles.pitchRange(ends.player, EntityBounds.boxAt(entity, ends.target, false))
    val then = HitboxAngles.pitchRange(ends.previousPlayer, EntityBounds.boxAt(entity, ends.previousTarget, false))
    return anglePair(ends.player, ends.target, AngleEnds(now, then), stopped, false)
}

class AngleEnds(val now: DoubleArray, val then: DoubleArray)

private fun anglePair(player: Vec3, target: Vec3, ends: AngleEnds, stopped: Boolean, wrap: Boolean): Array<ForecastSample> {
    val low = if (wrap) MathHelper.wrapAngleTo180_double(ends.now[0]) else ends.now[0]
    val high = if (wrap) MathHelper.wrapAngleTo180_double(ends.now[1]) else ends.now[1]
    val previousLow = if (wrap) MathHelper.wrapAngleTo180_double(ends.then[0]) else ends.then[0]
    val previousHigh = if (wrap) MathHelper.wrapAngleTo180_double(ends.then[1]) else ends.then[1]
    var lowSpeed = EntityBounds.signedDelta(previousLow, low)
    var highSpeed = EntityBounds.signedDelta(previousHigh, high)
    if (stopped) {
        lowSpeed = 0.0
        highSpeed = 0.0
    }
    val first = ForecastSample(player, target, lowSpeed, 0.0, low, previousLow, 1)
    val second = ForecastSample(player, target, highSpeed, 0.0, high, previousHigh, 1)
    return arrayOf(first, second)
}

fun towardZero(value: Int) = (sign(value.toDouble()) * (abs(value) - 1)).toInt()
