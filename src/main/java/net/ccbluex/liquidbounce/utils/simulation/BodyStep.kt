/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions")

package net.ccbluex.liquidbounce.utils.simulation

import net.minecraft.block.BlockFence
import net.minecraft.block.BlockFenceGate
import net.minecraft.block.BlockSlime
import net.minecraft.block.BlockWall
import net.minecraft.block.material.Material
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.BlockPos
import net.minecraft.util.MathHelper
import kotlin.math.abs

fun stepEntity(entity: EntityLivingBase, pose: LivingPose, wish: FloatArray, drive: DoubleArray?): LivingPose {
    if (entity.worldObj == null) return integrateAir(copyPose(pose), entity.rotationYawHead, wish[0], wish[1], usingItem(entity))
    applyWish(entity, pose, wish, drive)
    val hit = resolveHit(entity, pose)
    settle(entity, pose, hit)
    return pose
}

private fun applyWish(entity: EntityLivingBase, pose: LivingPose, wish: FloatArray, drive: DoubleArray?) {
    var moveStrafe = wish[0]
    var moveForward = wish[1]
    if (drive != null) {
        pose.mx = drive[0]
        pose.mz = drive[1]
    }
    if (usingItem(entity)) {
        moveStrafe *= 0.2f
        moveForward *= 0.2f
    }
    zeroTiny(pose)
    moveStrafe *= 0.98f
    moveForward *= 0.98f
    val slip = groundSlip(entity, pose.x, pose.y, pose.z, pose.onGround)
    val factor = 0.16277136f / (slip * slip * slip)
    val speed = if (pose.onGround) entity.aiMoveSpeed * factor else entity.jumpMovementFactor
    addWish(pose, entity.rotationYawHead, moveStrafe, moveForward, speed)
}

private fun resolveHit(entity: EntityLivingBase, pose: LivingPose): MoveHit {
    val half = entity.width / 2.0
    val box = AxisAlignedBB(pose.x - half, pose.y, pose.z - half, pose.x + half, pose.y + entity.height, pose.z + half)
    val slowed = slowOnEdge(entity, box, pose.mx, pose.mz, pose.onGround && entity.isSneaking)
    var hit = collide(entity, box, slowed[0], pose.my, slowed[1])
    val landed = pose.onGround || pose.my != hit.y && pose.my < 0.0
    val clipped = slowed[0] != hit.x || slowed[1] != hit.z
    if (entity.stepHeight > 0f && landed && clipped) hit = climb(entity, box, slowed[0], slowed[1], hit)
    return hit
}

private fun settle(entity: EntityLivingBase, pose: LivingPose, hit: MoveHit) {
    val wishedX = pose.mx
    val wishedZ = pose.mz
    val box = hit.box
    pose.x = (box.minX + box.maxX) / 2.0
    pose.y = box.minY
    pose.z = (box.minZ + box.maxZ) / 2.0
    pose.collidedHorizontal = wishedX != hit.x || wishedZ != hit.z
    val collidedVertical = pose.my != hit.y
    pose.onGround = collidedVertical && pose.my < 0.0
    if (wishedX != hit.x) pose.mx = 0.0
    if (wishedZ != hit.z) pose.mz = 0.0
    pose.my = verticalAfterBlock(entity, pose, collidedVertical)
    if (chunkMissing(entity, pose.x, pose.z)) {
        pose.my = if (pose.y > 0.0) -0.1 else 0.0
        return
    }
    val damped = dampMotion(pose.mx, pose.my, pose.mz, pose.onGround, slipperinessAt(entity, pose.x, pose.y, pose.z))
    pose.mx = damped[0]
    pose.my = damped[1]
    pose.mz = damped[2]
}

fun collide(entity: EntityLivingBase, box: AxisAlignedBB, mx: Double, my: Double, mz: Double): MoveHit {
    val world = entity.worldObj ?: return MoveHit(box.offset(mx, my, mz), mx, my, mz)
    val boxes = world.getCollidingBoundingBoxes(entity, box.addCoord(mx, my, mz))
    var y = my
    for (other in boxes) y = other.calculateYOffset(box, y)
    var moved = box.offset(0.0, y, 0.0)
    var x = mx
    for (other in boxes) x = other.calculateXOffset(moved, x)
    moved = moved.offset(x, 0.0, 0.0)
    var z = mz
    for (other in boxes) z = other.calculateZOffset(moved, z)
    moved = moved.offset(0.0, 0.0, z)
    return MoveHit(moved, x, y, z)
}

private fun climb(entity: EntityLivingBase, start: AxisAlignedBB, mx: Double, mz: Double, blocked: MoveHit): MoveHit {
    val step = entity.stepHeight.toDouble()
    val raised = collide(entity, start, mx, step, mz)
    val flat = collide(entity, start, mx, 0.0, mz)
    val raisedTravel = raised.x * raised.x + raised.z * raised.z
    val flatTravel = flat.x * flat.x + flat.z * flat.z
    val chosen = if (raisedTravel > flatTravel) raised else flat
    val dropped = collide(entity, chosen.box, 0.0, -step, 0.0)
    val climbedTravel = dropped.x * dropped.x + chosen.x * chosen.x + chosen.z * chosen.z
    val blockedTravel = blocked.x * blocked.x + blocked.z * blocked.z
    if (blockedTravel >= chosen.x * chosen.x + chosen.z * chosen.z) return blocked
    return MoveHit(dropped.box, chosen.x, dropped.y, chosen.z).takeIf { climbedTravel >= 0.0 } ?: blocked
}

private fun slowOnEdge(entity: EntityLivingBase, box: AxisAlignedBB, mx: Double, mz: Double, active: Boolean): DoubleArray {
    if (!active) return doubleArrayOf(mx, mz)
    val world = entity.worldObj ?: return doubleArrayOf(mx, mz)
    var x = mx
    var z = mz
    val step = 0.05
    while (x != 0.0 && world.getCollidingBoundingBoxes(entity, box.offset(x, -1.0, 0.0)).isEmpty()) x = shrink(x, step)
    while (z != 0.0 && world.getCollidingBoundingBoxes(entity, box.offset(0.0, -1.0, z)).isEmpty()) z = shrink(z, step)
    while (x != 0.0 && z != 0.0 && world.getCollidingBoundingBoxes(entity, box.offset(x, -1.0, z)).isEmpty()) {
        x = shrink(x, step)
        z = shrink(z, step)
    }
    return doubleArrayOf(x, z)
}

private fun shrink(value: Double, step: Double): Double {
    if (value < step && value >= -step) return 0.0
    return if (value > 0.0) value - step else value + step
}

private fun zeroTiny(pose: LivingPose) {
    if (abs(pose.mx) < MOTION_EPSILON) pose.mx = 0.0
    if (abs(pose.my) < MOTION_EPSILON) pose.my = 0.0
    if (abs(pose.mz) < MOTION_EPSILON) pose.mz = 0.0
}

private fun groundSlip(entity: EntityLivingBase, x: Double, y: Double, z: Double, onGround: Boolean): Float {
    if (!onGround) return AIR_FRICTION_VALUE
    return slipperinessAt(entity, x, y, z) * AIR_FRICTION_VALUE
}

private fun slipperinessAt(entity: EntityLivingBase, x: Double, y: Double, z: Double): Float {
    val world = entity.worldObj ?: return 0.6f
    val pos = BlockPos(MathHelper.floor_double(x), MathHelper.floor_double(y) - 1, MathHelper.floor_double(z))
    return world.getBlockState(pos).block.slipperiness
}

private fun verticalAfterBlock(entity: EntityLivingBase, pose: LivingPose, collided: Boolean): Double {
    if (!collided) return pose.my
    val world = entity.worldObj ?: return 0.0
    val pos = supportBlock(world, pose.x, pose.y, pose.z)
    val block = world.getBlockState(pos).block
    if (block is BlockSlime && !entity.isSneaking && pose.my < 0.0) return -pose.my
    return 0.0
}

private fun supportBlock(world: net.minecraft.world.World, x: Double, y: Double, z: Double): BlockPos {
    var pos = BlockPos(MathHelper.floor_double(x), MathHelper.floor_double(y - 0.20000000298023224), MathHelper.floor_double(z))
    if (world.getBlockState(pos).block.material == Material.air) {
        val below = world.getBlockState(pos.down()).block
        val fence = below is BlockFence || below is BlockWall || below is BlockFenceGate
        if (fence) pos = pos.down()
    }
    return pos
}

private fun chunkMissing(entity: EntityLivingBase, x: Double, z: Double): Boolean {
    val world = entity.worldObj ?: return false
    if (!world.isRemote) return false
    val pos = BlockPos(x.toInt(), 0, z.toInt())
    val loaded = world.isBlockLoaded(pos) && world.getChunkFromBlockCoords(pos).isLoaded
    return !loaded
}

private const val AIR_FRICTION_VALUE = 0.91f
