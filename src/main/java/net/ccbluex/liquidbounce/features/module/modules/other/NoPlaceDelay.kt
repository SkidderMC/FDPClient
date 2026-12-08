/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.util.EnumFacing

object NoPlaceDelay : Module("NoPlaceDelay", Category.OTHER, Category.SubCategory.MISCELLANEOUS) {

    const val PLACEMENT_DELAY = 0

    private val up by boolean("Up", false)
    private val down by boolean("Down", true)
    private val north by boolean("North", true)
    private val south by boolean("South", true)
    private val west by boolean("West", true)
    private val east by boolean("East", true)

    fun isFacingEnabled(facing: EnumFacing): Boolean = when (facing) {
        EnumFacing.UP -> up
        EnumFacing.DOWN -> down
        EnumFacing.NORTH -> north
        EnumFacing.SOUTH -> south
        EnumFacing.WEST -> west
        EnumFacing.EAST -> east
    }

}