/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.direction
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import kotlin.math.cos
import kotlin.math.sin

object OldGomme : FlyMode("OldGomme") {
    private var boostActive = false

    override fun onEnable() = reset()

    override fun onDisable() = reset()

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (!boostActive) return
        val speed = Flight.oldGommeBoost.toDouble()
        player.motionX = -sin(direction) * speed
        player.motionY = Flight.oldGommeHeight.toDouble()
        player.motionZ = cos(direction) * speed
    }

    override fun onPacket(event: PacketEvent) {
        val player = mc.thePlayer ?: return
        if (event.packet is S08PacketPlayerPosLook && player.isRiding) {
            boostActive = true
            mc.timer.timerSpeed = 0.2f
        }
    }

    private fun reset() {
        boostActive = false
        mc.timer.timerSpeed = 1f
    }
}
