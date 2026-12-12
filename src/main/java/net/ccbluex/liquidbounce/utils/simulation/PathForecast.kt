/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.utils.simulation

import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.cos
import kotlin.math.sin

class MotionSample(val current: Vec3, val previous: Vec3, val older: Vec3, val onGround: Boolean, val sneaking: Boolean, val yawHead: Float)

class TickSnapshot {
    var position: Vec3 = Vec3(0.0, 0.0, 0.0)
    var motion: Vec3 = Vec3(0.0, 0.0, 0.0)
    var yaw = 0f
    var pitch = 0f
    var onGround = false
    var sprinting = false
    var sneaking = false
    var jumping = false
    var ticksExisted = 0
}

object MotionLog {
    private val tracks = HashMap<Int, ArrayList<Vec3>>()

    fun remember(entity: EntityLivingBase) {
        val track = tracks.getOrPut(entity.entityId) { ArrayList() }
        track.add(Vec3(entity.posX, entity.posY, entity.posZ))
        while (track.size > 40) track.removeAt(0)
    }

    fun sample(entity: EntityLivingBase): MotionSample {
        val track = tracks[entity.entityId]
        val current = Vec3(entity.posX, entity.posY, entity.posZ)
        val previous = track?.getOrNull(track.lastIndex - 1) ?: Vec3(entity.lastTickPosX, entity.lastTickPosY, entity.lastTickPosZ)
        val older = track?.getOrNull(track.lastIndex - 2) ?: previous
        return MotionSample(current, previous, older, entity.onGround, entity.isSneaking, entity.rotationYawHead)
    }
}

object PathForecast {
    fun tickOf(entity: net.minecraft.client.entity.EntityPlayerSP): TickSnapshot {
        val input = entity.movementInput
        val snapshot = TickSnapshot()
        snapshot.position = Vec3(entity.posX, entity.posY, entity.posZ)
        snapshot.motion = Vec3(entity.motionX, entity.motionY, entity.motionZ)
        snapshot.yaw = entity.rotationYaw
        snapshot.pitch = entity.rotationPitch
        snapshot.onGround = entity.onGround
        snapshot.sprinting = entity.isSprinting
        snapshot.sneaking = input?.sneak == true
        snapshot.jumping = input?.jump == true
        snapshot.ticksExisted = entity.ticksExisted
        return snapshot
    }

    fun positions(entity: EntityLivingBase, ticks: Int): ArrayList<Vec3> {
        MotionLog.remember(entity)
        val input = strafeGuess(entity)
        return simulate(entity, poseOf(entity), input, ticks, null)
    }

    fun fromSample(entity: EntityLivingBase, sample: MotionSample, ticks: Int, velocity: DoubleArray): ArrayList<Vec3> {
        val pose = poseOf(entity)
        pose.x = sample.current.xCoord
        pose.y = sample.current.yCoord
        pose.z = sample.current.zCoord
        pose.mx = sample.current.xCoord - sample.previous.xCoord
        pose.my = velocity[1]
        pose.mz = sample.current.zCoord - sample.previous.zCoord
        pose.onGround = sample.onGround
        val input = strafeGuess(entity)
        return simulate(entity, pose, input, ticks, doubleArrayOf(velocity[0], velocity[2]))
    }

    fun fullState(entity: EntityLivingBase, ticks: Int): DoubleArray {
        val input = strafeGuess(entity)
        var pose = poseOf(entity)
        val leading = dampMotion(pose.mx, pose.my, pose.mz, pose.onGround, 0.6f)
        pose.mx = MathHelper.clamp_double(leading[0], -10.0, 10.0)
        pose.my = MathHelper.clamp_double(leading[1], -10.0, 10.0)
        pose.mz = MathHelper.clamp_double(leading[2], -10.0, 10.0)
        repeat(ticks.coerceAtLeast(0)) { pose = stepEntity(entity, pose, input, null) }
        return doubleArrayOf(pose.x, pose.y, pose.z, entity.prevPosX, entity.prevPosY, entity.prevPosZ, pose.mx, pose.my, pose.mz, if (pose.onGround) 1.0 else 0.0, if (pose.collidedHorizontal) 1.0 else 0.0)
    }

    fun constantHorizontal(entity: EntityLivingBase, ticks: Int): Vec3 {
        val input = strafeGuess(entity)
        val path = simulate(entity, poseOf(entity), input, ticks, doubleArrayOf(entity.motionX, entity.motionZ))
        return path.last()
    }

    fun linearHorizontal(entity: EntityLivingBase, ticks: Int): Vec3 {
        val yaw = Math.toRadians(entity.rotationYaw.toDouble())
        val stepX = -sin(yaw) * 0.15
        val stepZ = cos(yaw) * 0.15
        var x = entity.posX + (entity.posX - entity.lastTickPosX)
        var z = entity.posZ + (entity.posZ - entity.lastTickPosZ)
        repeat(ticks.coerceAtLeast(0)) {
            x += stepX
            z += stepZ
        }
        return Vec3(x, entity.posY, z)
    }

    fun verticalSpeed(samples: List<Vec3>): Double {
        if (samples.size < 2) return 0.0
        val hybrid = HybridPredictor()
        hybrid.initVertical(samples.first(), samples.last(), samples.lastIndex / 20.0)
        var previous = samples.first().yCoord
        for (sample in samples) {
            if (sample.yCoord - previous > 0.8) return 0.0
            previous = sample.yCoord
        }
        var last = 0.0
        var current = 0.0
        for (sample in samples) {
            hybrid.updateMeasurement(sample.yCoord, 0.0)
            last = current
            current = hybrid.predictNext()[0]
        }
        return MathHelper.clamp_double(current - last, -1.0, 1.0)
    }

    fun clamped(path: List<Vec3>, index: Int): Vec3 {
        if (path.isEmpty()) return Vec3(0.0, 0.0, 0.0)
        if (index < 0) return path.first()
        return if (index >= path.size) path.last() else path[index]
    }

    private fun simulate(entity: EntityLivingBase, start: LivingPose, wish: FloatArray, ticks: Int, drive: DoubleArray?): ArrayList<Vec3> {
        val path = ArrayList<Vec3>()
        var pose = copyPose(start)
        if (entity.worldObj != null) {
            val leading = dampMotion(pose.mx, pose.my, pose.mz, pose.onGround, 0.6f)
            pose.mx = leading[0]
            pose.my = leading[1]
            pose.mz = leading[2]
        }
        val count = ticks.coerceAtLeast(1)
        repeat(count) {
            if (absMotion(pose)) {
                path.add(Vec3(pose.x, pose.y, pose.z))
                return path
            }
            pose = stepEntity(entity, pose, wish, drive)
            path.add(Vec3(pose.x, pose.y, pose.z))
        }
        return path
    }

    private fun strafeGuess(entity: EntityLivingBase): FloatArray {
        var best = 1000.0
        var strafe = 0f
        var forward = 0f
        val origin = Vec3(entity.posX, entity.posY, entity.posZ)
        for (side in -1..1) {
            for (ahead in -1..1) {
                val pose = poseOf(entity)
                val stepped = stepEntity(entity, pose, floatArrayOf(side.toFloat(), ahead.toFloat()), null)
                val dx = origin.xCoord - stepped.x
                val dy = origin.yCoord - stepped.y
                val dz = origin.zCoord - stepped.z
                val distance = dx * dx + dy * dy + dz * dz
                if (distance < best) {
                    best = distance
                    strafe = side.toFloat()
                    forward = ahead.toFloat()
                }
                if (distance < 0.01 && side == 0 && ahead == 0) return floatArrayOf(0f, 0f)
            }
        }
        return floatArrayOf(strafe, forward)
    }

    private fun poseOf(entity: EntityLivingBase): LivingPose {
        val pose = LivingPose()
        pose.x = entity.posX
        pose.y = entity.posY
        pose.z = entity.posZ
        pose.mx = MathHelper.clamp_double(entity.motionX, -10.0, 10.0)
        pose.my = MathHelper.clamp_double(entity.motionY, -10.0, 10.0)
        pose.mz = MathHelper.clamp_double(entity.motionZ, -10.0, 10.0)
        pose.onGround = entity.onGround
        pose.collidedHorizontal = entity.isCollidedHorizontally
        return pose
    }

    private fun absMotion(pose: LivingPose) = kotlin.math.abs(pose.mx) > 100.0 || kotlin.math.abs(pose.my) > 100.0 || kotlin.math.abs(pose.mz) > 100.0
}
