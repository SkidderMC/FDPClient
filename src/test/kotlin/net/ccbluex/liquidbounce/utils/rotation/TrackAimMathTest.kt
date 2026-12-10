/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation

import net.ccbluex.liquidbounce.utils.rotation.aim.largestCell
import net.ccbluex.liquidbounce.utils.rotation.aim.weightedSamples
import net.ccbluex.liquidbounce.utils.rotation.curve.BrakeLimits
import net.ccbluex.liquidbounce.utils.rotation.curve.MouseTrajectory
import net.ccbluex.liquidbounce.utils.rotation.curve.simulateTrajectory
import net.ccbluex.liquidbounce.utils.rotation.curve.unwrapAngles
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.ccbluex.liquidbounce.utils.rotation.math.SampleWindow
import net.ccbluex.liquidbounce.utils.rotation.math.SimplexField
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TrackAimMathTest {

    @Test
    fun `unwrap keeps a crossing continuous`() {
        val unwrapped = unwrapAngles(listOf(170.0, -170.0))
        assertEquals(190.0, unwrapped[1], 1e-6)
    }

    @Test
    fun `regression recovers a straight climb`() {
        val window = SampleWindow(4)
        listOf(0.0, 2.0, 4.0, 6.0).forEach(window::add)
        val fit = window.linearRegression()
        assertEquals(2.0, fit[0], 1e-6)
    }

    @Test
    fun `simplex stays finite and bounded`() {
        val sample = SimplexField.noise(0.25, 1.5)
        assertTrue(sample.isFinite())
        assertTrue(abs(sample) <= 1.5f)
    }

    @Test
    fun `yaw span of a box in front is finite`() {
        val origin = Vec3(0.0, 1.62, 0.0)
        val box = AxisAlignedBB(1.0, 0.0, -0.3, 1.6, 1.8, 0.3)
        val span = YawSpan.range(origin, box)
        assertTrue(span[0].isFinite() && span[1].isFinite())
        assertTrue(span[1] >= span[0])
    }

    @Test
    fun `mouse trajectory finishes on the requested distance`() {
        val limits = BrakeLimits()
        val steps = simulateTrajectory(MouseTrajectory(40.0, 0.0, 0.0, 4.0, 4.0, 4.0), limits)
        assertTrue(steps.isNotEmpty())
        assertEquals(40.0, steps.last().position, 1e-6)
    }

    @Test
    fun `weighted samples follow the heavier angle`() {
        val mean = weightedSamples(listOf(0.0 to 1.0, 10.0 to 3.0), false)
        assertEquals(7.5, mean, 1e-6)
    }

    @Test
    fun `largest filled rectangle uses the occupied cells`() {
        val row = listOf(Vec2(0.0, 0.0), null, Vec2(0.4, 0.2))
        val found = largestCell(listOf(row))
        assertTrue(found != null)
    }
}
