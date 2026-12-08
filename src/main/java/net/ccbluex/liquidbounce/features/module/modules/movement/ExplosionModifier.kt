/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.network.play.server.S27PacketExplosion

object ExplosionModifier : Module("ExplosionModifier", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val xzMultiplierExplosion by float("XZMultiplierExplosion", 1f, 0f..10f)
    private val yMultiplierExplosion by float("YMultiplierExplosion", 1f, 0f..10f)
    private val modifyVelocityAfterExplosion by boolean("ModifyVelocityAfterExplosion", true)
    private val xzMultiplierVelocity by float("XZMultiplierVelocity", 1f, 0f..10f) { modifyVelocityAfterExplosion }
    private val yMultiplierVelocity by float("YMultiplierVelocity", 1f, 0f..10f) { modifyVelocityAfterExplosion }

    private val recentExplosionTimer = MSTimer()

    val onPacket = handler<PacketEvent> {
        if (it.eventType != EventState.RECEIVE) return@handler
        when (val packet = it.packet) {
            is S27PacketExplosion -> {
                val player = mc.thePlayer ?: return@handler
                if (player.getDistance(packet.x, packet.y, packet.z) < 5.0) {
                    recentExplosionTimer.reset()
                }
                packet.field_149152_f *= xzMultiplierExplosion
                packet.field_149153_g *= yMultiplierExplosion
                packet.field_149159_h *= xzMultiplierExplosion
            }
            is S12PacketEntityVelocity -> {
                if (!modifyVelocityAfterExplosion || !recentExplosionTimer.hasTimePassed(200)) return@handler
                val player = mc.thePlayer ?: return@handler
                if (packet.entityID != player.entityId) return@handler
                packet.motionX = (packet.motionX * xzMultiplierVelocity).toInt()
                packet.motionY = (packet.motionY * yMultiplierVelocity).toInt()
                packet.motionZ = (packet.motionZ * xzMultiplierVelocity).toInt()
            }
        }
    }
}