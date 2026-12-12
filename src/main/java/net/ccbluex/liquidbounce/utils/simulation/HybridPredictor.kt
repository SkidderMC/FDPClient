/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sqrt

/** Blends the straight filter and the turning filter by how fast the heading changes. */
class HybridPredictor {
    private val linear = KalmanFilter2D()
    private val turning = CtrvFilter()

    fun predictNext(): DoubleArray {
        val straight = linear.predict(0.05)
        val curved = turning.predict(0.05)
        val weight = 1.0 / (1.0 + exp(-8.2 * (abs(turning.yawRate()) - 2.4)))
        return doubleArrayOf(
            (1.0 - weight) * straight[0] + weight * curved[0],
            (1.0 - weight) * straight[1] + weight * curved[1],
        )
    }

    fun initVertical(origin: Vec3, later: Vec3, dt: Double) = initState(origin.yCoord, 0.0, later.yCoord, 0.0, dt)

    fun initHorizontal(origin: Vec3, later: Vec3, dt: Double) = initState(origin.xCoord, origin.zCoord, later.xCoord, later.zCoord, dt)

    fun initPlanar(origin: Vec2, later: Vec2, dt: Double) = initState(origin.x, origin.y, later.x, later.y, dt)

    fun initState(x: Double, z: Double, nextX: Double, nextZ: Double, dt: Double) {
        val safeDt = if (dt == 0.0) 1.0 else dt
        val velocityX = (nextX - x) / safeDt
        val velocityZ = (nextZ - z) / safeDt
        linear.setState(doubleArrayOf(x, velocityX, 0.0, z, velocityZ, 0.0))
        turning.setState(doubleArrayOf(x, z, sqrt(velocityX * velocityX + velocityZ * velocityZ), atan2(velocityZ, velocityX), 0.0))
    }

    fun updateMeasurement(x: Double, z: Double) {
        val sample = doubleArrayOf(x, z)
        linear.update(sample)
        turning.update(sample)
    }
}
