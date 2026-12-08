/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.timerrange

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.features.module.modules.combat.KillAura
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.PacketUtils
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.client.minecraft
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.Packet
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.server.S00PacketKeepAlive
import net.minecraft.network.play.server.S32PacketConfirmTransaction
import java.util.ArrayDeque

@Suppress("TooManyFunctions")
class TimerRangeV2Engine {

    data class Settings(
        val dynamicLagTicks: Boolean,
        val lagTickDiff: Int,
        val lagTicks: Int,
        val timerTicks: Int,
        val maxTargetHurtTime: Int,
        val cooldownMs: Int,
        val correct: Boolean,
        val dynamic: Boolean,
        val onlyOnGround: Boolean,
        val notInLiquid: Boolean,
        val fixMode: String,
        val extreme: Boolean,
        val onlyWhileKillAura: Boolean,
        val preAimRange: Float,
        val debug: Boolean,
    )

    private enum class Stage { IDLE, PRE_STOP, TIMER, POST_LAG }

    private var stage = Stage.IDLE
    private var plannedTimerTicks = 0
    private var preStopCompleted = false
    private var elapsedStageTicks = 0
    private var canTimerTarget = false
    private var delayingIncoming = false
    private var extremeDelayActive = false
    private val cooldownTimer = MSTimer()
    private val incomingQueue = ArrayDeque<Packet<*>>()

    val isFreezing get() = stage == Stage.PRE_STOP || stage == Stage.POST_LAG
    val shouldCorrectRender get() = correctRender
    private var correctRender = false

    fun reset() {
        stage = Stage.IDLE
        plannedTimerTicks = 0
        preStopCompleted = false
        elapsedStageTicks = 0
        canTimerTarget = false
        delayingIncoming = false
        extremeDelayActive = false
        flushIncoming()
        minecraft.skipRenderWorld = false
        cooldownTimer.reset()
    }

    @Suppress("CyclomaticComplexMethod", "LongMethod", "NestedBlockDepth")
    fun onGameTick(settings: Settings) {
        correctRender = settings.correct
        val target = findTarget(settings) ?: run {
            if (stage == Stage.IDLE) canTimerTarget = false
            trackElapsed()
            return
        }

        if (!cooldownTimer.hasTimePassed(settings.cooldownMs.toLong())) {
            trackElapsed()
            return
        }

        val maxTimer = settings.timerTicks.coerceAtLeast(1)
        val minLag = if (settings.dynamicLagTicks) {
            (maxTimer - settings.lagTickDiff).coerceAtLeast(1)
        } else {
            settings.lagTicks.coerceAtLeast(0)
        }

        if (!preStopCompleted) {
            if (stage == Stage.IDLE) {
                canTimerTarget = findPlannedTicks(target, maxTimer, minLag, settings) { ticks, lag ->
                    TimerRangeSimulation.canTimerAdvantage(
                        target,
                        ticks,
                        lag,
                        TimerRangeSimulation.AdvantageConstraints(
                            settings.maxTargetHurtTime,
                            settings.onlyOnGround,
                            settings.notInLiquid,
                        ),
                    )
                }
                if (canTimerTarget) {
                    stage = if (minLag > 0) Stage.PRE_STOP else Stage.TIMER
                    elapsedStageTicks = 0
                    if (settings.debug) chat("TimerRange V2 pre-stop")
                }
            }
        } else if (stage != Stage.TIMER && stage != Stage.POST_LAG) {
            val replanLag = if (settings.dynamicLagTicks) {
                (plannedTimerTicks - settings.lagTickDiff).coerceAtLeast(1)
            } else {
                settings.lagTicks.coerceAtLeast(0)
            }
            if (elapsedStageTicks >= replanLag) {
                canTimerTarget = findPlannedTicks(
                    target,
                    if (settings.dynamicLagTicks) plannedTimerTicks.coerceAtLeast(settings.lagTickDiff) else maxTimer,
                    replanLag,
                    settings,
                ) { ticks, _ ->
                    TimerRangeSimulation.canTimerAdvantage(
                        target,
                        ticks,
                        0,
                        TimerRangeSimulation.AdvantageConstraints(
                            settings.maxTargetHurtTime,
                            settings.onlyOnGround,
                            settings.notInLiquid,
                        ),
                    )
                }
                if (canTimerTarget) stage = Stage.TIMER
            }
        }

        when (stage) {
            Stage.PRE_STOP -> if (canTimerTarget) {
                preStopCompleted = true
                delayingIncoming = settings.fixMode != "None"
                minecraft.skipRenderWorld = settings.correct
            }

            Stage.TIMER -> if (canTimerTarget) {
                runBurst(plannedTimerTicks)
                stage = Stage.POST_LAG
                elapsedStageTicks = 0
                delayingIncoming = settings.fixMode == "Fix2"
                if (settings.debug) chat("TimerRange V2 timer $plannedTimerTicks")
            } else {
                abort(settings)
            }

            Stage.POST_LAG -> {
                val postLagTicks = if (settings.dynamicLagTicks) {
                    plannedTimerTicks - (plannedTimerTicks - settings.lagTickDiff).coerceAtLeast(0)
                } else {
                    (plannedTimerTicks - settings.lagTicks).coerceAtLeast(0)
                }
                if (elapsedStageTicks > postLagTicks) {
                    finishCycle(settings)
                } else {
                    delayingIncoming = settings.fixMode != "None"
                    minecraft.skipRenderWorld = settings.correct
                }
            }

            Stage.IDLE -> Unit
        }

        trackElapsed()
    }

    fun onPlayerTick(event: PlayerTickEvent, settings: Settings) {
        if (event.state != EventState.PRE || !isFreezing) return
        event.cancelEvent()
        minecraft.skipRenderWorld = settings.correct
    }

    fun onPacket(event: PacketEvent, settings: Settings) {
        if (settings.extreme && stage == Stage.POST_LAG) {
            val packet = event.packet
            if (packet is C02PacketUseEntity && !extremeDelayActive) {
                extremeDelayActive = true
            } else if (extremeDelayActive && event.eventType == EventState.SEND) {
                event.cancelEvent()
            }
        } else {
            extremeDelayActive = false
        }

        if (!delayingIncoming || event.eventType != EventState.RECEIVE) return
        val packet = event.packet
        if (packet is S00PacketKeepAlive || packet is S32PacketConfirmTransaction) return
        event.cancelEvent()
        incomingQueue.addLast(packet)
    }

    fun onDisable() = reset()

    private fun finishCycle(settings: Settings) {
        stage = Stage.IDLE
        preStopCompleted = false
        delayingIncoming = false
        minecraft.skipRenderWorld = false
        flushIncoming()
        cooldownTimer.reset()
        if (settings.debug) chat("TimerRange V2 stop")
    }

    private fun abort(settings: Settings) {
        stage = Stage.IDLE
        preStopCompleted = false
        delayingIncoming = false
        minecraft.skipRenderWorld = false
        flushIncoming()
        cooldownTimer.reset()
        if (settings.debug) chat("TimerRange V2 abort")
    }

    private fun flushIncoming() {
        while (incomingQueue.isNotEmpty()) {
            PacketUtils.schedulePacketProcess(incomingQueue.removeFirst())
        }
    }

    private fun runBurst(amount: Int) {
        val player = minecraft.thePlayer ?: return
        if (amount <= 0) return
        repeat(amount) { player.onUpdate() }
    }

    private fun trackElapsed() {
        elapsedStageTicks++
    }

    private fun findTarget(settings: Settings): EntityLivingBase? {
        if (settings.onlyWhileKillAura) {
            return KillAura.target?.takeIf { KillAura.handleEvents() }
        }
        val player = minecraft.thePlayer ?: return null
        return minecraft.theWorld?.loadedEntityList
            ?.filterIsInstance<EntityLivingBase>()
            ?.filter { isSelected(it, true) && player.getDistanceToEntityBox(it) <= settings.preAimRange }
            ?.minByOrNull { player.getDistanceToEntityBox(it) }
    }

    @Suppress("UnusedParameter")
    private fun findPlannedTicks(
        target: EntityLivingBase,
        maxTimer: Int,
        minLag: Int,
        settings: Settings,
        predicate: (Int, Int) -> Boolean,
    ): Boolean {
        for (ticks in maxTimer downTo minLag.coerceAtLeast(1)) {
            if (predicate(ticks, minLag)) {
                plannedTimerTicks = ticks
                return true
            }
            if (!settings.dynamic) break
        }
        return false
    }
}
