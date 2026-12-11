package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.AutoClicker.canClick
import net.ccbluex.liquidbounce.features.module.modules.combat.AutoClicker.canItemBlock
import net.ccbluex.liquidbounce.features.module.modules.movement.NoSlow
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.BlinkUtils
import net.ccbluex.liquidbounce.utils.client.EntityLookup
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.getPing
import net.ccbluex.liquidbounce.utils.extensions.eyes
import net.ccbluex.liquidbounce.utils.extensions.hitBox
import net.ccbluex.liquidbounce.utils.extensions.minus
import net.ccbluex.liquidbounce.utils.extensions.plus
import net.ccbluex.liquidbounce.utils.extensions.times
import net.ccbluex.liquidbounce.utils.extensions.toTicks
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.getVectorForRotation
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.ccbluex.liquidbounce.utils.timing.TickedActions.nextTick
import net.minecraft.client.settings.GameSettings
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.item.ItemStack
import net.minecraft.item.ItemSword
import net.minecraft.network.Packet
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.client.C07PacketPlayerDigging
import net.minecraft.network.play.client.C07PacketPlayerDigging.Action.RELEASE_USE_ITEM
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement
import net.minecraft.network.play.client.C09PacketHeldItemChange
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import java.util.IdentityHashMap
import kotlin.math.min

/**
 * AutoBlock module - Automatically blocks attacks
 *
 * Automatically blocks with your sword when being attacked or when attacking entities.
 * Can be configured to block only when keys are pressed or continuously.
 *
 * Implements post-swing block logic: after attacking an entity, immediately re-block
 * to minimize the unblocked window. Also predicts incoming damage using hurtResistantTime
 * to start blocking early (the "before" window).
 *
 * @author itsakc-me
 */
@Suppress("TooManyFunctions")
object AutoBlock : Module("AutoBlock", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val mode                  by choices("Mode", arrayOf("Attack", "Damage", "Damage2", "LagTest", "LagFull", "Universal", "Lag2Ticks", "Blink", "LegitBlink"), "Damage")
        .describe("How to block attacks. Damage2: the same block timing as Damage, but the window is a single HurtTime value, with its own Damage2PingCompensation exactly like Damage's PingCompensation. LagTest/LagFull: lag probes that hold your own hits and replay them on a fixed schedule (LagFull keeps the block up for most of the cycle). Universal: the same lag-based probe with a randomized cycle. Lag2Ticks: a faster probe that mostly re-blocks within one or two ticks. Blink: a two/three tick probe that releases on the tick after the re-blink, or queues the C08 one tick early so it leaves in front of the next tick's movement. LegitBlink: the same release pattern as Blink with one extra idle tick per round and the 20% branch releasing a tick later, so the block stays down longer.")
    private val delay                 by int("Delay", 10, 0..20) { !lagProbe }
        .describe("Delay between blocks in ticks.")
    private val hold                  by int("Hold", 2, 0..20) { !lagProbe }
        .describe("Duration to hold the block.")
    private val range                 by float("Range", 3f, 1f..5f)
        .describe("Range to block attacks from. The lag probes run their cycle while a target is inside it.")
    private val onlyWhenHurt          by boolean("OnlyWhenHurt", true)                      { mode == "Damage" }
        .describe("Only block when you are hurt.")
    private val before                by int("Before", 4, 0..20)                { mode == "Damage" && !pingCompensation }
        .describe("How early to start blocking before you can take damage again.")
    private val pingCompensation      by boolean("PingCompensation", true)                  { mode == "Damage" }
        .describe("Compensate before duration by ping.")
    private val compensationThreshold by int("CompensationThreshold", 5, 0..10) { mode == "Damage" && pingCompensation }
        .describe("Maximum before time when ping compensation is enabled.")
    private val hurtTimeDamage2      by int("HurtTime", 3, 0..10)                { mode == "Damage2" && !damage2PingCompensation }
        .describe("Damage2: start blocking once your own hurt time is at or below this value, i.e. this many ticks before you can be hit again.")
    private val damage2PingCompensation by boolean("Damage2PingCompensation", true) { mode == "Damage2" }
        .describe("Damage2: compensate the HurtTime window by ping, exactly like Damage's PingCompensation.")
    private val damage2CompensationThreshold by int("Damage2CompensationThreshold", 5, 0..10) {
        mode == "Damage2" && damage2PingCompensation
    }.describe("Damage2: maximum HurtTime window when ping compensation is enabled.")
    private val leftClickPressed      by boolean("LeftClickPressed", true)
        .describe("Only block when left mouse button is pressed.")
    private val rightClickPressed     by boolean("RightClickPressed", false)
        .describe("Only run AutoBlock while the right mouse button is held. Gates the module only - it never stops you from attacking.")

    // ── LagTest ─────────────────────────────────────────────────────────

    private val lagTestC08OnX2 by boolean("LagTestC08OnX2", false) { mode == "LagTest" }
        .describe("Release one tick earlier (x+3 instead of x+4). The C08 stays at the tail of the queue.")

    private val lag2TicksNoX3 by boolean("Lag2TicksNoX3", false) { mode == "Lag2Ticks" }
        .describe("Remove the idle tick after the 25% branch's release (x+3), shortening that cycle to 3 ticks.")

    private val lagNoAttackWhileBlocking by boolean("NoAttackWhileBlocking", true) { lagProbe }
        .describe("Drop a click instead of sending it in front of the cycle's release C07.")

    private val lagNoAttackWhileBlockingChance by int("NoAttackWhileBlockingChance", 100, 0..100) {
        (mode == "Universal" || mode == "Lag2Ticks") && lagNoAttackWhileBlocking
    }.describe("Percent of those clicks actually dropped in Universal/Lag2Ticks. The rest go out live.")

    init {
        group("General", "Mode", "Delay", "Hold", "Range")
        group("Damage", "OnlyWhenHurt", "Before", "PingCompensation", "CompensationThreshold")
        group("Damage2", "HurtTime", "Damage2PingCompensation", "Damage2CompensationThreshold")
        group("Input", "LeftClickPressed", "RightClickPressed")
        group("LagProbe", "NoAttackWhileBlocking", "NoAttackWhileBlockingChance", "LagTestC08OnX2", "Lag2TicksNoX3")
    }

    private val lagMode: Boolean
        get() = mode == "LagTest"

    private val lagFullMode: Boolean
        get() = mode == "LagFull"

    private val universalMode: Boolean
        get() = mode == "Universal"

    private val lag2TicksMode: Boolean
        get() = mode == "Lag2Ticks"

    private val blinkMode: Boolean
        get() = mode == "Blink"

    private val legitBlinkMode: Boolean
        get() = mode == "LegitBlink"

    /** Damage/Damage2 share the same key-press blocking path; only the hurt-time trigger differs. */
    private val damageMode: Boolean
        get() = mode == "Damage" || mode == "Damage2"

    private val lagProbe: Boolean
        get() = lagMode || lagFullMode || universalMode || lag2TicksMode || blinkMode || legitBlinkMode

    private val canBlock: Boolean
        get() = canClick && canItemBlock()
    private val physicalBlock: Boolean
        get() = GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)
    private val ping: Int
        get() = mc.thePlayer?.run { getPing().toTicks() } ?: 0

    /**
     * Entities within [range] that are valid attack targets.
     */
    private val entitiesInRange by EntityLookup<EntityLivingBase> {
        isSelected(it, true) && mc.thePlayer.getDistanceToEntityBox(it) <= range
    }

    private var timer = MSTimer()
    private var isBlocking = false

    private var lagPhase = 0

    private var lagHolding = false

    /** Wire block state; `MixinEntityPlayerSP` reads it as a use-item source next to `KillAura.blockStatus`. */
    var lagBlocking = false

    private var lagForcedRender = false

    private var lag2Cycle = 4

    /** Blink round length in ticks (2 or 3) and whether this round queues its C08 a tick early. */
    private var blinkCycle = 2
    private var blinkEarlyC08 = false

    /** LegitBlink round length in ticks (3 or 4) and whether this round releases on x+2 instead of x+1. */
    private var legitBlinkCycle = 3
    private var legitBlinkLateRelease = false

    /** LagFull round length in ticks (3 or 4) and the tick that releases the C08 (1 = x+1, 2 = x+2). */
    private var lagFullCycle = 4
    private var lagFullReleaseAt = 1

    private var lagC07Queued = false

    /**
     * Prediction2 NoSlow: slot the burst's away C09 switched to (-1 when no such switch is pending),
     * and whether the release tick handed the slowdown back for the next tick to pick up.
     */
    private var lagC09Away = -1
    private var lagBlockingResume = false

    /**
     * Prediction2 on an idle tick: the away slot of a switch sent live ahead of the C03. Unlike
     * [lagC09Away] this one never enters the queue; [onLagPostMotion] cuts back and re-blocks.
     */
    private var lagC09Direct = -1

    /** Tick stamp of the last release, so the release tick itself is not handled as an idle tick. */
    private var lagTickCount = 0
    private var lagReleaseTick = -1

    /**
     * True while a lag round is actually on the wire: the queue is open, the block is up, or the
     * release tick still owns the slowdown. NoSlow's Prediction2 stands down only inside a real
     * round — outside one (no target, nothing blocking) it keeps its own two-tick cycle.
     */
    val lagCycleActive: Boolean
        get() = handleEvents() && (lagHolding || lagBlocking || lagBlockingResume)

    private var lagAttackTarget: Entity? = null

    private val lagAttackOwners = IdentityHashMap<Packet<*>, Entity>()

    override val tag
        get() = when (mode) {
            "LagTest" -> "LagTest"
            "LagFull" -> "LagFull"
            "Universal" -> "Universal"
            "Lag2Ticks" -> "Lag2Ticks"
            "Blink" -> "Blink"
            "LegitBlink" -> "LegitBlink"
            "Damage2" -> "Damage2"
            else -> "${hold * 50L}"
        }

    override fun onDisable() {
        timer.reset()

        // Never leave a held queue or a half cycle behind when the module goes off.
        lagReset()

        // Release the simulated block key when the module is disabled
        if (isBlocking && !physicalBlock) {
            mc.gameSettings.keyBindUseItem.pressed = false
        }

        isBlocking = false
    }

    /**
     * Check whether the configured input conditions are satisfied.
     *
     * - If [leftClickPressed] is on, the left mouse button must be held.
     * - If [rightClickPressed] is on, the right mouse button must be held.
     * - If both are off, the condition is always met (no input required).
     */
    private fun conditionsMet(): Boolean {
        val leftOk  = !leftClickPressed  || GameSettings.isKeyDown(mc.gameSettings.keyBindAttack)
        val rightOk = !rightClickPressed || GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)
        return leftOk && rightOk
    }

    /**
     * Returns `true` when there is a valid target within [range].
     */
    private fun hasTargetInRange(): Boolean = entitiesInRange.isNotEmpty()

    /**
     * Determines whether the player is about to be hit based on their
     * [EntityLivingBase.hurtResistantTime] countdown. In vanilla MC, `hurtResistantTime`
     * starts at 20 (= `maxHurtResistantTime`) after a hit and counts
     * down to 0. The player can be hit again once it reaches 10 or below.
     *
     * The [effectiveBefore] setting specifies how many ticks *before* the player
     * becomes vulnerable again the module should start blocking.
     * For example, `before = 2` means "start blocking when
     * `hurtResistantTime <= 10 + 2` (i.e., 12)" (assuming `pingCompensation = false`).
     *
     * When `hurtResistantTime == 0` the player has not been hit recently
     * — we allow blocking if a target is in [range] and [onlyWhenHurt] is false (first-hit
     * protection).
     */
    private fun shouldBlockByHurtTime(): Boolean {
        val player = mc.thePlayer ?: return false
        val hrt = player.hurtResistantTime

        // Not been hit recently — check "onlyWhenHurt" (first-hit / approach scenario)
        if (hrt <= 0) return !onlyWhenHurt

        // Block when within the "effectiveBefore" window of becoming vulnerable again.
        // The player becomes vulnerable at hurtResistantTime <= 10 (half of max).
        return hrt <= (player.maxHurtResistantTime / 2) + effectiveBefore()
    }

 
    private fun shouldBlockByHurtTimeDamage2(): Boolean {
        val player = mc.thePlayer ?: return false
        if (player.hurtResistantTime <= 0) return false
        return player.hurtTime <= damage2Window()
    }

    /** Damage2's equivalent of [effectiveBefore]: ping compensation replaces the fixed HurtTime. */
    private fun damage2Window(): Int {
        if (!damage2PingCompensation) return hurtTimeDamage2
        return min(damage2CompensationThreshold, ping + 2)
    }

    /** Picks the hurt-time trigger that belongs to the current mode. */
    private fun shouldBlockByHurt(): Boolean =
        if (mode == "Damage2") shouldBlockByHurtTimeDamage2() else shouldBlockByHurtTime()

    // ── Post-swing block (AttackEvent) ──────────────────────────────────

    /**
     * Post-swing block logic: re-block after attacking an entity on next-tick.
     * This minimizes the window where the sword is unblocked around a swing.
     */
    val onAttack = handler<AttackEvent> { event ->
        if (lagHoldsBlockAgainstAttack()) {
            event.cancelEvent()
            return@handler
        }

        lagAttackTarget = event.targetEntity

        if (mode != "Attack") return@handler

        if (event.targetEntity == null) return@handler
        if (isBlocking || KillAura.blockStatus) return@handler
        if (!timer.hasTimePassed(delay * 50L)) return@handler
        if (!conditionsMet()) return@handler

        // Start blocking on the next tick after the swing
        if (canBlock && !physicalBlock) {
            nextTick {
                if (physicalBlock) return@nextTick
                timer.reset()
                isBlocking = true
                mc.gameSettings.keyBindUseItem.pressed = true
            }
        }
    }

    // ── Damage-prediction block (GameTickEvent) ─────────────────────────

    /**
     * Periodically checks whether blocking should begin based on:
     * 1. A valid target being within [range].
     * 2. The player's [EntityLivingBase.hurtResistantTime] being within the [effectiveBefore] window.
     * 3. Input conditions ([leftClickPressed] / [rightClickPressed]).
     * 4. The player is not yet blocking (either via this module or KillAura).
     */
    val onTick = handler<GameTickEvent> {
        if (!damageMode) return@handler

        if (mc.thePlayer == null) return@handler
        if (isBlocking || KillAura.blockStatus) return@handler
        if (!timer.hasTimePassed(delay * 50L)) return@handler
        if (!conditionsMet()) return@handler
        if (!hasTargetInRange()) return@handler
        if (!shouldBlockByHurt()) return@handler

        if (canBlock && !physicalBlock) {
            timer.reset()
            isBlocking = true
            mc.gameSettings.keyBindUseItem.pressed = true
        }
    }

    // ── Hold / release management (UpdateEvent) ─────────────────────────

    /**
     * Manages the simulated block key press:
     * - Releases the block once the [hold] duration has elapsed.
     * - Presses/releases `keyBindUseItem` only when the player is not
     *   physically holding right-click (to avoid conflicting with manual input).
     */
    val onUpdate = handler<UpdateEvent> {
        if (lagProbe) return@handler

        if (!isBlocking) {
            return@handler
        }

        // Yield to KillAura's own block handling to avoid conflicting key state.
        if (KillAura.blockStatus) {
            isBlocking = false
            timer.reset()
            if (!physicalBlock) mc.gameSettings.keyBindUseItem.pressed = false
            return@handler
        }

        // Release once the hold expires or the block is no longer valid
        // (item swapped, no target for Damage mode).
        val stillValid = canItemBlock() &&
            (!damageMode || hasTargetInRange())

        if (timer.hasTimeElapsed(hold * 50L) || !stillValid) {
            isBlocking = false
            timer.reset()
        }

        // Simulate right-click hold while blocking (only when not physically held)
        if (!physicalBlock) {
            mc.gameSettings.keyBindUseItem.pressed = isBlocking
        }
    }

    // ── LagTest: fixed five-tick lag probe ──────────────────────────────

    val onLagTestTick = handler<GameTickEvent> {
        if (!lagProbe) {
            if (lagHolding || lagBlocking || lagForcedRender) lagReset()
            return@handler
        }

        // Prediction2's release tick deliberately runs un-slowed; the block is still up, so the
        // slowdown comes back on the tick after it.
        if (lagBlockingResume) {
            lagBlockingResume = false
            lagBlocking = true
            lagForceRender()
        }

        val player = mc.thePlayer ?: return@handler

        if (rightClickPressed && !GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)) {
            lagReset()
            return@handler
        }

        if (!hasTargetInRange()) {
            lagReset()
            return@handler
        }

        if (player.isDead || mc.currentServerData == null || player.heldItem?.item !is ItemSword) {
            lagReset()
            return@handler
        }

        lagForceRender()

        lagTickCount++

        when {
            lagFullMode -> tickLagFull(player.heldItem)
            universalMode || lag2TicksMode -> tickLag2(player.heldItem)
            blinkMode -> tickBlink(player.heldItem)
            legitBlinkMode -> tickLegitBlink(player.heldItem)
            else -> tickLagTest(player.heldItem)
        }

        // An idle tick: the queue is closed and the block is still up. Give the C03 that is about
        // to leave its own away-switch half; the POST half (see [onLagPostMotion]) cuts back.
        tickIdlePrediction2(player)
    }

    /** LagTest: fixed five-tick lag probe with the C07 at the head of every round. */
    private fun tickLagTest(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                // The away switch rides right behind the C07, so the whole burst reaches the
                // server on a slot it is not blocking with.
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> lagPhase = 2

            2 -> if (lagTestC08OnX2) {
                lagRelease(stack)
            } else {
                lagPhase = 3
            }

            3 -> lagRelease(stack)

            else -> lagPhase = 0
        }
    }


    private fun tickIdlePrediction2(player: net.minecraft.client.entity.EntityPlayerSP) {
        if (lagC09Direct >= 0 || lagHolding || !lagBlocking) return
        if (lagReleaseTick == lagTickCount) return
        if (!NoSlow.prediction2SwordActive) return

        val away = (player.inventory.currentItem + 1) % 9
        sendPacket(C09PacketHeldItemChange(away), triggerEvent = false)
        lagC09Direct = away
    }

    /**
     * Second half of an idle-tick Prediction2 switch: the C03 has gone out behind the away slot,
     * so put the slot back and raise the block again — both ahead of the next C03.
     */
    val onLagPostMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.POST || lagC09Direct < 0) return@handler

        val player = mc.thePlayer ?: return@handler

        lagC09Direct = -1
        sendPacket(C09PacketHeldItemChange(player.inventory.currentItem), triggerEvent = false)
        player.heldItem?.let { sendPacket(C08PacketPlayerBlockPlacement(it), triggerEvent = false) }
    }

    val onLagPacket = handler<PacketEvent> { event ->
        if (!lagProbe || event.isCancelled) return@handler

        if (event.eventType == EventState.RECEIVE) {
            if (event.packet is S08PacketPlayerPosLook && lagHolding) {
                lagFlush()
            }
            return@handler
        }

        if (event.eventType != EventState.SEND) return@handler

        val packet = event.packet

        if (!lagHolding) return@handler

        if (packet is C02PacketUseEntity && packet.action == C02PacketUseEntity.Action.ATTACK) {
            lagAttackTarget?.let { lagAttackOwners[packet] = it }
        }

        BlinkUtils.blink(packet, event, sent = true, receive = false)
    }

    private fun lagQueue(packet: Packet<*>) {
        synchronized(BlinkUtils.packets) {
            BlinkUtils.packets += packet
        }
    }

    private fun tickLag2(stack: ItemStack?) {
        when (lagPhase) {
            0 -> lag2OpenRound()
            1 -> lag2TickHeld(stack)
            2 -> lag2TickRelease(stack)
            3 -> lagPhase = if (lag2Cycle == 5) 4 else 0
            else -> lagPhase = 0
        }
    }

    /** Phase 0 of Lag2Ticks: roll this round's cycle length, queue the C07 and start holding. */
    private fun lag2OpenRound() {
        lag2Cycle = rollLag2Cycle()
        lagHolding = true
        lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
        // The away switch rides right behind the C07 — the whole burst leaves on the away slot.
        armPrediction2C09()
        lagBlocking = false
        lagC07Queued = true
        lagPhase = 1
    }

    private fun rollLag2Cycle(): Int {
        val roll = nextInt(endExclusive = 100)
        return if (lag2TicksMode) {
            if (roll < 40) 3 else if (roll < 65) (if (lag2TicksNoX3) 6 else 4) else 2
        } else {
            if (roll < 50) 4 else if (roll < 80) 5 else 3
        }
    }

    /** Phase 1 of Lag2Ticks: the C07 is still queued, decide whether to release on this tick. */
    private fun lag2TickHeld(stack: ItemStack?) {
        when (lag2Cycle) {
            2 -> lagRelease(stack, 0)
            3 -> lagRelease(stack, 2)
            else -> lagPhase = 2
        }
    }

    /** Phase 2 of Lag2Ticks: release the C08 and pick the next phase. */
    private fun lag2TickRelease(stack: ItemStack?) {
        when (lag2Cycle) {
            3 -> lagPhase = 0
            6 -> lagRelease(stack, 0)
            else -> lagRelease(stack, 3)
        }
    }

    private fun tickLagFull(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                val roll = nextInt(endExclusive = 100)

                when {
                    roll < 35 -> {
                        lagFullCycle = 4
                        lagFullReleaseAt = 1
                    }

                    roll < 70 -> {
                        lagFullCycle = 4
                        lagFullReleaseAt = 2
                    }

                    else -> {
                        lagFullCycle = 3
                        lagFullReleaseAt = 1
                    }
                }

                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                // The away switch rides right behind the C07 — the whole burst leaves on it.
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> if (lagFullReleaseAt == 1) {
                lagRelease(stack, 2)
            } else {
                lagPhase = 2
            }

            2 -> when {
                lagFullReleaseAt == 2 -> lagRelease(stack, 3)
                lagFullCycle == 3 -> lagPhase = 0
                else -> lagPhase = 3
            }

            else -> lagPhase = 0
        }
    }

 
    private fun tickBlink(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                val roll = nextInt(endExclusive = 100)

                // 30% ends right after the release, the other 70% keep a third tick (idle or flush).
                blinkCycle = if (roll < 30) 2 else 3
                blinkEarlyC08 = roll in 30..49

                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                // The away switch rides right behind the C07 — the whole burst leaves on it.
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> lagPhase = blinkTick1(stack)

            2 -> {
                if (lagC09Away >= 0) {
                    // x+2 carries the switch: flush, put the slot back and raise the block.
                    releaseWithPrediction2C09(stack)
                } else {
                    // The C08 is already in the queue: flush only, the release tick belongs to the
                    // previous tick and this one's movement goes out live on the slowed speed.
                    lagFlush()
                    lagBlocking = true
                }
                lagPhase = 0
            }

            else -> lagPhase = 0
        }
    }

    /** x+1 of a Blink round: early-C08 queueing, or the release itself. Returns the next phase. */
    private fun blinkTick1(stack: ItemStack?): Int {
        return when {
            // Prediction2 owns the switch and stays inside the window one more tick.
            lagC09Away >= 0 && blinkEarlyC08 -> {
                lagBlocking = false
                lagC07Queued = false
                2
            }

            // The switch is already queued: flush, put the slot back and raise the block in one go.
            lagC09Away >= 0 -> {
                releaseWithPrediction2C09(stack)
                if (blinkCycle == 2) 0 else 3
            }

            // C08 queued one tick ahead of the flush, behind the movement of x.
            blinkEarlyC08 -> {
                lagQueue(C08PacketPlayerBlockPlacement(stack))
                lagBlocking = true
                lagC07Queued = false
                2
            }

            // Flush the burst, then raise the block outside the queue; the own C03 follows the C08.
            else -> {
                lagFlush()
                sendPacket(C08PacketPlayerBlockPlacement(stack), triggerEvent = false)

                lagBlocking = true
                lagForceRender()

                lagC07Queued = false
                if (blinkCycle == 2) 0 else 3
            }
        }
    }

    private fun tickLegitBlink(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                val roll = nextInt(endExclusive = 100)

                legitBlinkCycle = if (roll < 50) 3 else 4
                legitBlinkLateRelease = roll in 30..49

                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                // The away switch rides right behind the C07 — the whole burst leaves on it.
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> {
                if (legitBlinkLateRelease) {
                    // x+1 stays empty: its movement joins the held burst and leaves ahead of the C08.
                    lagPhase = 2
                } else {
                    legitBlinkRelease(stack)
                    lagPhase = 3
                }
            }

            2 -> {
                legitBlinkRelease(stack)
                lagPhase = 0
            }

            3 -> lagPhase = if (legitBlinkCycle == 3) 0 else 4

            else -> lagPhase = 0
        }
    }

    /**
     * Flush the held burst first, then raise the block outside the queue so the release tick's own
     * C03 follows the C08 instead of being held behind it.
     */
    private fun legitBlinkRelease(stack: ItemStack?) {
        if (lagC09Away >= 0) {
            releaseWithPrediction2C09(stack)
            return
        }

        lagFlush()
        sendPacket(C08PacketPlayerBlockPlacement(stack), triggerEvent = false)

        lagBlocking = true
        lagForceRender()

        lagC07Queued = false
    }

    private fun lagRelease(stack: ItemStack?, nextPhase: Int = 4) {
        if (lagC09Away >= 0) {
            releaseWithPrediction2C09(stack)
            lagPhase = nextPhase
            return
        }

        lagHolding = true
        lagQueue(C08PacketPlayerBlockPlacement(stack))
        lagFlush()

        lagBlocking = true
        lagForceRender()

        lagC07Queued = false
        lagPhase = nextPhase
    }

    /** Prediction2 NoSlow: arm the away switch on the last hold tick of the round. */
    private fun armPrediction2C09() {
        if (NoSlow.prediction2SwordActive) queuePrediction2C09()
    }

    /** Slot switch queued ahead of the last held tick's movement; it flushes one tick later. */
    private fun queuePrediction2C09() {
        val slot = mc.thePlayer?.inventory?.currentItem ?: return

        lagC09Away = (slot + 1) % 9
        lagQueue(C09PacketHeldItemChange(lagC09Away))
    }

    /**
     * Prediction2 NoSlow: the burst carries the away switch, so the last held tick's movement reaches
     * the server on a slot it is not blocking with. The switch back and the C08 leave after the flush,
     * outside the queue, and this release tick deliberately keeps the slowdown off - the block is
     * still up, so the next tick picks the slowdown back up.
     */
    private fun releaseWithPrediction2C09(stack: ItemStack?) {
        lagFlush()

        val local = mc.thePlayer?.inventory?.currentItem ?: 0
        sendPacket(C09PacketHeldItemChange(local), triggerEvent = false)
        sendPacket(C08PacketPlayerBlockPlacement(stack), triggerEvent = false)

        lagC09Away = -1
        lagC07Queued = false
        lagBlocking = false
        lagBlockingResume = true
        lagForceRender()
    }

    private fun lagHoldsBlockAgainstAttack(): Boolean {
        if (!lagProbe || !lagNoAttackWhileBlocking) return false

        if (!lagBlocking) return false
        if (lagHolding && lagC07Queued) return false
        if (universalMode || lag2TicksMode) return nextInt(endExclusive = 100) < lagNoAttackWhileBlockingChance
        return true
    }

    private fun lagForceRender() {
        if (KillAura.blockStatus) return

        lagForcedRender = true
        KillAura.renderBlocking = true
    }

    private fun lagClearRender() {
        lagBlocking = false

        if (!lagForcedRender) return

        lagForcedRender = false
        if (!KillAura.blockStatus) KillAura.renderBlocking = false
    }

    private fun lagFlush() {
        // BlinkS shares this queue - only ever flush one this probe opened.
        if (!lagHolding) return

        lagHolding = false
        // The tick that flushes a round is its release tick, never an idle one.
        lagReleaseTick = lagTickCount

        lagPadBlockBurst()

        BlinkUtils.unblink()

        lagAttackOwners.clear()
    }

    /**
     * Grim's PacketOrderJ cancels a block raised straight out of an attack. Whenever a burst carries
     * a hit and the C08 with no C03 between them, rebuild the right-click pair right in front of it.
     */
    private fun lagPadBlockBurst() {
        val player = mc.thePlayer ?: return

        synchronized(BlinkUtils.packets) {
            val packets = BlinkUtils.packets

            val pads = mutableListOf<Pair<Int, Entity>>()
            var attack: C02PacketUseEntity? = null

            for ((index, packet) in packets.withIndex()) {
                when (packet) {
                    is C03PacketPlayer -> attack = null

                    is C02PacketUseEntity -> if (packet.action == C02PacketUseEntity.Action.ATTACK) attack = packet

                    is C08PacketPlayerBlockPlacement -> {
                        val target = attack?.let { lagAttackOwners[it] }
                        attack = null

                        if (target != null) pads += index to target
                    }
                }
            }

            if (pads.isEmpty()) return

            val rotation = currentRotation
            val lookAt = player.eyes.add(
                getVectorForRotation(
                    rotation?.yaw ?: player.rotationYaw,
                    rotation?.pitch ?: player.rotationPitch
                ) * 6.0
            )

            for ((index, target) in pads.asReversed()) {
                val hitVec = target.hitBox.calculateIntercept(player.eyes, lookAt)?.hitVec
                    ?: target.positionVector.addVector(0.0, target.height.toDouble() / 2.0, 0.0)

                packets.addAll(
                    index,
                    listOf(
                        C02PacketUseEntity(target, hitVec - target.positionVector),
                        C02PacketUseEntity(target, C02PacketUseEntity.Action.INTERACT)
                    )
                )
            }
        }
    }

    private fun lagReset() {
        lagFlush()

        // A round dropped mid-flight may have left the server on the away slot of a Prediction2
        // switch; the queued C09 already went out with the flush.
        if (lagC09Away >= 0) {
            mc.thePlayer?.let {
                sendPacket(C09PacketHeldItemChange(it.inventory.currentItem), triggerEvent = false)
            }
            lagC09Away = -1
        }

        // Same for an idle-tick switch that never reached its POST half.
        if (lagC09Direct >= 0) {
            mc.thePlayer?.let {
                sendPacket(C09PacketHeldItemChange(it.inventory.currentItem), triggerEvent = false)
            }
            lagC09Direct = -1
        }

        lagBlockingResume = false

        // A cycle dropped after its C08 would leave the server holding a block nothing releases.
        if (lagBlocking && !KillAura.blockStatus) {
            sendPacket(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
        }

        lagClearRender()
        lagC07Queued = false
        lagPhase = 0
        lagFullCycle = 4
        lagFullReleaseAt = 1

        lagAttackOwners.clear()
    }

    /**
     * Returns the effective "before" time based on the player's ping.
     */
    private fun effectiveBefore(): Int {
        if (!pingCompensation) return before
        return min(compensationThreshold, ping + 2)
    }
}
