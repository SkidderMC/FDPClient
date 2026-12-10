/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import net.minecraft.block.Block
import net.minecraft.block.BlockSlab
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import kotlin.math.atan2
import kotlin.math.sqrt
import kotlin.random.Random

object SolidBlocks {
    var active = false

    fun accepts(block: Block): Boolean {
        if (!active) return true
        if (block is BlockSlab) return false
        return block.blockBoundsMinX == 0.0 && block.blockBoundsMinY == 0.0 && block.blockBoundsMinZ == 0.0 &&
            block.blockBoundsMaxX == 1.0 && block.blockBoundsMaxY == 1.0 && block.blockBoundsMaxZ == 1.0
    }
}

class EyeAim(val x: Double, val y: Double, val z: Double, val yaw: Double, val pitch: Double)

object NoisyBox {
    private var aimX = 0.0
    private var aimY = 0.0
    private var aimZ = 0.0
    private var velocityX = 0.0
    private var velocityY = 0.0
    private var velocityZ = 0.0

    fun delta(eye: EyeAim, box: AxisAlignedBB): DoubleArray {
        var x = aimX + velocityX + (Random.nextDouble() - 0.5) * 0.2
        var y = aimY + velocityY + (Random.nextDouble() - 0.5) * 0.2
        var z = aimZ + velocityZ + (Random.nextDouble() - 0.5) * 0.2
        if (Random.nextDouble() >= 0.1) {
            x = x.coerceIn(box.minX, box.maxX)
            y = y.coerceIn(box.minY, box.maxY)
            z = z.coerceIn(box.minZ, box.maxZ)
        }
        val dx = x - eye.x
        val dy = y - eye.y
        val dz = z - eye.z
        val nextYaw = Math.toDegrees(atan2(dz, dx)) - 90.0
        val nextPitch = -Math.toDegrees(atan2(dy, sqrt(dx * dx + dz * dz)))
        val angles = clampedDelta(eye.yaw, eye.pitch, nextYaw, nextPitch)
        val length = sqrt(angles[0] * angles[0] + angles[1] * angles[1])
        if (length > 60.0) {
            angles[0] *= 60.0 / length
            angles[1] *= 60.0 / length
        }
        velocityX *= 0.9
        velocityY *= 0.9
        velocityZ *= 0.9
        aimX = x
        aimY = y
        aimZ = z
        return angles
    }

    fun clampedDelta(yaw: Double, pitch: Double, targetYaw: Double, targetPitch: Double): DoubleArray {
        var yawDelta = MathHelper.wrapAngleTo180_double(targetYaw - yaw).coerceIn(-30.0, 30.0)
        var pitchDelta = MathHelper.wrapAngleTo180_double(targetPitch - pitch).coerceIn(-30.0, 30.0)
        yawDelta += (Random.nextDouble() - 0.5) * 0.2
        pitchDelta += (Random.nextDouble() - 0.5) * 0.2
        return doubleArrayOf(yawDelta, pitchDelta)
    }
}
