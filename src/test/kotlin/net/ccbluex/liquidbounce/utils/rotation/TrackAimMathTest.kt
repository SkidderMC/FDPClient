/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation

import net.ccbluex.liquidbounce.utils.rotation.aim.boxDistance
import net.ccbluex.liquidbounce.utils.rotation.aim.largestCell
import net.ccbluex.liquidbounce.utils.rotation.aim.surfaceBounds
import net.ccbluex.liquidbounce.utils.rotation.aim.weightedSamples
import net.ccbluex.liquidbounce.utils.rotation.curve.BrakeLimits
import net.ccbluex.liquidbounce.utils.rotation.curve.KinematicMouse
import net.ccbluex.liquidbounce.utils.rotation.curve.MouseSimulator
import net.ccbluex.liquidbounce.utils.rotation.curve.MouseTrajectory
import net.ccbluex.liquidbounce.utils.rotation.curve.searchPair
import net.ccbluex.liquidbounce.utils.rotation.curve.simulateTrajectory
import net.ccbluex.liquidbounce.utils.rotation.curve.unwrapAngles
import net.ccbluex.liquidbounce.utils.rotation.math.EntityBounds
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.YawSpan
import net.ccbluex.liquidbounce.utils.rotation.math.SampleWindow
import net.ccbluex.liquidbounce.utils.rotation.math.SimplexField
import net.ccbluex.liquidbounce.utils.rotation.math.AccelSpan
import net.ccbluex.liquidbounce.utils.rotation.math.accelerateAngle
import net.ccbluex.liquidbounce.utils.rotation.math.diskCandidates
import net.ccbluex.liquidbounce.utils.rotation.math.quantizeDelta
import net.ccbluex.liquidbounce.utils.rotation.math.traceBox
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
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

    @Test
    fun `acceleration stays inside the turn limit`() {
        val stepped = accelerateAngle(0f, 40f, 12f, 4f, AccelSpan(1f, 2f, 8f, 0f, false))
        assertTrue(stepped in 0f..12f)
    }

    @Test
    fun `mouse delta quantizes to the sensitivity step`() {
        val stepped = quantizeDelta(0f, 1f, 0.5f)
        assertEquals(0.9f, stepped, 1e-4f)
    }

    @Test
    fun `delta disk keeps the zero offset`() {
        assertEquals(5, diskCandidates(2f, 4).size)
        assertEquals(0f, diskCandidates(2f, 4).first().yawDelta, 0f)
    }

    @Test
    fun `surface grid sees a box straight ahead`() {
        val eyes = Vec3(0.0, 1.0, 0.0)
        val box = AxisAlignedBB(-0.4, 0.0, 2.0, 0.4, 2.0, 2.6)
        val bounds = surfaceBounds(eyes, box, doubleArrayOf(-40.0, 40.0), doubleArrayOf(-40.0, 40.0))
        assertTrue(bounds.tightYaw[0].isFinite() && bounds.tightPitch[1].isFinite())
        assertTrue(boxDistance(eyes, 0.0, 0.0, box) != null)
        assertTrue(traceBox(eyes, 0f, 0f, 6.0, box) != null)
    }

    @Test
    fun `kinematic mouse closes a small gap`() {
        val moved = KinematicMouse().step(0.0, 0.0, 8.0, 0.0, 4.0)
        assertTrue(moved.x > 0.0)
    }

    @Test
    fun `parameter search returns one of the offered speeds`() {
        val found = searchPair(listOf(0.0, 4.0, 8.0), listOf(1.0, 4.0), listOf(0.0))
        assertTrue(found.first == 1.0 || found.first == 4.0)
    }

    @Test
    fun `yaw distance ignores whole turns of winding`() {
        assertEquals(5.0, YawSpan.shortest(725.0, 10.0), 1e-9)
        assertEquals(5.0, EntityBounds.signedDelta(725.0, 10.0), 1e-9)
        assertEquals(-175.0, EntityBounds.signedDelta(725.0, -170.0), 1e-9)
        assertEquals(10.0, EntityBounds.signedDelta(-560.0, 170.0), 1e-9)
    }

    @Test
    fun `signed yaw delta lands on the target for any winding`() {
        var from = -1080.0
        while (from <= 1080.0) {
            var to = -179.0
            while (to <= 179.0) {
                val delta = EntityBounds.signedDelta(from, to)
                assertTrue(abs(delta) <= 180.0)
                assertEquals(0.0, MathHelper.wrapAngleTo180_double(from + delta - to), 1e-6)
                to += 17.0
            }
            from += 7.5
        }
    }

    @Test
    fun `primed mouse takes the short way from a wound yaw`() {
        val mouse = MouseSimulator()
        mouse.setAcceleration(700.0, false)
        val delta = mouse.tick({ EntityBounds.signedDelta(725.0, 10.0) }, { 0.0 }, 0.0, 3) { _, _, _ -> }
        assertEquals(5.0, delta.base.x * 0.15, 1e-6)
    }
}
