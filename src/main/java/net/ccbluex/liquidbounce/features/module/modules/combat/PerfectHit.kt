/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MovingObjectPosition

object PerfectHit : Module("PerfectHit", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val maxDelaySinceLastHit by int("MaxDelaySinceLastHit", 300, 100..1000, suffix = "ms")
    private val cps by intRange("CPS", 20..20, 0..20)
    private val cpsRecalculateDelay by intRange("CPSRecalculateDelay", 3..8, 0..60)
    private val dcps by intRange("DCPS", 0..0, 0..20)
    private val dcpsRecalculateDelay by intRange("DCPSRecalculateDelay", 3..8, 0..60)
    private val reduceCpsWhenBlocked by boolean("ReduceCPSIfYouCanNotHitATarget", true)
    private val forcePerfectHitClicks by boolean("ForcePerfectHitClicks", false)

    private val sinceHitTimer = MSTimer()
    private var recalcCpsTicks = 0
    private var recalcDcpsTicks = 0
    private var currentCps = 0
    private var currentDcps = 0
    private var clickCarry = 0.0
    private var doubleCarry = 0.0

    override fun onDisable() {
        sinceHitTimer.reset()
        recalcCpsTicks = 0
        recalcDcpsTicks = 0
        clickCarry = 0.0
        doubleCarry = 0.0
    }

    val onAttack = handler<AttackEvent> {
        sinceHitTimer.reset()
    }

    @JvmStatic
    fun canPerfectHit(): Boolean {
        if (!handleEvents() || mc.currentScreen != null) return false
        if (sinceHitTimer.hasTimePassed(maxDelaySinceLastHit.toLong())) return false

        val hover = mc.objectMouseOver ?: return false
        if (hover.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) return false

        val entity = hover.entityHit as? EntityLivingBase ?: return false
        return entity.hurtTime <= 1
    }

    @JvmStatic
    fun extraClicksForFrame(manualAttackHeld: Boolean, autoclickerLeftHeld: Boolean): Int {
        if (!canPerfectHit()) return 0
        if (!manualAttackHeld && !autoclickerLeftHeld && !forcePerfectHitClicks) return 0

        tickRecalcCounters()

        if (reduceCpsWhenBlocked && shouldReduceCps()) return 0

        var clicks = accumulateCps(currentCps, clickCarry).also { clickCarry = it.second }.first
        if (clicks > 0) {
            clicks += accumulateCps(currentDcps, doubleCarry).also { doubleCarry = it.second }.first
        }
        return clicks
    }

    private fun tickRecalcCounters() {
        recalcCpsTicks++
        recalcDcpsTicks++

        if (recalcCpsTicks >= cpsRecalculateDelay.random()) {
            recalcCpsTicks = 0
            currentCps = cps.random()
        }
        if (recalcDcpsTicks >= dcpsRecalculateDelay.random()) {
            recalcDcpsTicks = 0
            currentDcps = dcps.random()
        }
    }

    private fun shouldReduceCps(): Boolean {
        val hover = mc.objectMouseOver ?: return false
        val entity = hover.entityHit as? EntityLivingBase ?: return false
        return entity.hurtTime == 0
    }

    private fun accumulateCps(rate: Int, carry: Double): Pair<Int, Double> {
        if (rate <= 0) return 0 to carry

        val updated = carry + rate / 20.0
        val clicks = updated.toInt()
        return clicks to (updated - clicks)
    }
}
