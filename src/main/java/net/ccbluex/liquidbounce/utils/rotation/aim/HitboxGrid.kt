/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.math.HitboxAngles
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3

class HitboxGrid(val tightYaw: DoubleArray, val wideYaw: DoubleArray, val tightPitch: DoubleArray, val widePitch: DoubleArray)

fun surfaceBounds(eyes: Vec3, box: AxisAlignedBB, yaw: DoubleArray, pitch: DoubleArray): HitboxGrid {
    val tight = ArrayList<List<Vec2?>>()
    val wide = ArrayList<List<Vec2?>>()
    val steps = 10
    for (column in 0..steps) {
        val u = column.toDouble() / steps
        val yawAngle = HitboxAngles.lerpRange(yaw, u)
        val tightRow = ArrayList<Vec2?>()
        val wideRow = ArrayList<Vec2?>()
        for (row in 0..steps) {
            val v = row.toDouble() / steps
            val distance = boxDistance(eyes, yawAngle, HitboxAngles.lerpRange(pitch, v), box)
            val point = Vec2(u, v)
            wideRow.add(if (distance != null) point else null)
            tightRow.add(if (distance != null && distance <= 9.0) point else null)
        }
        tight.add(tightRow)
        wide.add(wideRow)
    }
    return HitboxGrid(
        spanFrom(largestCell(tight), yaw, pitch, true, yaw),
        spanFrom(largestCell(wide), yaw, pitch, true, yaw),
        spanFrom(largestCell(tight), yaw, pitch, false, pitch),
        spanFrom(largestCell(wide), yaw, pitch, false, pitch),
    )
}

fun boxDistance(eyes: Vec3, yaw: Double, pitch: Double, box: AxisAlignedBB): Double? {
    if (box.isVecInside(eyes)) return 0.0
    val direction = lookVector(yaw, pitch)
    val end = eyes.addVector(direction.xCoord * 6.0, direction.yCoord * 6.0, direction.zCoord * 6.0)
    val hit = box.calculateIntercept(eyes, end) ?: return null
    return hit.hitVec.squareDistanceTo(eyes)
}

private fun spanFrom(cell: Pair<Vec2, Vec2>?, yaw: DoubleArray, pitch: DoubleArray, horizontal: Boolean, fallback: DoubleArray): DoubleArray {
    if (cell == null) return fallback.copyOf()
    val source = if (horizontal) yaw else pitch
    val first = if (horizontal) cell.first.x else cell.first.y
    val second = if (horizontal) cell.second.x else cell.second.y
    val low = HitboxAngles.lerpRange(source, minOf(first, second))
    val high = HitboxAngles.lerpRange(source, maxOf(first, second))
    return doubleArrayOf(low, high)
}
