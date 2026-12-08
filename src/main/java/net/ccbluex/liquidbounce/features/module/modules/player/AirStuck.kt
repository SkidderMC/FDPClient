/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.config.RefreshableRangeValue
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.GameLoopEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.client.C03PacketPlayer.C05PacketPlayerLook
import net.minecraft.network.play.server.S08PacketPlayerPosLook

object AirStuck : Module("AirStuck", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val mode by choices(
        "Mode",
        arrayOf("NewNoRotate", "NoRotate", "CanRotate", "Intave", "Dead"),
        "NewNoRotate",
    )
    private val motionStopLegacy by boolean("MotionStopLegacy", false)
    private val sneak by boolean("Sneak", true) { motionStopLegacy }
    private val delayIncomingPackets by boolean("DelayIncomingPackets", true)
    private val onlyInAir by boolean("OnlyInAir", true) { mode != "Intave" }
    private val intervals by boolean("Intervals", true) { mode != "Intave" }
    private val intervalRange = refreshableRange("Interval", 15f..20f, 1f..100f) { intervals }
    private val intervalBreakRange = refreshableRange("IntervalBreakDuration", 1f..1f, 1f..10f) { intervals }

    private val timingGroup = Configurable("Timing")

    private var tickCounter = 0
    private var shouldMarkDead = false

    init {
        moveValues(timingGroup, "Interval", "IntervalBreakDuration")
        addValue(timingGroup)
        group("General", "Mode", "MotionStopLegacy", "Sneak", "DelayIncomingPackets", "OnlyInAir", "Intervals")
    }

  override fun onEnable() {
        shouldMarkDead = true
        tickCounter = 0
        intervalRange.refresh()
        intervalBreakRange.refresh()
    }

  override fun onDisable() {
        if (mode == "Dead" && !shouldMarkDead) {
            mc.thePlayer?.isDead = false
        }
        mc.skipRenderWorld = false
    }

  override val tag
        get() = mode

    val onTick = handler<GameTickEvent> {
        tickCounter++
    }

    val onPrePlayerTick = handler<PlayerTickEvent> { event ->
        if (event.state != EventState.PRE) return@handler
        if (!shouldFreeze()) return@handler
        if (mode != "NewNoRotate") return@handler
        event.cancelEvent()
    }

    val onPostPlayerTick = handler<PlayerTickEvent> { event ->
        if (event.state != EventState.POST) return@handler
        if (!shouldFreeze()) return@handler
        if (mode == "Dead" && shouldMarkDead) {
            mc.thePlayer?.isDead = true
            shouldMarkDead = false
        }

        if (!motionStopLegacy) {
            event.cancelEvent()
        } else {
            val player = mc.thePlayer ?: return@handler
            player.motionY = 0.0
            player.motionX = 0.0
            player.motionZ = 0.0
        }
    }

    val onMove = handler<MoveEvent> { event ->
        if (motionStopLegacy && shouldFreeze()) {
            event.x = 0.0
            event.y = 0.0
            event.z = 0.0
        }
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        if (sneak && motionStopLegacy && shouldFreeze()) {
            event.originalInput.sneak = true
        }
    }

    val onGameLoop = handler<GameLoopEvent> {
        if (shouldFreeze() && delayIncomingPackets) {
            mc.skipRenderWorld = true
        }
    }

    val onSendPacket = handler<PacketEvent> { event ->
        if (event.eventType != EventState.SEND || !shouldFreeze()) return@handler
        val packet = event.packet
        if (packet !is C03PacketPlayer) return@handler

        when (mode) {
            "NoRotate" -> event.cancelEvent()
            "CanRotate" -> if (packet !is C05PacketPlayerLook) event.cancelEvent()
        }
    }

    val onReceivePacket = handler<PacketEvent> { event ->
        if (event.eventType != EventState.RECEIVE || mode != "Intave") return@handler
        if (event.packet is S08PacketPlayerPosLook) {
            event.cancelEvent()
        }
    }

    private fun shouldFreeze(): Boolean {
        val player = mc.thePlayer ?: run {
            state = false
            return false
        }

        var active = !player.onGround || !onlyInAir
        if (!active || !intervals) return active

        val untilBreak = intervalRange.sample.toInt() + intervalBreakRange.sample.toInt()
        if (tickCounter >= intervalRange.sample.toInt() && tickCounter < untilBreak) {
            active = false
        } else if (tickCounter >= untilBreak) {
            intervalRange.refresh()
            intervalBreakRange.refresh()
            tickCounter = 0
        }
        return active
    }
}