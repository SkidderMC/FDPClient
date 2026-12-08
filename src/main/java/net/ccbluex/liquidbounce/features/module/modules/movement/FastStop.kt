/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
object FastStop : Module("FastStop", Category.MOVEMENT, Category.SubCategory.MOVEMENT_MAIN) {

    private val onGroundMode by choices("OnGroundMode", arrayOf("Unlegit", "Legit", "Off"), "Unlegit")
    private val inAirMode by choices("InAirMode", arrayOf("Unlegit", "Legit", "Off"), "Off")
    private val notWhileFlying by boolean("NotWhileFlying", false)

    private var wasMoving = false

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (notWhileFlying && (player.capabilities.isFlying || Flight.handleEvents())) return@handler
        if (player.isInLiquid) return@handler

        val mode = if (player.onGround) onGroundMode else inAirMode
        if (mode == "Off") {
            wasMoving = player.isMoving
            return@handler
        }

        val moving = player.isMoving
        if (wasMoving && !moving) {
            when (mode) {
                "Unlegit" -> {
                    player.motionX = 0.0
                    player.motionZ = 0.0
                }
                "Legit" -> {
                    player.motionX = 0.0
                    player.motionZ = 0.0
                }
            }
        }
        wasMoving = moving
    }
}