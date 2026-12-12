/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionForecastTest {

    @Test
    fun `linear filter advances position by velocity`() {
        val filter = KalmanFilter2D()
        filter.setState(doubleArrayOf(0.0, 1.0, 0.0, 5.0, 0.0, 0.0))
        val next = filter.predict(1.0)
        assertEquals(1.0, next[0], 1e-9)
        assertEquals(5.0, next[1], 1e-9)
    }

    @Test
    fun `constant turn filter moves along the heading when the rate is zero`() {
        val filter = CtrvFilter()
        filter.setState(doubleArrayOf(0.0, 0.0, 2.0, 0.0, 0.0))
        val next = filter.predict(1.0)
        assertEquals(2.0, next[0], 1e-9)
        assertEquals(0.0, next[1], 1e-9)
    }

    @Test
    fun `hybrid blend stays finite and follows the measured axis`() {
        val hybrid = HybridPredictor()
        hybrid.initState(0.0, 0.0, 0.05, 0.0, 0.05)
        hybrid.updateMeasurement(0.0, 0.0)
        val next = hybrid.predictNext()
        assertTrue(next[0].isFinite() && next[1].isFinite())
        assertTrue(next[0] > 0.0)
    }

    @Test
    fun `vertical coast applies gravity and drag`() {
        val dropped = dampMotion(0.0, 0.0, 0.0, false, 0.6f)
        assertEquals(-0.0784, dropped[1], 1e-6)
    }

    @Test
    fun `air tick falls`() {
        val pose = LivingPose()
        pose.y = 10.0
        val fallen = airTicks(pose, 0f, 0f, 0f, 1)
        assertTrue(fallen.last().y < 10.0)
        assertTrue(fallen.last().my < 0.0)
    }

    @Test
    fun `bow at full draw reaches the vanilla speed`() {
        assertEquals(3f, bowPower(20), 1e-5f)
        assertEquals(0f, bowPower(0), 0f)
    }

    @Test
    fun `arrow loses the gravity step after drag`() {
        val next = coastArrow(1.0, 1.0, 1.0, false)
        assertEquals(0.99, next[0], 1e-9)
        assertEquals(0.94, next[1], 1e-9)
        assertEquals(0.99, next[2], 1e-9)
    }

    @Test
    fun `thrown gravity depends on the item kind`() {
        assertEquals(0.07f, thrownGravity(ThrownKind.BOTTLE), 0f)
        assertEquals(0.05f, thrownGravity(ThrownKind.SPLASH), 0f)
        assertEquals(0.03f, thrownGravity(ThrownKind.OTHER), 0f)
    }
}
