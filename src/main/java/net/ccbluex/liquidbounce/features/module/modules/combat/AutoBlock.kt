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
@Suppress("TooManyFunctions", "LargeClass")
object AutoBlock : Module("AutoBlock", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val mode                  by choices("Mode", arrayOf("Attack", "Damage", "Damage2", "LagFull", "Universal", "Lag2Ticks", "Blink", "Blink2", "Test", "Cloverpixel"), "Damage")
        .describe("How to block attacks. Damage2: the same block timing as Damage, but the window is a single HurtTime value, with its own Damage2PingCompensation exactly like Damage's PingCompensation. LagFull: a lag probe that holds your own hits and replays them on a fixed schedule, keeping the block up for most of the cycle. Universal: the same lag-based probe with a randomized cycle. Lag2Ticks: a faster probe that mostly re-blocks within one or two ticks. Blink: a two/three tick probe that releases on the tick after the re-blink, or queues the C08 one tick early so it leaves in front of the next tick's movement. Blink2: configurable-length blink that enqueues the C08 ahead of the release tick's C03 and flushes right after it, with optional humanized timing and extra block ticks. Test: four-tick Universal variant with three fixed layouts. Cloverpixel: 60% a five-tick cycle flushing C08 on x3; 40% the four-tick cycle flushing on x2.")
    private val delay                 by int("Delay", 10, 0..20) { !lagProbe && mode != "Damage2" }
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
    private val pingTicksOffset by int("PingTicksOffset", 2, 1..2, "ticks") {
        (mode == "Damage" && pingCompensation) || (mode == "Damage2" && damage2PingCompensation)
    }.describe("Ticks added to the ping-derived window in the ping formula (pingTicks + offset).")
    private val leftClickPressed      by boolean("LeftClickPressed", true)
        .describe("Only block when left mouse button is pressed.")
    private val rightClickPressed     by boolean("RightClickPressed", false)
        .describe("Only run AutoBlock while the right mouse button is held. Gates the module only - it never stops you from attacking.")

    // ── Lag probe options ──────────────────────────────────────────────

    private val lag2TicksNoX3 by boolean("Lag2TicksNoX3", false) { mode == "Lag2Ticks" }
        .describe("Remove the idle tick after the 25% branch's release (x+3), shortening that cycle to 3 ticks.")

    private val blinkNoCycle2 by boolean("BlinkNoCycle2", false) { mode == "Blink" }
        .describe("Remove the 30% two-tick cycle. Those rounds keep their normal (non-early) release and become ordinary three-tick cycles, leaving 80% normal / 20% early.")

    private val blink2Lag by intRange("Blink2Lag", 3..5, 2..20, "ticks") { mode == "Blink2" }
        .describe("Blink2: min..max lag length in ticks, rolled per round.")
    private val blink2Humanize by boolean("Blink2Humanize", false) { mode == "Blink2" }
        .describe("Blink2: occasionally shorten the hold by one tick and extend the gap between x0 (flush) and x1 (re-blink) with live block ticks.")
    private val blink2HumanizeChance by int("Blink2HumanizeChance", 50, 0..100, "%") {
        mode == "Blink2" && blink2Humanize
    }.describe("Blink2: chance that a round uses the humanized timing.")
    private val blink2BlockTicks by int("Blink2BlockTicks", 2, 0..20, "ticks") {
        mode == "Blink2" && blink2Humanize
    }.describe("Blink2: live block ticks after a humanized round.")
    private val blink2BlockTicks2Chance by int("Blink2BlockTicks2Chance", 50, 0..100, "%") {
        mode == "Blink2" && blink2Humanize
    }.describe("Blink2: chance to use the second block-tick duration after a humanized round.")
    private val blink2BlockTicks2 by int("Blink2BlockTicks2", 4, 0..20, "ticks") {
        mode == "Blink2" && blink2Humanize
    }.describe("Blink2: second block-tick duration after a humanized round.")

    private val blink2IdleHurtTime by boolean("Blink2IdleHurtTime", false) { mode == "Blink2" }
        .describe("Blink2: after a blink round finishes, sometimes skip starting the next round and leave a plain non-blink tick while the target's hurtTime is in range.")
    private val blink2IdleChance by int("Blink2IdleChance", 50, 0..100, "%") {
        mode == "Blink2" && blink2IdleHurtTime
    }.describe("Blink2: chance to leave a plain non-blink tick instead of starting the next round.")
    private val blink2IdleHurtTimeMin by int("Blink2IdleHurtTimeMin", 0, 0..10) {
        mode == "Blink2" && blink2IdleHurtTime
    }.describe("Blink2: minimum target hurtTime for a plain non-blink tick.")
    private val blink2IdleHurtTimeMax by int("Blink2IdleHurtTimeMax", 10, 0..10) {
        mode == "Blink2" && blink2IdleHurtTime
    }.describe("Blink2: maximum target hurtTime for a plain non-blink tick.")

    private val lagNoAttackWhileBlocking by boolean("NoAttackWhileBlocking", true) { lagProbe }
        .describe("Drop a click instead of sending it in front of the cycle's release C07.")

    private val lagNoAttackWhileBlockingChance by int("NoAttackWhileBlockingChance", 100, 0..100) {
        (mode == "Universal" || mode == "Lag2Ticks" || mode == "Test") && lagNoAttackWhileBlocking
    }.describe("Percent of those clicks actually dropped in Universal/Lag2Ticks/Test. The rest go out live.")

    init {
        group("General", "Mode", "Delay", "Hold", "Range", "PingTicksOffset")
        group("Damage", "OnlyWhenHurt", "Before", "PingCompensation", "CompensationThreshold")
        group("Damage2", "HurtTime", "Damage2PingCompensation", "Damage2CompensationThreshold")
        group("Input", "LeftClickPressed", "RightClickPressed")
        group("LagProbe", "NoAttackWhileBlocking", "NoAttackWhileBlockingChance", "Lag2TicksNoX3", "BlinkNoCycle2",
            "Blink2Lag", "Blink2Humanize", "Blink2HumanizeChance", "Blink2BlockTicks", "Blink2BlockTicks2Chance", "Blink2BlockTicks2",
            "Blink2IdleHurtTime", "Blink2IdleChance", "Blink2IdleHurtTimeMin", "Blink2IdleHurtTimeMax")
    }

    private val lagFullMode: Boolean
        get() = mode == "LagFull"

    private val universalMode: Boolean
        get() = mode == "Universal"

    private val testMode: Boolean
        get() = mode == "Test"

    private val cloverpixelMode: Boolean
        get() = mode == "Cloverpixel"

    private val lag2TicksMode: Boolean
        get() = mode == "Lag2Ticks"

    private val blinkMode: Boolean
        get() = mode == "Blink"

    private val blink2Mode: Boolean
        get() = mode == "Blink2"

    /** Damage/Damage2 share the same key-press blocking path; only the hurt-time trigger differs. */
    private val damageMode: Boolean
        get() = mode == "Damage" || mode == "Damage2"

    private val lagProbe: Boolean
        get() = lagFullMode || universalMode || testMode || cloverpixelMode || lag2TicksMode || blinkMode || blink2Mode

    private val canBlock: Boolean
        get() = canClick && canItemBlock()
    private val physicalBlock: Boolean
        get() = GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)
    private val ping: Int
        get() = mc.thePlayer?.run { getPing().toTicks() } ?: 0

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

    private var blink2Holding = false
    private var blink2Elapsed = 0
    private var blink2Target = 3
    private var blink2PendingBlockTicks = 0
    private var blink2BlockTicksLeft = 0
    private var blink2FlushPending = false
    private var blink2RoundDone = false

    /** LagFull round length in ticks (3 or 4) and the tick that releases the C08 (1 = x+1, 2 = x+2). */
    private var lagFullCycle = 4
    private var lagFullReleaseAt = 1

    private var testBranch = 0
    private var cloverpixelBranch = 0
    private var testPostFlush = 0

    private var lagC07Queued = false

    private var lagC09Away = -1
    private var lagBlockingResume = false


    private var lagC09Direct = -1

    /** Tick stamp of the last release, so the release tick itself is not handled as an idle tick. */
    private var lagTickCount = 0
    private var lagReleaseTick = -1


    val lagCycleActive: Boolean
        get() = handleEvents() && (lagHolding || lagBlocking || lagBlockingResume)


    val rightClickPressedActive: Boolean
        get() = handleEvents() && rightClickPressed

    /** AutoBlock-owned block-render signal; the render mixins read this instead of KillAura. */
    val renderBlocking: Boolean
        get() = handleEvents() && lagForcedRender

    private var lagAttackTarget: Entity? = null

    private val lagAttackOwners = IdentityHashMap<Packet<*>, Entity>()

    override val tag
        get() = when (mode) {
            "LagFull" -> "LagFull"
            "Universal" -> "Universal"
            "Test" -> "Test"
            "Cloverpixel" -> "Cloverpixel"
            "Lag2Ticks" -> "Lag2Ticks"
            "Blink" -> "Blink"
            "Blink2" -> "Blink2"
            "Damage2" -> "Damage2"
            else -> "${hold * 50L}"
        }

    override fun onDisable() {
        timer.reset()

        lagReset()

        if (isBlocking && !physicalBlock) {
            mc.gameSettings.keyBindUseItem.pressed = false
        }

        isBlocking = false
    }

    private fun conditionsMet(): Boolean {
        val leftOk  = !leftClickPressed  || GameSettings.isKeyDown(mc.gameSettings.keyBindAttack)
        val rightOk = !rightClickPressed || GameSettings.isKeyDown(mc.gameSettings.keyBindUseItem)
        return leftOk && rightOk
    }

    private fun hasTargetInRange(): Boolean = entitiesInRange.isNotEmpty()

    private fun shouldBlockByHurtTime(): Boolean {
        val player = mc.thePlayer ?: return false
        val hrt = player.hurtResistantTime

        if (hrt <= 0) return !onlyWhenHurt

        return hrt <= (player.maxHurtResistantTime / 2) + effectiveBefore()
    }

    private fun shouldBlockByHurtTimeDamage2(): Boolean {
        val player = mc.thePlayer ?: return false
        if (player.hurtResistantTime <= 0) return false
        return player.hurtTime <= damage2Window()
    }

    private fun damage2Window(): Int {
        if (!damage2PingCompensation) return hurtTimeDamage2
        return min(damage2CompensationThreshold, ping + pingTicksOffset)
    }

    private fun shouldBlockByHurt(): Boolean =
        if (mode == "Damage2") shouldBlockByHurtTimeDamage2() else shouldBlockByHurtTime()

    // ── Post-swing block (AttackEvent) ──────────────────────────────────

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

    val onTick = handler<GameTickEvent> {
        if (!damageMode) return@handler

        if (mc.thePlayer == null) return@handler
        if (isBlocking || KillAura.blockStatus) return@handler
        if (mode == "Damage" && !timer.hasTimePassed(delay * 50L)) return@handler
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

        val stillValid = canItemBlock() &&
            (!damageMode || hasTargetInRange())

        if (timer.hasTimeElapsed(hold * 50L) || !stillValid) {
            isBlocking = false
            timer.reset()
        }

        if (!physicalBlock) {
            mc.gameSettings.keyBindUseItem.pressed = isBlocking
        }
    }

    // ── Lag probe tick ──────────────────────────────────────────────────

    val onLagProbeTick = handler<GameTickEvent> {
        if (!lagProbe) {
            if (lagHolding || lagBlocking || lagForcedRender) lagReset()
            return@handler
        }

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
            testMode -> tickTest(player.heldItem)
            cloverpixelMode -> tickCloverpixel(player.heldItem)
            blinkMode -> tickBlink(player.heldItem)
            blink2Mode -> tickBlink2(player.heldItem)
        }

        // An idle tick: the queue is closed and the block is still up. Give the C03 that is about
        // to leave its own away-switch half; the POST half (see [onLagPostMotion]) cuts back.
        tickIdlePrediction2(player)
    }

    // In memory of LagTest: the fixed five-tick lag probe with the C07 at the head of every round.
    private fun tickIdlePrediction2(player: net.minecraft.client.entity.EntityPlayerSP) {
        if (lagC09Direct >= 0 || lagHolding || !lagBlocking) return
        if (lagReleaseTick == lagTickCount) return
        if (!NoSlow.prediction2SwordActive) return

        val away = (player.inventory.currentItem + 1) % 9
        sendPacket(C09PacketHeldItemChange(away), triggerEvent = false)
        lagC09Direct = away
    }


    val onLagPostMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.POST) return@handler

        val pendingFlush = testPostFlush
        if (pendingFlush != 0) {
            testPostFlush = 0
            lagFlush()
            if (pendingFlush == 1) {
                if (lagC09Away >= 0) {
                    mc.thePlayer?.let { sendPacket(C09PacketHeldItemChange(it.inventory.currentItem), triggerEvent = false) }
                    lagC09Away = -1
                }
                lagC07Queued = false
            } else {
                lagBlocking = true
                lagForceRender()
                lagC07Queued = false
            }
        }

        if (lagC09Direct < 0) return@handler

        val player = mc.thePlayer ?: return@handler

        lagC09Direct = -1
        sendPacket(C09PacketHeldItemChange(player.inventory.currentItem), triggerEvent = false)
        player.heldItem?.let { sendPacket(C08PacketPlayerBlockPlacement(it), triggerEvent = false) }
    }


    val shouldCancelVanillaRightClick: Boolean
        get() = handleEvents() && lagProbe && rightClickPressed &&
            mc.thePlayer?.heldItem?.item is ItemSword

    val onLagPacket = handler<PacketEvent> { event ->
        if (!lagProbe || event.isCancelled) return@handler

        if (event.eventType == EventState.RECEIVE) {
            if (event.packet is S08PacketPlayerPosLook && lagHolding) {
                lagFlush()
                blink2FlushPending = false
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

        if (blink2FlushPending && packet is C03PacketPlayer) {
            completeBlink2Flush()
        }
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

    private fun lag2TickHeld(stack: ItemStack?) {
        when (lag2Cycle) {
            2 -> lagRelease(stack, 0)
            3 -> lagRelease(stack, 2)
            else -> lagPhase = 2
        }
    }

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

    /**
     * Test: four-tick Universal variant.
     *  - 40%  x C07 | x+1 empty | x+2 C08 queued before C03, post-motion flush | x+3 empty
     *  - 35%  x C07 | x+1 post-motion flush | x+2 C08 before C03 | x+3 empty
     *  - 25%  x C07 | x+1 pre-motion flush and C08 | x+2 empty | x+3 empty
     */
    @Suppress("CyclomaticComplexMethod")
    private fun tickTest(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                val roll = nextInt(endExclusive = 100)
                testBranch = when {
                    roll < 40 -> 0
                    roll < 75 -> 1
                    else -> 2
                }

                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> when (testBranch) {
                1 -> {
                    testPostFlush = 1
                    lagPhase = 2
                }

                2 -> lagRelease(stack, 2)

                else -> lagPhase = 2
            }

            2 -> when (testBranch) {
                0 -> {
                    if (lagC09Away >= 0) {
                        lagQueue(C09PacketHeldItemChange(mc.thePlayer?.inventory?.currentItem ?: 0))
                        lagC09Away = -1
                    }
                    lagQueue(C08PacketPlayerBlockPlacement(stack))
                    lagBlocking = true
                    lagC07Queued = false
                    testPostFlush = 2
                    lagPhase = 3
                }

                1 -> {
                    sendPacket(C08PacketPlayerBlockPlacement(stack), triggerEvent = false)
                    lagBlocking = true
                    lagC07Queued = false
                    lagPhase = 3
                }

                else -> lagPhase = 3
            }

            else -> lagPhase = 0
        }
    }

    private fun targetHurtTime(): Int =
        (KillAura.target ?: (lagAttackTarget as? EntityLivingBase) ?: entitiesInRange.firstOrNull())?.hurtTime ?: 0


    private fun tickCloverpixel(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                cloverpixelBranch = if (nextInt(endExclusive = 100) < 60) 0 else 1

                lagHolding = true
                lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                armPrediction2C09()
                lagBlocking = false
                lagC07Queued = true
                lagPhase = 1
            }

            1 -> lagPhase = 2

            2 -> {
                if (cloverpixelBranch == 1) {
                    releaseCloverpixel(stack)
                    lagPhase = 3
                } else {
                    lagPhase = 3
                }
            }

            3 -> {
                if (cloverpixelBranch == 0) {
                    releaseCloverpixel(stack)
                    lagPhase = 4
                } else {
                    lagPhase = 0
                }
            }

            4 -> lagPhase = 0

            else -> lagPhase = 0
        }
    }

    private fun releaseCloverpixel(stack: ItemStack?) {
        if (lagC09Away >= 0) {
            lagQueue(C09PacketHeldItemChange(mc.thePlayer?.inventory?.currentItem ?: 0))
            lagC09Away = -1
        }
        lagQueue(C08PacketPlayerBlockPlacement(stack))
        lagBlocking = true
        lagC07Queued = false
        testPostFlush = 2
    }

 
    private fun tickBlink(stack: ItemStack?) {
        when (lagPhase) {
            0 -> {
                val roll = nextInt(endExclusive = 100)

                // Default: 30% ends right after the release (cycle2), 30..49 (20%) queues the C08
                // one tick early, 50..99 (50%) is the normal three-tick round. With BlinkNoCycle2
                // the two-tick slot folds into the ordinary three-tick round, so 80% normal / 20%
                // early and every round keeps a third tick.
                blinkCycle = if (roll < 30 && !blinkNoCycle2) 2 else 3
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
                    // x+2 carries the switch: flush, put the slot back and raise the block. The C08
                    // leaves outside the queue here, so it needs the pad in front of it as well.
                    releaseWithPrediction2C09(stack, padDirectC08 = true)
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
                releaseWithPrediction2C09(stack, padDirectC08 = true)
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
            // The burst leaves without a C08, so Grim's pad has to follow it out right here.
            else -> {
                val trailing = lagTrailingAttack()
                lagFlush()
                lagPadDirectC08(trailing)
                sendPacket(C08PacketPlayerBlockPlacement(stack), triggerEvent = false)

                lagBlocking = true
                lagForceRender()

                lagC07Queued = false
                if (blinkCycle == 2) 0 else 3
            }
        }
    }


    private fun tickBlink2(stack: ItemStack?) {
        if (blink2FlushPending) {
            completeBlink2Flush()
            return
        }

        if (blink2Holding) {
            blink2Elapsed++
            if (blink2Elapsed >= blink2Target - 1) {
                beginBlink2Flush(stack)
            }
            return
        }

        // Extended block ticks live between x0 (flush) and x1 (re-blink).
        if (blink2BlockTicksLeft > 0) {
            blink2BlockTicksLeft--
            return
        }

        if (blink2IdleHurtTime && blink2RoundDone) {
            val low = minOf(blink2IdleHurtTimeMin, blink2IdleHurtTimeMax)
            val high = maxOf(blink2IdleHurtTimeMin, blink2IdleHurtTimeMax)
            if (targetHurtTime() in low..high && rollChance(blink2IdleChance)) {
                return
            }
        }

        startBlink2Round()
    }

    private fun startBlink2Round() {
        val lagTicks = blink2Lag.random()
        var target = lagTicks
        var extraBlockTicks = 0

        if (blink2Humanize && rollChance(blink2HumanizeChance)) {
            target = maxOf(1, lagTicks - 1)
            extraBlockTicks = if (rollChance(blink2BlockTicks2Chance)) blink2BlockTicks2 else blink2BlockTicks
        }

        blink2Target = target
        blink2Elapsed = 0
        blink2PendingBlockTicks = extraBlockTicks
        blink2Holding = true

        lagHolding = true
        lagQueue(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
        armPrediction2C09()
        lagBlocking = false
        lagC07Queued = true
    }

    private fun beginBlink2Flush(stack: ItemStack?) {
        blink2Holding = false
        lagHolding = true
        lagBlocking = true
        lagQueue(C08PacketPlayerBlockPlacement(stack))
        lagC07Queued = false
        blink2FlushPending = true
        blink2BlockTicksLeft = blink2PendingBlockTicks
        blink2PendingBlockTicks = 0
    }

    private fun completeBlink2Flush() {
        if (!blink2FlushPending) return

        blink2FlushPending = false
        blink2RoundDone = true
        val away = lagC09Away
        val blockTicks = blink2BlockTicksLeft
        lagFlush()

        blink2BlockTicksLeft = blockTicks
        lagBlocking = true
        lagForceRender()
        lagC07Queued = false

        if (away >= 0) {
            mc.thePlayer?.let { sendPacket(C09PacketHeldItemChange(it.inventory.currentItem), triggerEvent = false) }
            lagC09Away = -1
        }
    }

    private fun rollChance(percent: Int): Boolean =
        percent >= 100 || (percent > 0 && nextInt(endExclusive = 100) < percent)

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


    private fun releaseWithPrediction2C09(stack: ItemStack?, padDirectC08: Boolean = false) {
        val trailing = if (padDirectC08) lagTrailingAttack() else null

        lagFlush()

        val local = mc.thePlayer?.inventory?.currentItem ?: 0
        sendPacket(C09PacketHeldItemChange(local), triggerEvent = false)
        lagPadDirectC08(trailing)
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
        if (universalMode || lag2TicksMode || testMode) return nextInt(endExclusive = 100) < lagNoAttackWhileBlockingChance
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

        testPostFlush = 0

        blink2Holding = false
        blink2Elapsed = 0
        blink2PendingBlockTicks = 0
        blink2BlockTicksLeft = 0
        blink2FlushPending = false
        blink2RoundDone = false
    }

    /**
     * Grim's PacketOrderJ cancels a block raised straight out of an attack. Whenever a burst carries
     * a hit and the C08 with no C03 between them, rebuild the right-click pair right in front of it.
     */
    private fun lagPadBlockBurst() {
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

            for ((index, target) in pads.asReversed()) {
                packets.addAll(index, lagPadPair(target))
            }
        }
    }

    /**
     * The hit a C08 sent outside the queue would land right after, or null when the held burst
     * already ends with a C03. Called before the flush, while the burst and its owners still exist.
     */
    private fun lagTrailingAttack(): Entity? = synchronized(BlinkUtils.packets) {
        var attack: C02PacketUseEntity? = null

        for (packet in BlinkUtils.packets) {
            when (packet) {
                is C03PacketPlayer -> attack = null

                is C02PacketUseEntity -> if (packet.action == C02PacketUseEntity.Action.ATTACK) attack = packet
            }
        }

        attack?.let { lagAttackOwners[it] }
    }

    /** Grim's right-click pair, sent after the flush and right before the C08 that follows it. */
    private fun lagPadDirectC08(target: Entity?) {
        if (target == null) return

        for (packet in lagPadPair(target)) {
            sendPacket(packet, triggerEvent = false)
        }
    }

    /** The two C02s that make Grim read a re-block as a right-click pair instead of a hit follow-up. */
    private fun lagPadPair(target: Entity): List<C02PacketUseEntity> {
        val player = mc.thePlayer ?: return emptyList()

        val rotation = currentRotation
        val lookAt = player.eyes.add(
            getVectorForRotation(
                rotation?.yaw ?: player.rotationYaw,
                rotation?.pitch ?: player.rotationPitch
            ) * 6.0
        )
        val hitVec = target.hitBox.calculateIntercept(player.eyes, lookAt)?.hitVec
            ?: target.positionVector.addVector(0.0, target.height.toDouble() / 2.0, 0.0)

        return listOf(
            C02PacketUseEntity(target, hitVec - target.positionVector),
            C02PacketUseEntity(target, C02PacketUseEntity.Action.INTERACT)
        )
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
        testBranch = 0
        cloverpixelBranch = 0
        testPostFlush = 0

        lagAttackOwners.clear()
    }

    /**
     * Returns the effective "before" time based on the player's ping.
     */
    private fun effectiveBefore(): Int {
        if (!pingCompensation) return before
        return min(compensationThreshold, ping + pingTicksOffset)
    }
}
