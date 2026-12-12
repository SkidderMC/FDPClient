/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.simulation

import net.minecraft.block.BlockLiquid
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.init.Items
import net.minecraft.item.ItemBow
import net.minecraft.item.ItemPotion
import net.minecraft.item.ItemStack
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.util.MovingObjectPosition
import net.minecraft.util.Vec3
import kotlin.math.abs

enum class ThrownKind { BOTTLE, SPLASH, OTHER }

fun bowPower(usedTicks: Int): Float {
    var charge = usedTicks / 20f
    charge = (charge * charge + charge * 2f) / 3f
    if (charge < 0.1f) return 0f
    if (charge > 1f) charge = 1f
    return charge * 2f * 1.5f
}

fun thrownGravity(kind: ThrownKind) = when (kind) {
    ThrownKind.BOTTLE -> 0.07f
    ThrownKind.SPLASH -> 0.05f
    ThrownKind.OTHER -> 0.03f
}

fun coastArrow(mx: Double, my: Double, mz: Double, inWater: Boolean): DoubleArray {
    val drag = if (inWater) 0.6 else 0.99
    return doubleArrayOf(mx * drag, my * drag - 0.05, mz * drag)
}

class ShotPath {
    var x = 0.0
    var y = 0.0
    var z = 0.0
    var mx = 0.0
    var my = 0.0
    var mz = 0.0
    var width = 0.25
    var height = 0.25
    var inWater = false
    var inGround = false
    var hit: MovingObjectPosition? = null
    private var shooter: EntityLivingBase? = null
    private var gravity = 0.03
    private var arrow = false

    fun aim(shooter: EntityLivingBase, stack: ItemStack?, yaw: Float, pitch: Float) {
        this.shooter = shooter
        val item = stack?.item
        arrow = item is ItemBow
        if (arrow) {
            width = 0.5
            height = 0.5
        }
        gravity = thrownGravity(kindOf(stack)).toDouble()
        x = shooter.posX
        y = shooter.posY + shooter.eyeHeight
        z = shooter.posZ
        x += MathHelper.cos(yaw / 180f * 3.1415927f) * 0.16 * -1.0
        y -= 0.10000000149011612
        z += MathHelper.sin(yaw / 180f * 3.1415927f) * 0.16 * -1.0
        val speedScale = if (arrow) 1f else 0.4f
        val offset = if (kindOf(stack) == ThrownKind.OTHER) 0f else -20f
        mx = (-MathHelper.sin(yaw / 180f * 3.1415927f) * MathHelper.cos(pitch / 180f * 3.1415927f) * speedScale).toDouble()
        my = (-MathHelper.sin((pitch + offset) / 180f * 3.1415927f) * speedScale).toDouble()
        mz = (MathHelper.cos(yaw / 180f * 3.1415927f) * MathHelper.cos(pitch / 180f * 3.1415927f) * speedScale).toDouble()
        val power = launchPower(stack, shooter)
        headToward(mx, my, mz, power)
    }

    fun points(ticks: Int): ArrayList<Vec3> {
        val path = ArrayList<Vec3>()
        repeat(ticks.coerceAtLeast(0)) {
            if (inGround || y < 0.0) return path
            if (advance(null)) return path
            path.add(Vec3(x, y, z))
        }
        return path
    }

    fun hits(target: Entity, box: AxisAlignedBB, ticks: Int): Boolean {
        repeat(ticks.coerceAtLeast(0)) {
            if (my < 0.0 && y < box.minY) return false
            val start = Vec3(x, y, z)
            val end = Vec3(x + mx, y + my, z + mz)
            val hitBox = box.expand(0.3, 0.3, 0.3).calculateIntercept(start, end)
            if (hitBox != null && target != shooter) return true
            if (advance(end)) return hit?.entityHit == target
        }
        return false
    }

    private fun advance(end: Vec3?): Boolean {
        val world = shooter?.worldObj
        val next = end ?: Vec3(x + mx, y + my, z + mz)
        val start = Vec3(x, y, z)
        if (world != null) {
            val blockHit = world.rayTraceBlocks(start, next, false, true, false)
            if (blockHit != null && blockHit.blockPos != null) {
                val block = world.getBlockState(blockHit.blockPos).block
                if (block !is BlockLiquid) {
                    hit = blockHit
                    inGround = true
                    return true
                }
            }
            inWater = world.getBlockState(net.minecraft.util.BlockPos(x, y, z)).block.material == net.minecraft.block.material.Material.water
        }
        x += mx
        y += my
        z += mz
        val dragged = if (arrow) coastArrow(mx, my, mz, inWater) else coastThrown(inWater)
        mx = dragged[0]
        my = dragged[1]
        mz = dragged[2]
        return false
    }

    private fun coastThrown(water: Boolean): DoubleArray {
        val drag = if (water) 0.8 else 0.99
        return doubleArrayOf(mx * drag, my * drag - gravity, mz * drag)
    }

    private fun headToward(dx: Double, dy: Double, dz: Double, power: Float) {
        val length = MathHelper.sqrt_double(dx * dx + dy * dy + dz * dz).toDouble()
        if (length == 0.0 || power == 0f) return
        mx = dx / length * power
        my = dy / length * power
        mz = dz / length * power
    }
}

fun launchPower(stack: ItemStack?, shooter: EntityLivingBase): Float {
    val item = stack?.item ?: return 1.5f
    if (item == Items.experience_bottle) return 0.7f
    if (item == Items.potionitem && ItemPotion.isSplash(stack.metadata)) return 0.5f
    if (item is ItemBow) {
        val used = if (shooter is net.minecraft.entity.player.EntityPlayer && shooter.itemInUseCount > 0) {
            item.getMaxItemUseDuration(stack) - shooter.itemInUseCount
        } else {
            20
        }
        return bowPower(used)
    }
    return 1.5f
}

fun kindOf(stack: ItemStack?): ThrownKind {
    val item = stack?.item ?: return ThrownKind.OTHER
    if (item == Items.experience_bottle) return ThrownKind.BOTTLE
    if (item == Items.potionitem && ItemPotion.isSplash(stack.metadata)) return ThrownKind.SPLASH
    return ThrownKind.OTHER
}

fun vectorLength(x: Double, y: Double, z: Double) = MathHelper.sqrt_double(x * x + y * y + z * z).toDouble().let { if (abs(it) < 0.0) 0.0 else it }
