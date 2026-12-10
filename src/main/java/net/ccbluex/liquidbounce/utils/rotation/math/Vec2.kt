/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec2(val x: Double, val y: Double) {
    fun add(other: Vec2) = Vec2(x + other.x, y + other.y)

    fun subtract(other: Vec2) = Vec2(x - other.x, y - other.y)

    fun scale(factor: Double) = Vec2(x * factor, y * factor)

    fun length() = sqrt(x * x + y * y)

    fun normalize(): Vec2 {
        val len = length()
        return if (len == 0.0) this else scale(1.0 / len)
    }

    fun clampLength(max: Double): Vec2 {
        val len = length()
        return if (len > max && len > 0.0) scale(max / len) else this
    }

    fun dot(other: Vec2) = x * other.x + y * other.y

    fun lerp(other: Vec2, t: Double) = Vec2(x + (other.x - x) * t, y + (other.y - y) * t)

    companion object {
        val ZERO = Vec2(0.0, 0.0)
    }
}

fun Vec2.perpendicular(): Vec2 {
    val inverseX = 1.0 / x
    if (!inverseX.isFinite()) return Vec2(1.0, 0.0)
    val perpendicularY = -x * inverseX / y
    return if (perpendicularY.isFinite()) Vec2(inverseX, perpendicularY) else Vec2(0.0, 1.0)
}

fun Vec2.rotate(radians: Double): Vec2 {
    val cosine = cos(radians)
    val sine = sin(radians)
    return Vec2(x * cosine - y * sine, x * sine + y * cosine)
}
