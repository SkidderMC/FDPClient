/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.movement.motion.MotionModifierEngine

object MotionModifier : Module("MotionModifier", Category.MOVEMENT, Category.SubCategory.MOVEMENT_MAIN) {

    private val engine = MotionModifierEngine(this)

    init {
        engine.initRuleSettings()
    }

  override fun onEnable() {
        engine.onEnable()
    }

  override fun onDisable() {
        engine.onDisable()
    }

    val onPreUpdate = handler<PlayerTickEvent> { event ->
        if (event.state != EventState.PRE) return@handler
        engine.onPreUpdate()
        engine.onPlayerTickPre(event)
    }

    val onPostUpdate = handler<UpdateEvent> {
        engine.onPostUpdate()
    }

    val onMove = handler<MoveEvent> { event ->
        engine.onMoveEntity(event)
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        engine.onMoveInput(event)
    }

    val onPacket = handler<PacketEvent> { event ->
        engine.onSendPacket(event)
    }
}