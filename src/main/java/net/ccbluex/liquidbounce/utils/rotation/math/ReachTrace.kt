/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import net.ccbluex.liquidbounce.utils.rotation.aim.boxDistance
import net.ccbluex.liquidbounce.utils.rotation.aim.lookVector
import net.minecraft.entity.Entity
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MovingObjectPosition
import net.minecraft.util.Vec3

fun traceBox(origin: Vec3, yaw: Float, pitch: Float, reach: Double, box: AxisAlignedBB): Vec3? {
    if (box.isVecInside(origin)) return origin
    val direction = lookVector(yaw.toDouble(), pitch.toDouble())
    val end = origin.addVector(direction.xCoord * reach, direction.yCoord * reach, direction.zCoord * reach)
    return box.calculateIntercept(origin, end)?.hitVec
}

fun traceScene(viewer: Entity, yaw: Float, pitch: Float, reach: Double): MovingObjectPosition? {
    val world = viewer.worldObj ?: return null
    val eyes = viewer.getPositionEyes(1f)
    val direction = lookVector(yaw.toDouble(), pitch.toDouble())
    val end = eyes.addVector(direction.xCoord * reach, direction.yCoord * reach, direction.zCoord * reach)
    val blockHit = acceptedBlock(world.rayTraceBlocks(eyes, end, false, true, false), world)
    val blockDistance = blockHit?.hitVec?.distanceTo(eyes) ?: reach
    val entityHit = nearestEntity(viewer, eyes, direction, blockDistance)
    return entityHit ?: blockHit
}

private fun acceptedBlock(hit: MovingObjectPosition?, world: net.minecraft.world.World): MovingObjectPosition? {
    if (hit?.blockPos == null) return hit
    val block = world.getBlockState(hit.blockPos).block ?: return hit
    return if (SolidBlocks.accepts(block)) hit else null
}

private fun nearestEntity(viewer: Entity, eyes: Vec3, direction: Vec3, reach: Double): MovingObjectPosition? {
    val world = viewer.worldObj ?: return null
    val end = eyes.addVector(direction.xCoord * reach, direction.yCoord * reach, direction.zCoord * reach)
    val search = viewer.entityBoundingBox.addCoord(direction.xCoord * reach, direction.yCoord * reach, direction.zCoord * reach).expand(1.0, 1.0, 1.0)
    var bestDistance = reach
    var best: MovingObjectPosition? = null
    for (entity in world.getEntitiesWithinAABBExcludingEntity(viewer, search)) {
        if (entity == null || entity == viewer || !entity.canBeCollidedWith()) continue
        val border = entity.collisionBorderSize.toDouble()
        val box = entity.entityBoundingBox.expand(border, border, border)
        val inside = box.isVecInside(eyes)
        val hit = box.calculateIntercept(eyes, end)
        val distance = if (inside) 0.0 else hit?.hitVec?.distanceTo(eyes)
        if (distance != null && distance <= bestDistance) {
            bestDistance = distance
            best = if (hit != null) MovingObjectPosition(entity, hit.hitVec) else MovingObjectPosition(entity, eyes)
        }
    }
    return best
}

fun reachesBox(origin: Vec3, yaw: Double, pitch: Double, box: AxisAlignedBB) = boxDistance(origin, yaw, pitch, box) != null
