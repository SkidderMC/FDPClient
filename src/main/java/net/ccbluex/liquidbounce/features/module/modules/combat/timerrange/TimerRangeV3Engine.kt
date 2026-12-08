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
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.client.minecraft
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.play.client.C03PacketPlayer

class TimerRangeV3Engine {

    data class Settings(
        val blinkTicks: Int,
        val timerTicks: Int,
        val maxTargetHurtTime: Int,
        val correct: Boolean,
        val dynamic: Boolean,
        val debug: Boolean,
    )

    private enum class State { NOTHING, CONNECTION_LAG, TIMER, GAME_LAG }

    private var state = State.NOTHING
    private var plannedTimerTicks = 0
    private var plannedConnectionLagTicks = 0
    private var connectionLagElapsed = 0
    private var gameLagElapsed = 0

    val isConnectionLagging get() = state == State.CONNECTION_LAG
    val isGameLagging get() = state == State.GAME_LAG
    val shouldCorrectRender get() = settingsCache.correct && (isConnectionLagging || isGameLagging)

    private var settingsCache = Settings(0, 5, 3, false, true, false)

    fun reset() {
        state = State.NOTHING
        plannedTimerTicks = 0
        plannedConnectionLagTicks = 0
        connectionLagElapsed = 0
        gameLagElapsed = 0
        minecraft.skipRenderWorld = false
    }

    fun onDisable() = reset()

    @Suppress("CyclomaticComplexMethod")
    fun onGameTick(settings: Settings) {
        settingsCache = settings
        val target = KillAura.target?.takeIf { KillAura.handleEvents() } ?: run {
            if (state != State.NOTHING) reset()
            return
        }

        if (state == State.NOTHING) {
            planInitial(target, settings)
        }

        if (state == State.CONNECTION_LAG) {
            connectionLagElapsed++
            minecraft.skipRenderWorld = settings.correct
            if (connectionLagElapsed >= plannedConnectionLagTicks) {
                connectionLagElapsed = 0
                val ok = findTimerTicks(target, settings)
                state = if (ok) State.TIMER else State.NOTHING
                if (!ok && settings.debug) chat("TimerRange V3 abort after lag")
            }
        }

        when (state) {
            State.TIMER -> {
                runBurst(plannedTimerTicks)
                state = State.GAME_LAG
                gameLagElapsed = 0
                if (settings.debug) chat("TimerRange V3 timer $plannedTimerTicks")
            }

            State.GAME_LAG -> {
                gameLagElapsed++
                minecraft.skipRenderWorld = settings.correct
                if (gameLagElapsed > plannedTimerTicks) {
                    state = State.NOTHING
                    minecraft.skipRenderWorld = false
                    if (settings.debug) chat("TimerRange V3 stop")
                }
            }

            else -> Unit
        }
    }

    fun onPlayerTick(event: PlayerTickEvent, settings: Settings) {
        if (event.state != EventState.PRE) return
        if (state == State.GAME_LAG || state == State.CONNECTION_LAG) {
            event.cancelEvent()
            minecraft.skipRenderWorld = settings.correct
        }
    }

    fun onPacket(event: PacketEvent) {
        if (state != State.CONNECTION_LAG || event.eventType != EventState.SEND) return
        if (event.packet is C03PacketPlayer) {
            event.cancelEvent()
        }
    }

    private fun planInitial(target: EntityLivingBase, settings: Settings) {
        val maxCombined = settings.timerTicks + settings.blinkTicks
        if (settings.blinkTicks <= 0) {
            if (findTimerTicks(target, settings)) {
                state = State.TIMER
            }
            return
        }

        for (combined in maxCombined downTo 1) {
            val timerPart = combined.coerceAtMost(settings.timerTicks)
            val lagPart = (combined - timerPart).coerceAtLeast(0)
            if (TimerRangeSimulation.canTimerAdvantage(
                    target,
                    timerPart,
                    lagPart,
                    TimerRangeSimulation.AdvantageConstraints(settings.maxTargetHurtTime),
                )
            ) {
                plannedTimerTicks = timerPart
                plannedConnectionLagTicks = lagPart
                state = State.CONNECTION_LAG
                connectionLagElapsed = 0
                return
            }
            if (!settings.dynamic) break
        }
    }

    private fun findTimerTicks(target: EntityLivingBase, settings: Settings): Boolean {
        for (ticks in settings.timerTicks downTo 1) {
            if (TimerRangeSimulation.canTimerAdvantage(
                    target,
                    ticks,
                    0,
                    TimerRangeSimulation.AdvantageConstraints(settings.maxTargetHurtTime),
                )
            ) {
                plannedTimerTicks = ticks
                return true
            }
            if (!settings.dynamic) break
        }
        return false
    }

    private fun runBurst(amount: Int) {
        val player = minecraft.thePlayer ?: return
        repeat(amount.coerceAtLeast(0)) { player.onUpdate() }
    }
}
