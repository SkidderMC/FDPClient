/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Constant turn rate and velocity. State is x, z, speed, yaw, yaw rate. */
class CtrvFilter {
    private var filterState = DoubleArray(5)
    private var covariance = diagonal(5, 1.0)
    private val processNoise = diagonal(5, 0.0).also { noise ->
        noise[2][2] = 0.8
        noise[3][3] = 0.3
        noise[4][4] = 0.2
    }
    private val measurementNoise = arrayOf(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0))

    fun setState(next: DoubleArray) {
        filterState = next.copyOf(5)
    }

    fun yawRate() = filterState[4]

    fun predict(dt: Double): DoubleArray {
        val x = filterState[0]
        val z = filterState[1]
        val speed = filterState[2]
        val yaw = filterState[3]
        val rate = filterState[4]
        val turning = abs(rate) > 0.001
        val nextX: Double
        val nextZ: Double
        if (turning) {
            nextX = x + speed / rate * (sin(yaw + rate * dt) - sin(yaw))
            nextZ = z - speed / rate * (cos(yaw + rate * dt) - cos(yaw))
        } else {
            nextX = x + speed * dt * cos(yaw)
            nextZ = z + speed * dt * sin(yaw)
        }
        filterState = doubleArrayOf(nextX, nextZ, speed, yaw + rate * dt, rate)
        val jacobian = jacobian(dt, speed, yaw, rate, turning)
        val transposed = transpose(jacobian)
        covariance = addMatrices(multiplyMatrices(jacobian, multiplyMatrices(covariance, transposed)), processNoise)
        return doubleArrayOf(filterState[0], filterState[1])
    }

    fun update(measurement: DoubleArray) {
        val observation = arrayOf(
            doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0),
            doubleArrayOf(0.0, 1.0, 0.0, 0.0, 0.0),
        )
        val innovation = subtractVectors(measurement, doubleArrayOf(filterState[0], filterState[1]))
        val transposed = transpose(observation)
        val gainScale = invert2x2(addMatrices(multiplyMatrices(observation, multiplyMatrices(covariance, transposed)), measurementNoise))
        val gain = multiplyMatrices(covariance, multiplyMatrices(transposed, gainScale))
        filterState = addVectors(filterState, multiplyMatrixVector(gain, innovation))
        covariance = multiplyMatrices(subtractMatrices(diagonal(5, 1.0), multiplyMatrices(gain, observation)), covariance)
    }

    private fun jacobian(dt: Double, speed: Double, yaw: Double, rate: Double, turning: Boolean): Array<DoubleArray> {
        val matrix = Array(5) { DoubleArray(5) }
        if (turning) {
            val yaw2 = yaw + rate * dt
            matrix[0][0] = 1.0
            matrix[0][2] = (sin(yaw2) - sin(yaw)) / rate
            matrix[0][3] = speed / rate * (cos(yaw2) - cos(yaw))
            matrix[0][4] = -speed / (rate * rate) * (sin(yaw2) - sin(yaw)) + speed / rate * dt * cos(yaw2)
            matrix[1][1] = 1.0
            matrix[1][2] = -(cos(yaw2) - cos(yaw)) / rate
            matrix[1][3] = speed / rate * (sin(yaw2) - sin(yaw))
            matrix[1][4] = speed / (rate * rate) * (cos(yaw2) - cos(yaw)) + speed / rate * dt * sin(yaw2)
        } else {
            matrix[0][0] = 1.0
            matrix[0][2] = dt * cos(yaw)
            matrix[0][3] = -speed * dt * sin(yaw)
            matrix[1][1] = 1.0
            matrix[1][2] = dt * sin(yaw)
            matrix[1][3] = speed * dt * cos(yaw)
        }
        matrix[2][2] = 1.0
        matrix[3][3] = 1.0
        matrix[3][4] = dt
        matrix[4][4] = 1.0
        return matrix
    }
}
