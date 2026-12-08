/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.utils.CombatTargetUtil
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.extensions.stopXZ
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.network.play.client.C0BPacketEntityAction.Action.START_SPRINTING
import net.minecraft.network.play.client.C0BPacketEntityAction.Action.STOP_SPRINTING

@Suppress("TooManyFunctions")
object MoreKB : Module("MoreKB", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private enum class ResetMode(
        val modeName: String,
        val defaultEnabled: Boolean,
        val apply: (player: net.minecraft.client.entity.EntityPlayerSP, doubleReset: Boolean) -> Boolean,
    ) {
        STap("STap", false, { player, _ ->
            player.isSprinting = false
            false
        }),
        LegitSneak("LegitSneak", false, { _, _ -> false }),
        Legit("Legit", true, { player, _ ->
            player.isSprinting = false
            false
        }),
        LegitFast("LegitFast", false, { player, _ ->
            sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
            if (player.isSprinting) {
                sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
            }
            false
        }),
        Fast("Fast", false, { player, _ ->
            player.isSprinting = false
            player.stopXZ()
            false
        }),
        LessPacket("LessPacket", false, { player, _ ->
            if (player.isSprinting) {
                player.isSprinting = false
            }
            sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
            player.serverSprintState = true
            true
        }),
        Packet("Packet", false, { player, _ ->
            sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
            sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
            player.serverSprintState = true
            true
        }),
        DoublePacket("DoublePacket", false, { player, _ ->
            sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
            sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
            sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
            sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
            player.serverSprintState = true
            true
        }),
        One("One", false, { player, _ ->
            player.serverSprintState = false
            false
        }),
    }

    private val modeSettings = Configurable("ModeSettings")
    private val modeGroups = ResetMode.entries.associateWith { mode ->
        Configurable("${mode.modeName}Settings").also { group ->
            group.boolean("Enabled", mode.defaultEnabled)
            group.int("${mode.modeName}Chance", 100, 0..100, "%")
            modeSettings.addValue(group)
        }
    }

    private val fov by float("FOV", 180f, 20f..180f)
    private val ignoreEatingTargets by boolean("IgnoreEatingTargets", false)
    private val onlyAtSprinting by boolean("OnlyAtSprinting", true)
    private val dontSprintResetIfYouAlreadyDidLegit by boolean("DontSprintResetIfYouAlreadyDidLegit", false)
    private val waitForDamage by boolean("WaitForDamage", false)

    private val timingGroup = Configurable("Timing")
    private val sprintResetTime by intRange("SprintResetTime", 3..5, 0..10)
    private val minimalSprintResetDelay by intRange("MinimalSprintResetDelay", 0..0, 0..20)

    private val durationGroup = Configurable("Duration")
    private val sprintResetTicks by intRange("SprintResetDuration", 1..1, 1..5)

    private val doubleResetGroup = Configurable("DoubleReset")
    private val doubleSprintReset by boolean("DoubleSprintReset", true)
    private val doubleResetTiming by intRange("DoubleResetTiming", 10..14, 0..20) { doubleSprintReset }
    private val doubleResetDelay by intRange("DoubleResetDelay", 10..15, 0..30) { doubleSprintReset }
    private val noDoubleWhenReducingNeeded by boolean("NoDoubleWhenReducingNeeded", false) { doubleSprintReset }

    private val failGroup = Configurable("Fail")
    private val failSprintReset by boolean("FailSprintReset", true)
    private val failDelay by intRange("FailInterval", 15..18, 0..150) { failSprintReset }
    private val failDuration by intRange("FailDuration", 1..2, 1..10) { failSprintReset }

    private val onlyWhileKBItem by boolean("OnlyWhileKBItem", false)
    private val onlyWhenNotClicking by boolean("OnlyWhenNotClicking", true) { onlyAtSprinting }

    private var remainingFailHits = 0
    private var remainingResetTicks = 0
    private var hitsSinceLastFail = 0
    private var ticksSinceHit = 0
    private var pendingSprintReset = true
    private var target: EntityLivingBase? = null
    private var resettingSprint = false
    private var ticksSinceLegitSneak = 0
    private var doubleResetPerformed = false
    private var sentStartSprintingPacket = false
    private var restartedSprintBeforeHit = false
    private var legitResetDetected = false
    private var activeMode = ResetMode.Legit
    private var minDelayTicks = 0
    private var scheduledResetDelay = 3
    private var scheduledDoubleResetTick = 10
    private var scheduledFailDelay = 15
    private var scheduledFailDuration = 1
    private var hitsSinceDoubleReset = 0
    private val timeHelper = MSTimer()

    init {
        moveValues(timingGroup, "SprintResetTime", "MinimalSprintResetDelay")
        moveValues(durationGroup, "SprintResetDuration")
        moveValues(doubleResetGroup, "DoubleSprintReset", "DoubleResetTiming", "DoubleResetDelay", "NoDoubleWhenReducingNeeded")
        moveValues(failGroup, "FailSprintReset", "FailInterval", "FailDuration")
        addValues(listOf(modeSettings, timingGroup, durationGroup, doubleResetGroup, failGroup))
    }

    override fun onEnable() {
        pendingSprintReset = true
        resettingSprint = false
        restartedSprintBeforeHit = false
        sentStartSprintingPacket = false
        legitResetDetected = false
        activeMode = pickWeightedMode()
        rollSchedules()
    }

    override fun onDisable() {
        target = null
    }

    val onWorld = handler<WorldEvent> {
        target = null
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        val input = event.originalInput
        if (input.sneak || input.moveForward != 1f) {
            legitResetDetected = true
        }
        ticksSinceLegitSneak++
        if (activeMode != ResetMode.LegitSneak || remainingResetTicks <= 0) {
            return@handler
        }
        remainingResetTicks--
        input.sneak = true
        resettingSprint = true
        ticksSinceLegitSneak = 0
    }

    @Suppress("CyclomaticComplexMethod")
    val onTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        val crosshairTarget = findTarget()
        if (crosshairTarget != null) {
            target = crosshairTarget
        }

        val currentTarget = target
        if (currentTarget != null && currentTarget.hurtTime == 10) {
            legitResetDetected = false
        }
        if (player.isBlocking) {
            legitResetDetected = true
        }
        if (legitResetDetected && dontSprintResetIfYouAlreadyDidLegit) {
            doubleResetPerformed = false
            pendingSprintReset = false
            remainingResetTicks = 0
        }
        if (player.hurtTime == 10) {
            timeHelper.reset()
        }

        if (currentTarget != null && currentTarget.hurtTime == 10 && isTargetAllowed(currentTarget)) {
            activeMode = pickWeightedMode()
            sentStartSprintingPacket = false
            val fovOk = CombatTargetUtil.getEntityLookAngleToPlayer(currentTarget) <= fov
            val kbItemOk = !onlyWhileKBItem || EnchantmentHelper.getKnockbackModifier(player) > 0
            if (fovOk && kbItemOk) {
                pendingSprintReset = !shouldFailSprintReset()
            }
            ticksSinceHit = 0
            target = null
            hitsSinceDoubleReset++
            if (remainingFailHits <= 0) {
                hitsSinceLastFail++
            }
            doubleResetPerformed = false
        }

        val effectiveTicksSinceHit = resolveTicksSinceHit()
        val sprinting = if (onlyWhenNotClicking) player.isSprinting else player.serverSprintState
        if (pendingSprintReset && effectiveTicksSinceHit == scheduledResetDelay) {
            if (!onlyAtSprinting || sprinting) {
                scheduledResetDelay = sprintResetTime.random()
                remainingResetTicks = sprintResetTicks.random()
                pendingSprintReset = false
            }
        }

        resettingSprint = remainingResetTicks > 0
        if (remainingResetTicks > 0 && activeMode != ResetMode.LegitSneak) {
            remainingResetTicks--
            executeSprintReset(doubleReset = false)
        }

        if (shouldRunDoubleReset(effectiveTicksSinceHit, currentTarget)) {
            executeSprintReset(doubleReset = true)
            hitsSinceDoubleReset = 0
            scheduledDoubleResetTick = doubleResetTiming.random()
            doubleResetPerformed = true
        }
        ticksSinceHit++
    }

    val onAttack = handler<AttackEvent> { event ->
        val entity = event.targetEntity as? EntityLivingBase ?: return@handler
        if (entity.hurtTime >= 3) {
            return@handler
        }
        restartedSprintBeforeHit = sentStartSprintingPacket
        sentStartSprintingPacket = false
    }

    val onPacket = handler<PacketEvent> { event ->
        val packet = event.packet
        if (packet is C0BPacketEntityAction && packet.action == START_SPRINTING) {
            sentStartSprintingPacket = true
        }
    }

    private fun shouldRunDoubleReset(ticksSinceHit: Int, currentTarget: EntityLivingBase?): Boolean {
        if (legitResetDetected && dontSprintResetIfYouAlreadyDidLegit) {
            return false
        }
        if (!doubleSprintReset || resettingSprint || ticksSinceHit != scheduledDoubleResetTick) {
            return false
        }
        if (hitsSinceDoubleReset < doubleResetDelay.random()) {
            return false
        }
        if (doubleResetPerformed) {
            return false
        }
        if (!noDoubleWhenReducingNeeded || currentTarget == null) {
            return true
        }
        return true
    }

    private fun resolveTicksSinceHit(): Int {
        if (!waitForDamage) {
            return ticksSinceHit
        }
        if (!timeHelper.hasTimePassed(500)) {
            return -1
        }
        return ticksSinceHit
    }

    private fun executeSprintReset(doubleReset: Boolean) {
        val player = mc.thePlayer ?: return
        if (!doubleReset && minDelayTicks < minimalSprintResetDelay.random()) {
            minDelayTicks++
            return
        }
        minDelayTicks = 0
        val clearTicks = activeMode.apply(player, doubleReset)
        if (clearTicks) {
            remainingResetTicks = 0
        }
    }

    private fun shouldFailSprintReset(): Boolean {
        if (remainingFailHits > 0 && restartedSprintBeforeHit) {
            remainingFailHits++
        }
        remainingFailHits--
        if (!failSprintReset || hitsSinceLastFail < scheduledFailDelay) {
            return remainingFailHits > 0
        }
        remainingFailHits = scheduledFailDuration
        hitsSinceLastFail = 0
        scheduledFailDelay = failDelay.random()
        scheduledFailDuration = failDuration.random()
        return remainingFailHits > 0
    }

    private fun isTargetAllowed(entity: EntityLivingBase): Boolean {
        if (ignoreEatingTargets && (entity as? EntityPlayer)?.isUsingItem == true) {
            return false
        }
        return true
    }

    private fun findTarget(): EntityLivingBase? {
        val hovered = mc.objectMouseOver?.entityHit as? EntityLivingBase
        return CombatTargetUtil.getActiveTargetOrDefault(hovered)
    }

    private fun pickWeightedMode(): ResetMode {
        val enabled = ResetMode.entries.filter { isModeEnabled(it) }
        if (enabled.isEmpty()) {
            return ResetMode.Legit
        }
        val total = enabled.sumOf { modeChance(it) }
        if (total <= 0) {
            return enabled.first()
        }
        var roll = nextInt(0, total)
        for (mode in enabled) {
            val chance = modeChance(mode)
            if (roll < chance) {
                return mode
            }
            roll -= chance
        }
        return enabled.last()
    }

    private fun isModeEnabled(mode: ResetMode): Boolean {
        val group = modeGroups.getValue(mode)
        return group.boolean("Enabled", false).get()
    }

    private fun modeChance(mode: ResetMode): Int {
        val group = modeGroups.getValue(mode)
        return group.int("${mode.modeName}Chance", 0, 0..100).get()
    }

    private fun rollSchedules() {
        scheduledResetDelay = sprintResetTime.random()
        scheduledDoubleResetTick = doubleResetTiming.random()
        scheduledFailDelay = failDelay.random()
        scheduledFailDuration = failDuration.random()
    }

    override val tag
        get() = activeMode.modeName
}
