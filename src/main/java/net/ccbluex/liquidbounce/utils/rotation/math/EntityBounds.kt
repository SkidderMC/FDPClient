/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.math

import net.minecraft.entity.Entity
import net.minecraft.util.AxisAlignedBB
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.min

object EntityBounds {
    fun boxAt(entity: Entity, position: Vec3, includeBorder: Boolean): AxisAlignedBB {
        val border = if (includeBorder) entity.collisionBorderSize else 0f
        return requireNotNull(sizedBox(position, border, entity.width, entity.height))
    }

    fun currentBox(entity: Entity, includeBorder: Boolean): AxisAlignedBB {
        val partial = entity.let { interpolated(it, 1f) }
        return boxAt(entity, partial, includeBorder)
    }

    fun playerBox(position: Vec3, includeBorder: Boolean) =
        sizedBox(position, if (includeBorder) 0.1f else 0f, 0.6f, 1.8f)

    fun sizedBox(position: Vec3?, border: Float, width: Float, height: Float): AxisAlignedBB? {
        position ?: return null
        val half = width / 2f
        return AxisAlignedBB(
            position.xCoord - half - border,
            position.yCoord - border,
            position.zCoord - half - border,
            position.xCoord + half + border,
            position.yCoord + height + border,
            position.zCoord + half + border,
        )
    }

    fun interpolated(entity: Entity, partial: Float): Vec3 {
        val tick = partial.toDouble()
        return Vec3(
            entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * tick,
            entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * tick,
            entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * tick,
        )
    }

    fun shortest(first: Double, second: Double): Double {
        val delta = abs(first - second) % 360.0
        return min(delta, 360.0 - delta)
    }

    fun signedDelta(from: Double, to: Double): Double {
        val distance = YawSpan.shortest(from, to)
        val plus = MathHelper.wrapAngleTo180_double(from + distance)
        val minus = MathHelper.wrapAngleTo180_double(from - distance)
        val sign = if (YawSpan.shortest(plus, to) > YawSpan.shortest(minus, to)) -1.0 else 1.0
        return distance * sign
    }

    fun wrap180(angle: Double): Double {
        var wrapped = angle % 360.0
        if (wrapped >= 180.0) wrapped -= 360.0
        if (wrapped < -180.0) wrapped += 360.0
        return wrapped
    }
}
