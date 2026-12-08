/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.other

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.motion.MotionModifierEngine
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode

object MotionModifierSpeedSettings : Configurable("MotionModifierSpeed") {
    val engine = MotionModifierEngine(this)

    init {
        engine.initRuleSettings()
    }
}

object MotionModifierSpeed : SpeedMode("MotionModifier") {

    override fun onEnable() {
        MotionModifierSpeedSettings.engine.onEnable()
    }

    override fun onDisable() {
        MotionModifierSpeedSettings.engine.onDisable()
    }

    fun onPreUpdate(event: PlayerTickEvent) {
        if (Speed.mode.get() != modeName) return
        MotionModifierSpeedSettings.engine.onPreUpdate()
        MotionModifierSpeedSettings.engine.onPlayerTickPre(event)
    }

    fun onPostUpdate() {
        if (Speed.mode.get() != modeName) return
        MotionModifierSpeedSettings.engine.onPostUpdate()
    }

    override fun onMove(event: MoveEvent) {
        if (Speed.mode.get() != modeName) return
        MotionModifierSpeedSettings.engine.onMoveEntity(event)
    }

    fun onMovementInput(event: MovementInputEvent) {
        if (Speed.mode.get() != modeName) return
        MotionModifierSpeedSettings.engine.onMoveInput(event)
    }

    override fun onPacket(event: PacketEvent) {
        if (Speed.mode.get() != modeName) return
        MotionModifierSpeedSettings.engine.onSendPacket(event)
    }

}