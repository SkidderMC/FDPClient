/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

/** Constant-acceleration filter on two independent axes. State is x, vx, ax, z, vz, az. */
class KalmanFilter2D {
    private var filterState = DoubleArray(6)
    private var covariance = diagonal(6, 1.0)
    private val processNoise = diagonal(6, 0.0).also { noise ->
        noise[0][0] = 0.2
        noise[1][1] = 0.05
        noise[2][2] = 0.01
        noise[3][3] = 0.2
        noise[4][4] = 0.05
        noise[5][5] = 0.01
    }
    private val measurementNoise = arrayOf(doubleArrayOf(1.0, 0.0), doubleArrayOf(0.0, 1.0))

    fun setState(next: DoubleArray) {
        filterState = next.copyOf(6)
    }

    fun predict(dt: Double): DoubleArray {
        val halfDt2 = 0.5 * dt * dt
        val axis = arrayOf(
            doubleArrayOf(1.0, dt, halfDt2),
            doubleArrayOf(0.0, 1.0, dt),
            doubleArrayOf(0.0, 0.0, 1.0),
        )
        val transition = Array(6) { DoubleArray(6) }
        for (row in 0 until 3) {
            for (column in 0 until 3) {
                transition[row][column] = axis[row][column]
                transition[row + 3][column + 3] = axis[row][column]
            }
        }
        filterState = multiplyMatrixVector(transition, filterState)
        val transposed = transpose(transition)
        covariance = addMatrices(multiplyMatrices(transition, multiplyMatrices(covariance, transposed)), processNoise)
        return doubleArrayOf(filterState[0], filterState[3])
    }

    fun update(measurement: DoubleArray) {
        val observation = arrayOf(
            doubleArrayOf(1.0, 0.0, 0.0, 0.0, 0.0, 0.0),
            doubleArrayOf(0.0, 0.0, 0.0, 1.0, 0.0, 0.0),
        )
        val innovation = subtractVectors(measurement, doubleArrayOf(filterState[0], filterState[3]))
        val transposed = transpose(observation)
        val gainScale = invert2x2(addMatrices(multiplyMatrices(observation, multiplyMatrices(covariance, transposed)), measurementNoise))
        val gain = multiplyMatrices(covariance, multiplyMatrices(transposed, gainScale))
        filterState = addVectors(filterState, multiplyMatrixVector(gain, innovation))
        covariance = multiplyMatrices(subtractMatrices(diagonal(6, 1.0), multiplyMatrices(gain, observation)), covariance)
    }
}
