/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.util.MathHelper
import kotlin.math.abs

const val MOTION_EPSILON = 0.005
private const val GRAVITY = 0.08
private const val VERTICAL_DRAG = 0.9800000190734863
private const val AIR_FRICTION = 0.91f

class MoveHit(val box: net.minecraft.util.AxisAlignedBB, val x: Double, val y: Double, val z: Double)

class LivingPose {
    var x = 0.0
    var y = 0.0
    var z = 0.0
    var mx = 0.0
    var my = 0.0
    var mz = 0.0
    var onGround = false
    var collidedHorizontal = false
}

fun dampMotion(mx: Double, my: Double, mz: Double, onGround: Boolean, slipperiness: Float): DoubleArray {
    val friction = if (onGround) slipperiness * AIR_FRICTION else AIR_FRICTION
    return doubleArrayOf(mx * friction, (my - GRAVITY) * VERTICAL_DRAG, mz * friction)
}

fun airTicks(pose: LivingPose, yaw: Float, strafe: Float, forward: Float, ticks: Int): List<LivingPose> {
    var current = copyPose(pose)
    val leading = dampMotion(current.mx, current.my, current.mz, current.onGround, 0.6f)
    current.mx = leading[0]
    current.my = leading[1]
    current.mz = leading[2]
    val path = ArrayList<LivingPose>(ticks)
    repeat(ticks.coerceAtLeast(0)) {
        current = integrateAir(current, yaw, strafe, forward, false)
        path.add(copyPose(current))
    }
    return path
}

fun integrateAir(pose: LivingPose, yaw: Float, strafe: Float, forward: Float, usingItem: Boolean): LivingPose {
    var moveStrafe = strafe
    var moveForward = forward
    if (usingItem) {
        moveStrafe *= 0.2f
        moveForward *= 0.2f
    }
    if (abs(pose.mx) < MOTION_EPSILON) pose.mx = 0.0
    if (abs(pose.my) < MOTION_EPSILON) pose.my = 0.0
    if (abs(pose.mz) < MOTION_EPSILON) pose.mz = 0.0
    moveStrafe *= 0.98f
    moveForward *= 0.98f
    val attribute = if (pose.onGround) 0.16277136f / (0.6f * 0.6f * 0.6f) else 1f
    val speed = if (pose.onGround) 0.1f * attribute else 0.02f
    addWish(pose, yaw, moveStrafe, moveForward, speed)
    pose.x += pose.mx
    pose.y += pose.my
    pose.z += pose.mz
    val damped = dampMotion(pose.mx, pose.my, pose.mz, pose.onGround, 0.6f)
    pose.mx = damped[0]
    pose.my = damped[1]
    pose.mz = damped[2]
    return pose
}

fun addWish(pose: LivingPose, yaw: Float, strafe: Float, forward: Float, speed: Float) {
    var scale = strafe * strafe + forward * forward
    if (scale < 1.0E-4f) return
    scale = MathHelper.sqrt_float(scale)
    if (scale < 1f) scale = 1f
    val factor = speed / scale
    val yawSin = MathHelper.sin(yaw * 3.1415927f / 180f)
    val yawCos = MathHelper.cos(yaw * 3.1415927f / 180f)
    pose.mx += (strafe * factor * yawCos - forward * factor * yawSin).toDouble()
    pose.mz += (forward * factor * yawCos + strafe * factor * yawSin).toDouble()
}

fun usingItem(entity: EntityLivingBase) = entity is EntityPlayer && entity.isUsingItem && !entity.isRiding

fun copyPose(pose: LivingPose): LivingPose {
    val copy = LivingPose()
    copy.x = pose.x
    copy.y = pose.y
    copy.z = pose.z
    copy.mx = pose.mx
    copy.my = pose.my
    copy.mz = pose.mz
    copy.onGround = pose.onGround
    copy.collidedHorizontal = pose.collidedHorizontal
    return copy
}
