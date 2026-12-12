/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules

import com.google.gson.Gson
import net.ccbluex.liquidbounce.features.module.modules.movement.MovementRecording
import net.ccbluex.liquidbounce.features.module.modules.movement.RecordedMovementInput
import net.ccbluex.liquidbounce.features.module.modules.visual.BlockMarkerProfile
import net.ccbluex.liquidbounce.features.module.modules.visual.BlockTracePathFinder
import net.ccbluex.liquidbounce.features.module.modules.visual.GlStateSnapshot
import net.ccbluex.liquidbounce.features.module.modules.visual.chunkOffset
import net.minecraft.util.BlockPos
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class VisualPriorityTest {
    @get:Rule val temp = TemporaryFolder()

    @Test fun movementRoundTripChecksEnvironmentAndInput() {
        val blocks = List(27) { it }
        val frame = RecordedMovementInput(1f, -1f, true, false, true, 30f, -15f)
        val saved = MovementRecording(2, 0, blocks, listOf(frame))
        val parsed = Gson().fromJson(Gson().toJson(saved), MovementRecording::class.java)
        assertEquals(saved, parsed)
        assertTrue(parsed.matches(0, blocks))
        assertFalse(parsed.matches(-1, blocks))
        assertFalse(parsed.matches(0, blocks.reversed()))
        assertFalse(parsed.copy(version = 1).matches(0, blocks))
        assertFalse(frame.copy(pitch = Float.NaN).valid())
        assertFalse(frame.copy(strafe = 2f).valid())
    }

    @Test fun markerFilesRemainIndependent() {
        val file = File(temp.root, "world/0/a.json")
        val pos = BlockPos(-210, 62, 15)
        val another = BlockMarkerProfile(File(temp.root, "world/-1/a.json"))
        assertTrue(BlockMarkerProfile(file).toggle(pos))
        val reloaded = BlockMarkerProfile(file).apply { load() }
        another.load()
        assertEquals(listOf(pos), reloaded.positions)
        assertTrue(another.positions.isEmpty())
        assertFalse(reloaded.toggle(pos))
        reloaded.load()
        assertTrue(reloaded.positions.isEmpty())
    }

    @Test fun pathDetoursAroundWallsAndNeverDrawsAPartialResult() {
        val start = BlockPos(0, 64, 0)
        val goal = BlockPos(6, 64, 0)
        val route = BlockTracePathFinder.route(start, goal, 10,
            { it.x != 3 || it.z != 0 }, { it.y == 63 })
        assertEquals(start, route.first())
        assertTrue(route.any { it.z != 0 })
        assertTrue(route.last().distanceSq(goal) <= 2.0)
        assertTrue(BlockTracePathFinder.route(start, goal, 10, { it.x != 3 }, { it.y == 63 }).isEmpty())
        assertTrue(BlockTracePathFinder.route(start, goal, 2, { true }, { true }).isEmpty())
    }

    @Test fun chunkTranslationAndDiffAreBounded() {
        assertEquals(12f, chunkOffset(0, 500, 12f), 0f)
        assertEquals(1.5f, chunkOffset(250, 500, 12f), 0f)
        assertEquals(0f, chunkOffset(1000, 500, 12f), 0f)
        val before = GlStateSnapshot(mapOf("depth" to 1, "texture" to 4))
        assertTrue(before.changes(before).isEmpty())
        assertEquals(listOf("texture 4 -> 2"), before.changes(GlStateSnapshot(mapOf("depth" to 1, "texture" to 2))))
    }
}
