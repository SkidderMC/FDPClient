/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import kotlin.math.abs

fun multiplyMatrixVector(matrix: Array<DoubleArray>, vector: DoubleArray): DoubleArray {
    val result = DoubleArray(matrix.size)
    for (row in matrix.indices) {
        for (column in matrix[row].indices) {
            result[row] += matrix[row][column] * vector[column]
        }
    }
    return result
}

fun multiplyMatrices(left: Array<DoubleArray>, right: Array<DoubleArray>): Array<DoubleArray> {
    val result = Array(left.size) { DoubleArray(right[0].size) }
    for (row in left.indices) {
        for (column in right[0].indices) {
            for (shared in left[0].indices) {
                result[row][column] += left[row][shared] * right[shared][column]
            }
        }
    }
    return result
}

fun diagonal(size: Int, value: Double): Array<DoubleArray> {
    val matrix = Array(size) { DoubleArray(size) }
    for (index in 0 until size) matrix[index][index] = value
    return matrix
}

fun transpose(matrix: Array<DoubleArray>): Array<DoubleArray> {
    val result = Array(matrix[0].size) { DoubleArray(matrix.size) }
    for (row in matrix.indices) {
        for (column in matrix[row].indices) result[column][row] = matrix[row][column]
    }
    return result
}

fun addMatrices(left: Array<DoubleArray>, right: Array<DoubleArray>): Array<DoubleArray> {
    val result = Array(left.size) { DoubleArray(left[0].size) }
    for (row in left.indices) {
        for (column in left[row].indices) result[row][column] = left[row][column] + right[row][column]
    }
    return result
}

fun subtractMatrices(left: Array<DoubleArray>, right: Array<DoubleArray>): Array<DoubleArray> {
    val result = Array(left.size) { DoubleArray(left[0].size) }
    for (row in left.indices) {
        for (column in left[row].indices) result[row][column] = left[row][column] - right[row][column]
    }
    return result
}

fun addVectors(left: DoubleArray, right: DoubleArray): DoubleArray {
    val result = DoubleArray(left.size)
    for (index in left.indices) result[index] = left[index] + right[index]
    return result
}

fun subtractVectors(left: DoubleArray, right: DoubleArray): DoubleArray {
    val result = DoubleArray(left.size)
    for (index in left.indices) result[index] = left[index] - right[index]
    return result
}

fun invert2x2(matrix: Array<DoubleArray>): Array<DoubleArray> {
    require(matrix.size == 2 && matrix[0].size == 2) { "Only 2x2 matrices are supported" }
    val determinant = matrix[0][0] * matrix[1][1] - matrix[0][1] * matrix[1][0]
    if (abs(determinant) < 1.0E-9) throw ArithmeticException("Matrix is singular and cannot be inverted.")
    val scale = 1.0 / determinant
    return arrayOf(
        doubleArrayOf(matrix[1][1] * scale, -matrix[0][1] * scale),
        doubleArrayOf(-matrix[1][0] * scale, matrix[0][0] * scale),
    )
}
