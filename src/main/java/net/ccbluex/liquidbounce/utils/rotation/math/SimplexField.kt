/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import kotlin.math.floor
import kotlin.math.sqrt

/** Deterministic 2D simplex field. Output sits in about [-1, 1]. */
object SimplexField {
    private val gradients = arrayOf(
        intArrayOf(1, 1), intArrayOf(-1, 1), intArrayOf(1, -1), intArrayOf(-1, -1),
        intArrayOf(1, 0), intArrayOf(-1, 0), intArrayOf(1, 0), intArrayOf(-1, 0),
        intArrayOf(0, 1), intArrayOf(0, -1), intArrayOf(0, 1), intArrayOf(0, -1),
    )

    private val source = intArrayOf(
        151, 160, 137, 91, 90, 15, 131, 13, 201, 95, 96, 53, 194, 233, 7, 225, 140, 36, 103, 30, 69, 142,
        8, 99, 37, 240, 21, 10, 23, 190, 6, 148, 247, 120, 234, 75, 0, 26, 197, 62, 94, 252, 219, 203, 117,
        35, 11, 32, 57, 177, 33, 88, 237, 149, 56, 87, 174, 20, 125, 136, 171, 168, 68, 175, 74, 165, 71,
        134, 139, 48, 27, 166, 77, 146, 158, 231, 83, 111, 229, 122, 60, 211, 133, 230, 220, 105, 92, 41,
        55, 46, 245, 40, 244, 102, 143, 54, 65, 25, 63, 161, 1, 216, 80, 73, 209, 76, 132, 187, 208, 89,
        18, 169, 200, 196, 135, 130, 116, 188, 159, 86, 164, 100, 109, 198, 173, 186, 3, 64, 52, 217, 226,
        250, 124, 123, 5, 202, 38, 147, 118, 126, 255, 82, 85, 212, 207, 206, 59, 227, 47, 16, 58, 17, 182,
        189, 28, 42, 223, 183, 170, 213, 119, 248, 152, 2, 44, 154, 163, 70, 221, 153, 101, 155, 167, 43,
        172, 9, 129, 22, 39, 253, 19, 98, 108, 110, 79, 113, 224, 232, 178, 185, 112, 104, 218, 246, 97,
        228, 251, 34, 242, 193, 238, 210, 144, 12, 191, 179, 162, 241, 81, 51, 145, 235, 249, 14, 239,
        107, 49, 192, 214, 31, 181, 199, 106, 157, 184, 84, 204, 176, 115, 121, 50, 45, 127, 4, 150, 254,
        138, 236, 205, 93, 222, 114, 67, 29, 24, 72, 243, 141, 128, 195, 78, 66, 215, 61, 156, 180,
    )

    private val perm = IntArray(512) { source[it and 255] }

    fun noise(x: Double, y: Double): Float {
        val skew = (sqrt(3.0) - 1.0) / 2.0
        val unskew = (3.0 - sqrt(3.0)) / 6.0
        val skewed = (x + y) * skew
        val originX = floor(x + skewed).toInt()
        val originY = floor(y + skewed).toInt()
        val unskewed = (originX + originY) * unskew
        val x0 = x - (originX - unskewed)
        val y0 = y - (originY - unskewed)
        val stepX = if (x0 > y0) 1 else 0
        val stepY = if (x0 > y0) 0 else 1
        val x1 = x0 - stepX + unskew
        val y1 = y0 - stepY + unskew
        val x2 = x0 - 1.0 + 2.0 * unskew
        val y2 = y0 - 1.0 + 2.0 * unskew
        val ii = originX and 255
        val jj = originY and 255
        val n0 = contribution(perm[ii + perm[jj]] % 12, x0, y0)
        val n1 = contribution(perm[ii + stepX + perm[jj + stepY]] % 12, x1, y1)
        val n2 = contribution(perm[ii + 1 + perm[jj + 1]] % 12, x2, y2)
        return (70.0 * (n0 + n1 + n2)).toFloat()
    }

    private fun contribution(gradient: Int, x: Double, y: Double): Double {
        var weight = 0.5 - x * x - y * y
        if (weight < 0.0) return 0.0
        weight *= weight
        val g = gradients[gradient]
        return weight * weight * (g[0] * x + g[1] * y)
    }
}
