/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.utils

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import net.minecraft.util.BlockPos

data class KnockbackSimulationResult(
    val fallsOffEdge: Boolean,
    val endPosition: Vec3,
    val dropScore: Double,
)

object KnockbackTrajectoryUtil : MinecraftInstance {

    fun calculateKnockbackAngleDelta(targetPosition: Vec3, yaw: Float): Float {
        val player = mc.thePlayer ?: return 0f
        val dx = targetPosition.xCoord - player.posX
        val dz = targetPosition.zCoord - player.posZ
        val horizontal = sqrt(dx * dx + dz * dz)
        if (horizontal < 1.0E-4) {
            return 0f
        }

        val defaultAngle = kotlin.math.atan2(-dx, dz)
        val chosenAngle = yaw.toDouble() * Math.PI / 180.0

        val defaultX = dx / horizontal * 0.4 - sin(defaultAngle) * 0.5
        val defaultZ = dz / horizontal * 0.4 + cos(defaultAngle) * 0.5
        val chosenX = dx / horizontal * 0.4 - sin(chosenAngle) * 0.5
        val chosenZ = dz / horizontal * 0.4 + cos(chosenAngle) * 0.5

        val defaultYaw = Math.toDegrees(kotlin.math.atan2(defaultX, defaultZ)).toFloat()
        val chosenYaw = Math.toDegrees(kotlin.math.atan2(chosenX, chosenZ)).toFloat()
        return abs(MathHelper.wrapAngleTo180_float(chosenYaw - defaultYaw))
    }

    fun simulateKnockback(
        entity: EntityLivingBase,
        startPosition: Vec3,
        yaw: Float,
        minFallDownDistance: Int,
    ): KnockbackSimulationResult {
        val player = mc.thePlayer ?: return KnockbackSimulationResult(false, startPosition, 0.0)
        val world = mc.theWorld ?: return KnockbackSimulationResult(false, startPosition, 0.0)

        var dx = startPosition.xCoord - player.posX
        var dz = startPosition.zCoord - player.posZ
        var horizontal = sqrt(dx * dx + dz * dz)
        if (horizontal < 1.0E-4) {
            dx = 0.0
            dz = 1.0
            horizontal = 1.0
        }

        var motionX = entity.motionX / 2.0 + dx / horizontal * 0.4
        var motionY = entity.motionY / 2.0 + 0.4
        var motionZ = entity.motionZ / 2.0 + dz / horizontal * 0.4
        if (motionY > 0.4) {
            motionY = 0.4
        }

        val yawRad = yaw.toDouble() * Math.PI / 180.0
        motionX -= sin(yawRad) * 0.5
        motionY += 0.1
        motionZ += cos(yawRad) * 0.5

        var x = startPosition.xCoord
        var y = startPosition.yCoord
        var z = startPosition.zCoord
        val halfWidth = entity.width / 2.0
        var grounded = false
        var dropScore = 0.0

        repeat(100) {
            x += motionX
            y += motionY
            z += motionZ

            val onGround = hasGroundSupport(world, x, y, z, halfWidth)
            if (motionY < 0.0 && onGround) {
                grounded = true
                motionY = 0.0
            }
            if (grounded) {
                return@repeat
            }

            motionY -= 0.08
            motionY *= 0.98
            motionX *= 0.91
            motionZ *= 0.91
            dropScore += measureDropDepth(world, x, y, z, halfWidth, 24).toDouble()
            if (startPosition.yCoord - y > minFallDownDistance) {
                return@repeat
            }
        }

        val fallsOffEdge = !hasGroundSupport(world, x, y, z, halfWidth)
        return KnockbackSimulationResult(fallsOffEdge, Vec3(x, y, z), dropScore)
    }

    @Suppress("LongParameterList")
    private fun measureDropDepth(
        world: net.minecraft.world.World,
        x: Double,
        y: Double,
        z: Double,
        halfWidth: Double,
        maxDepth: Int,
    ): Int {
        for (i in 0 until maxDepth) {
            if (hasGroundSupport(world, x, y - i, z, halfWidth)) {
                return i
            }
        }
        return maxDepth
    }

    private fun hasGroundSupport(
        world: net.minecraft.world.World,
        x: Double,
        y: Double,
        z: Double,
        halfWidth: Double,
    ): Boolean {
        val minX = kotlin.math.floor(x - halfWidth).toInt()
        val maxX = kotlin.math.floor(x + halfWidth).toInt()
        val minZ = kotlin.math.floor(z - halfWidth).toInt()
        val maxZ = kotlin.math.floor(z + halfWidth).toInt()
        val floorY = kotlin.math.floor(y - 0.05).toInt()

        for (blockX in minX..maxX) {
            for (blockZ in minZ..maxZ) {
                if (!world.isAirBlock(BlockPos(blockX, floorY, blockZ))) {
                    return true
                }
            }
        }
        return false
    }
}
