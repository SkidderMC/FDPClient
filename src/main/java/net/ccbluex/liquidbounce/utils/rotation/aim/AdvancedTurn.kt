/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.aim

import net.ccbluex.liquidbounce.utils.rotation.curve.DeltaCandidate
import net.ccbluex.liquidbounce.utils.rotation.math.Vec2
import net.ccbluex.liquidbounce.utils.rotation.math.diskCandidates
import net.ccbluex.liquidbounce.utils.rotation.math.reachesBox
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs

/** Picks a small mouse offset that still meets the target box. */
class AdvancedTurn {
    private val candidates = ArrayList<DeltaCandidate>()

    fun generate(radius: Float, count: Int) {
        candidates.clear()
        candidates.addAll(diskCandidates(radius, count))
    }

    fun capture(): List<DeltaCandidate> = candidates.map { saved ->
        DeltaCandidate(saved.yawDelta, saved.pitchDelta, saved.deviation).also { it.hits = saved.hits }
    }

    fun restore(saved: List<DeltaCandidate>) {
        candidates.clear()
        candidates.addAll(saved)
    }

    fun refine(yaw: Double, pitch: Double, eyes: Vec3, box: AxisAlignedBB): Vec2 {
        if (candidates.isEmpty() || !reachesBox(eyes, yaw, pitch, box)) return Vec2(yaw, pitch)
        var best: DeltaCandidate? = null
        var bestScore = Double.POSITIVE_INFINITY
        for (candidate in candidates) {
            val nextYaw = MathHelper.wrapAngleTo180_double(yaw + candidate.yawDelta)
            val nextPitch = MathHelper.clamp_double(pitch + candidate.pitchDelta, -90.0, 90.0)
            if (!reachesBox(eyes, nextYaw, nextPitch, box)) continue
            val score = candidate.hits + abs(candidate.yawDelta) + abs(candidate.pitchDelta)
            if (score < bestScore) {
                bestScore = score.toDouble()
                best = candidate
            }
        }
        val chosen = best ?: return Vec2(yaw, pitch)
        chosen.hits++
        return Vec2(
            MathHelper.wrapAngleTo180_double(yaw + chosen.yawDelta),
            MathHelper.clamp_double(pitch + chosen.pitchDelta, -90.0, 90.0),
        )
    }
}
