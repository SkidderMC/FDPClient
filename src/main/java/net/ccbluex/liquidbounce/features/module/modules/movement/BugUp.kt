/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.server.S08PacketPlayerPosLook

object BugUp : Module("BugUp", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val mode by choices("Mode", arrayOf("OnGround", "SetPosition"), "OnGround")
    private val fallDistance by float("FallDistance", 3f, 1f..10f)
    private val maxDistance by float("MaxDistance", 8f, 1f..32f)

    private var lastSafeX = 0.0
    private var lastSafeY = 0.0
    private var lastSafeZ = 0.0
    private var saved = false

    override fun onEnable() {
        savePosition()
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (player.onGround) {
            savePosition()
            return@handler
        }

        if (player.fallDistance < fallDistance) return@handler
        val dx = player.posX - lastSafeX
        val dy = player.posY - lastSafeY
        val dz = player.posZ - lastSafeZ
        if (kotlin.math.sqrt(dx * dx + dy * dy + dz * dz) > maxDistance) return@handler

        when (mode) {
            "SetPosition" -> {
                player.setPosition(lastSafeX, lastSafeY, lastSafeZ)
                player.motionX = 0.0
                player.motionY = 0.0
                player.motionZ = 0.0
                player.fallDistance = 0f
            }
            else -> sendPacket(
                C03PacketPlayer.C06PacketPlayerPosLook(lastSafeX, lastSafeY, lastSafeZ, player.rotationYaw, player.rotationPitch, true),
            )
        }
    }

    val onPacket = handler<PacketEvent> {
        if (it.eventType != EventState.RECEIVE) return@handler
        if (it.packet is S08PacketPlayerPosLook) {
            savePosition()
        }
    }

    private fun savePosition() {
        val player = mc.thePlayer ?: return
        lastSafeX = player.posX
        lastSafeY = player.posY
        lastSafeZ = player.posZ
        saved = true
    }
}