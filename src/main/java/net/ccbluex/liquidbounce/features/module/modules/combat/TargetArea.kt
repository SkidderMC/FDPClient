/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.entity.Entity

object TargetArea : Module("TargetArea", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT, gameDetecting = false) {

    private val xRange by floatRange("X", -1000f..1000f, -1000f..1000f)
        .describe("Horizontal X bounds for valid targets.")
    private val yRange by floatRange("Y", 0f..255f, 0f..255f)
        .describe("Vertical Y bounds for valid targets.")
    private val zRange by floatRange("Z", -1000f..1000f, -1000f..1000f)
        .describe("Horizontal Z bounds for valid targets.")
    private val reverse by boolean("Reverse", false)
        .describe("Invert the area so only entities outside it are valid.")

    init {
        group("Area", "X", "Y", "Z", "Reverse")
    }

    fun isEntityInArea(entity: Entity): Boolean {
        val inside = entity.posX.toFloat() in xRange &&
            entity.posY.toFloat() in yRange &&
            entity.posZ.toFloat() in zRange
        return inside != reverse
    }
}
