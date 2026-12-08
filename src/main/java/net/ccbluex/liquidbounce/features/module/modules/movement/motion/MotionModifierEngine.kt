/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("TooManyFunctions", "LongMethod", "LongParameterList", "CyclomaticComplexMethod")

package net.ccbluex.liquidbounce.features.module.modules.movement.motion

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MoveEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.util.MathHelper
class MotionModifierEngine(private val owner: Configurable) : MinecraftInstance {

    private val blockJumpInput by owner.boolean("BlockJumpInput", true)
    private val onlyWhileMoving by owner.boolean("OnlyWhileMoving", true)
    private val onlyWhileJumpKeyPressed by owner.boolean("OnlyWhileJumpKeyPressed", false)
    private val onlyInWater by owner.boolean("OnlyInWater", false)
    private val onlyInWeb by owner.boolean("OnlyInWeb", false)
    private val onlyAtLadder by owner.boolean("OnlyAtLadder", false)
    private val waitForDamage by owner.boolean("WaitForDamage", false)

    private val generalGroup = Configurable("General")
    private val selfDamageGroup = Configurable("SelfDamageStart")

    private val rulesByPhase = linkedMapOf<String, PhaseRules>()
    lateinit var selfDamageRuleSettings: MotionModifierRuleSettings
        private set

    private var preUpdateGroundTicks = 0
    private var preUpdateGroundLooped = false
    private var preUpdateAirTicks = 0
    private var preUpdateAirLooped = false
    private var postUpdateGroundTicks = 0
    private var postUpdateGroundLooped = false
    private var postUpdateAirTicks = 0
    private var postUpdateAirLooped = false
    private var moveEntityGroundTicks = 0
    private var moveEntityGroundLooped = false
    private var moveEntityAirTicks = 0
    private var moveEntityAirLooped = false

    private var damageConditionMet = false
    private var initialSelfDamageApplied = false
    private var threeJumpCounter = 0

    data class PhaseRules(
        val motionYLessZero: MotionModifierRuleSettings,
        val motionYHigherZero: MotionModifierRuleSettings,
        val ticksOnGround: LinkedHashMap<Int, MotionModifierRuleSettings>,
        val ticksInAir: LinkedHashMap<Int, MotionModifierRuleSettings>,
    )

    fun initRuleSettings() {
        registerGeneralSettings()
        registerUpdatePhases()
        registerLifecyclePhases()
    }

    private fun registerGeneralSettings() {
        owner.addValue(generalGroup)
        owner.addValue(selfDamageGroup)
        owner.moveValues(
            generalGroup,
            "BlockJumpInput",
            "OnlyWhileMoving",
            "OnlyWhileJumpKeyPressed",
            "OnlyInWater",
            "OnlyInWeb",
            "OnlyAtLadder",
            "WaitForDamage",
        )
        selfDamageRuleSettings = MotionModifierRuleSettings(
            owner, "SelfDamageSavings", selfDamageGroup, MotionModifierRuleSettings.Profile.SELF_DAMAGE_START,
        )
    }

    private fun registerUpdatePhases() {
        val phases = listOf("PreUpdate", "PostUpdate", "MoveEntity")
        val tickGroups = listOf("TicksOnGround" to true, "TicksInAir" to false)
        val motionYNames = listOf("MotionYLessZero", "MotionYHigherZero")

        for (phase in phases) {
            val phaseGroup = Configurable(phase)
            owner.addValue(phaseGroup)

            val motionLess = MotionModifierRuleSettings(
                owner,
                "${motionYNames[0]}$phase",
                phaseGroup,
                MotionModifierRuleSettings.Profile.MOTION_Y_AXIS,
                enableSpeedInAir = phase == "PreUpdate",
            )
            val motionHigher = MotionModifierRuleSettings(
                owner,
                "${motionYNames[1]}$phase",
                phaseGroup,
                MotionModifierRuleSettings.Profile.MOTION_Y_AXIS,
                enableSpeedInAir = phase == "PreUpdate",
            )

            val groundRules = linkedMapOf<Int, MotionModifierRuleSettings>()
            val airRules = linkedMapOf<Int, MotionModifierRuleSettings>()

            for ((tickGroup, _) in tickGroups) {
                val counterGroup = Configurable("$tickGroup$phase")
                phaseGroup.addValue(counterGroup)
                val map = if (tickGroup == "TicksOnGround") groundRules else airRules
                map[-1] = MotionModifierRuleSettings(
                    owner, "$tickGroup$phase", counterGroup, MotionModifierRuleSettings.Profile.TICK_COUNTER,
                )
                for (tick in 0 until 60) {
                    val tickGroupConfigurable = Configurable("Tick${tick}$tickGroup$phase")
                    counterGroup.addValue(tickGroupConfigurable)
                    val includeSpeedInAir = phase == "PreUpdate" && tickGroup == "TicksInAir"
                    map[tick] = MotionModifierRuleSettings(
                        owner,
                        "Tick${tick}$tickGroup$phase",
                        tickGroupConfigurable,
                        MotionModifierRuleSettings.Profile.TICK_RULE,
                        enableSpeedInAir = includeSpeedInAir,
                    )
                }
            }

            rulesByPhase[phase] = PhaseRules(motionLess, motionHigher, groundRules, airRules)
        }
    }

    private fun registerLifecyclePhases() {
        for (lifecycle in listOf("OnEnable", "OnDisable")) {
            val lifecycleGroup = Configurable(lifecycle)
            owner.addValue(lifecycleGroup)
            val settings = MotionModifierRuleSettings(
                owner,
                lifecycle,
                lifecycleGroup,
                MotionModifierRuleSettings.Profile.LIFECYCLE,
                lifecycleDefaultEdit = lifecycle == "OnEnable",
            )
            rulesByPhase[lifecycle] = PhaseRules(
                settings,
                settings,
                linkedMapOf(-1 to settings),
                linkedMapOf(-1 to settings),
            )
        }
    }

    fun onEnable() {
        preUpdateAirTicks = -1
        preUpdateGroundTicks = -1
        postUpdateAirTicks = -1
        postUpdateGroundTicks = -1
        moveEntityAirTicks = -1
        moveEntityGroundTicks = -1
        moveEntityAirLooped = false
        preUpdateAirLooped = false
        postUpdateAirLooped = false
        moveEntityGroundLooped = false
        postUpdateGroundLooped = false
        preUpdateGroundLooped = false
        damageConditionMet = !waitForDamage
        initialSelfDamageApplied = false
        threeJumpCounter = 0
        applyLifecyclePhaseRule("OnEnable")
    }

    fun onDisable() {
        mc.timer.timerSpeed = 1f
        mc.thePlayer?.speedInAir = 0.02f
        applyLifecyclePhaseRule("OnDisable")
    }

    fun onPreUpdate() {
        val player = mc.thePlayer ?: return

        if (shouldApplyInitialSelfDamage(player)) {
            applySelfDamage(selfDamageRuleSettings)
            initialSelfDamageApplied = true
        }

        if (player.hurtTime != 0 || !waitForDamage) {
            damageConditionMet = true
        }

        if (!shouldProcess()) return
        applyUpdatePhase("PreUpdate")
    }

    fun onPostUpdate() {
        val player = mc.thePlayer ?: return

        if (selfDamageRuleSettings.selfDamageModeValue() == "3Jump") {
            threeJumpCounter = SelfDamageHelper.handleThreeJump(player, threeJumpCounter)
            initialSelfDamageApplied = true
        }

        if (!shouldProcess()) return
        applyUpdatePhase("PostUpdate")
    }

    fun onMoveEntity(event: MoveEvent) {
        if (!shouldProcess()) return
        val phase = rulesByPhase["MoveEntity"] ?: return
        if (event.y < 0.0) {
            applyMoveEntityRule(phase.motionYLessZero, event)
        } else {
            applyMoveEntityRule(phase.motionYHigherZero, event)
        }
        applyMoveEntityTickRules(phase, event)
    }

    fun onMoveInput(event: MovementInputEvent) {
        val input = event.originalInput
        if (blockJumpInput) {
            input.jump = false
        }
        if (!damageConditionMet &&
            selfDamageRuleSettings.blockMovementInput!!.get() &&
            selfDamageRuleSettings.selfDamageModeValue() == "3Jump"
        ) {
            input.moveStrafe = 0f
            input.moveForward = 0f
            input.jump = false
        }
    }

    fun onSendPacket(event: PacketEvent) {
        if (event.eventType != EventState.SEND) return
        if (selfDamageRuleSettings.selfDamageModeValue() != "3Jump" || threeJumpCounter >= 4) return
        val packet = event.packet
        if (packet is C03PacketPlayer) {
            SelfDamageHelper.spoofThreeJumpOutgoing(packet, threeJumpCounter)
        }
    }

    fun onPlayerTickPre(event: PlayerTickEvent) {
        if (event.state != EventState.PRE) return
        if (!damageConditionMet &&
            selfDamageRuleSettings.selfDamageModeValue() == "3Jump" &&
            threeJumpCounter < 4
        ) {
            event.cancelEvent()
        }
    }

    private fun shouldProcess(): Boolean {
        val player = mc.thePlayer ?: return false
        if (onlyWhileMoving && !player.isMoving) return false
        if (onlyWhileJumpKeyPressed && !mc.gameSettings.keyBindJump.isKeyDown) return false
        if (onlyInWeb && !player.isInWeb) return false
        if (onlyInWater && !player.isInWater) return false
        if (onlyAtLadder && !player.isOnLadder) return false
        if (!damageConditionMet) return false
        return true
    }

    private fun applyUpdatePhase(phaseName: String) {
        val player = mc.thePlayer ?: return
        val phase = rulesByPhase[phaseName] ?: return
        if (player.motionY < 0.0) {
            applyUpdateRule(phase.motionYLessZero)
        } else {
            applyUpdateRule(phase.motionYHigherZero)
        }
        if (player.onGround) {
            preOrPostGroundTick(phase)
        } else {
            preOrPostAirTick(phase)
        }
    }

    private fun preOrPostGroundTick(phase: PhaseRules) {
        if (phase == rulesByPhase["PreUpdate"]) {
            bumpGroundTick(
                phase,
                { preUpdateGroundTicks },
                { preUpdateGroundTicks = it },
                { preUpdateGroundLooped },
                { preUpdateGroundLooped = it },
                { preUpdateAirTicks = -1 },
            )
            return
        }
        if (phase == rulesByPhase["PostUpdate"]) {
            bumpGroundTick(
                phase,
                { postUpdateGroundTicks },
                { postUpdateGroundTicks = it },
                { postUpdateGroundLooped },
                { postUpdateGroundLooped = it },
                { postUpdateAirTicks = -1 },
            )
        }
    }

    private fun preOrPostAirTick(phase: PhaseRules) {
        if (phase == rulesByPhase["PreUpdate"]) {
            bumpAirTick(
                phase,
                { preUpdateAirTicks },
                { preUpdateAirTicks = it },
                { preUpdateAirLooped },
                { preUpdateAirLooped = it },
                { preUpdateGroundTicks = -1 },
            )
            return
        }
        if (phase == rulesByPhase["PostUpdate"]) {
            bumpAirTick(
                phase,
                { postUpdateAirTicks },
                { postUpdateAirTicks = it },
                { postUpdateAirLooped },
                { postUpdateAirLooped = it },
                { postUpdateGroundTicks = -1 },
            )
        }
    }

    private fun bumpGroundTick(
        phase: PhaseRules,
        read: () -> Int,
        write: (Int) -> Unit,
        readLoop: () -> Boolean,
        writeLoop: (Boolean) -> Unit,
        resetOpposite: () -> Unit,
    ) {
        var ticks = read()
        val airMeta = phase.ticksInAir[-1] ?: return
        if (airMeta.resetAtOppositeState!!.get()) {
            resetOpposite()
        }
        ticks++
        if (ticks >= 0) {
            val groundMeta = phase.ticksOnGround[-1] ?: return
            val range = groundMeta.resetTicksAt!!.get()
            if (ticks.toFloat() > range.endInclusive || (ticks.toFloat() < range.start && readLoop())) {
                ticks = range.start.toInt().coerceAtLeast(0)
                writeLoop(true)
            }
            applyUpdateRule(phase.ticksOnGround[ticks])
        }
        write(ticks)
    }

    private fun bumpAirTick(
        phase: PhaseRules,
        read: () -> Int,
        write: (Int) -> Unit,
        readLoop: () -> Boolean,
        writeLoop: (Boolean) -> Unit,
        resetOpposite: () -> Unit,
    ) {
        var ticks = read()
        val groundMeta = phase.ticksOnGround[-1] ?: return
        if (groundMeta.resetAtOppositeState!!.get()) {
            resetOpposite()
        }
        ticks++
        if (ticks >= 0) {
            val airMeta = phase.ticksInAir[-1] ?: return
            val range = airMeta.resetTicksAt!!.get()
            if (ticks.toFloat() > range.endInclusive || (ticks.toFloat() < range.start && readLoop())) {
                ticks = range.start.toInt().coerceAtLeast(0)
                writeLoop(true)
            }
            applyUpdateRule(phase.ticksInAir[ticks])
        }
        write(ticks)
    }

    private fun applyMoveEntityTickRules(phase: PhaseRules, event: MoveEvent) {
        val player = mc.thePlayer ?: return
        if (player.onGround) {
            var ticks = ++moveEntityGroundTicks
            if (phase.ticksInAir[-1]?.resetAtOppositeState?.get() == true) {
                moveEntityAirTicks = -1
            }
            if (ticks >= 0) {
                val meta = phase.ticksOnGround[-1] ?: return
                val range = meta.resetTicksAt!!.get()
                if (ticks.toFloat() > range.endInclusive || (ticks.toFloat() < range.start && moveEntityGroundLooped)) {
                    ticks = range.start.toInt().coerceAtLeast(0)
                    moveEntityGroundLooped = true
                }
                moveEntityGroundTicks = ticks
                applyMoveEntityRule(phase.ticksOnGround[ticks], event)
            }
        } else {
            var ticks = ++moveEntityAirTicks
            if (phase.ticksOnGround[-1]?.resetAtOppositeState?.get() == true) {
                moveEntityGroundTicks = -1
            }
            if (ticks >= 0) {
                val meta = phase.ticksInAir[-1] ?: return
                val range = meta.resetTicksAt!!.get()
                if (ticks.toFloat() > range.endInclusive || (ticks.toFloat() < range.start && moveEntityAirLooped)) {
                    ticks = range.start.toInt().coerceAtLeast(0)
                    moveEntityAirLooped = true
                }
                moveEntityAirTicks = ticks
                applyMoveEntityRule(phase.ticksInAir[ticks], event)
            }
        }
    }

    private fun applyLifecyclePhaseRule(name: String) {
        val phase = rulesByPhase[name] ?: return
        applyUpdateRule(phase.motionYLessZero)
    }

    private fun applyUpdateRule(settings: MotionModifierRuleSettings?) {
        settings ?: return
        val player = mc.thePlayer ?: return
        if (!settings.editTickEnabled()) return
        if (!passesRuleFilters(settings)) return

        val strafe = MathHelper.clamp_float(settings.strafePercentage!!.get(), 0f, 100f)
        if (settings.jump!!.get()) player.tryJump()
        applySelfDamage(settings)

        val speedInAirToggle = settings.editSpeedInAir
        if (speedInAirToggle?.get() == true) {
            player.speedInAir = settings.speedInAir!!.get().sample()
        } else if (speedInAirToggle != null && settings.editTickEnabled()) {
            player.speedInAir = 0.02f
        }

        if (settings.spoofGround!!.get()) player.onGround = true

        if (settings.editStaticY!!.get()) {
            player.motionY = settings.staticY!!.get().sample().toDouble()
        }
        if (settings.editStaticXZ!!.get()) {
            val speed = settings.staticXZ!!.get().sample()
            if (strafe == 0f) {
                MovementUtils.speed = speed
            } else {
                MovementUtils.strafe(speed, strength = (strafe / 100f).toDouble())
            }
        }
        if (settings.editAddY!!.get()) {
            player.motionY += settings.addY!!.get().sample().toDouble()
        }
        if (settings.editAddXZ!!.get()) {
            addMotion(settings.addXZ!!.get().sample().toDouble(), applyToEvent = false)
        }
        if (settings.editMultiplyY!!.get()) {
            player.motionY *= settings.multiplyY!!.get().sample().toDouble()
        }
        if (settings.editMultiplyXZ!!.get()) {
            val factor = settings.multiplyXZ!!.get().sample().toDouble()
            player.motionX *= factor
            player.motionZ *= factor
        }
        if (settings.editTimerSpeed!!.get()) {
            mc.timer.timerSpeed = settings.timerSpeed!!.get().sample().coerceAtLeast(0.01f)
        }
        if (strafe > 0f) {
            MovementUtils.strafe(strength = (strafe / 100f).toDouble())
        }
    }

    private fun applyMoveEntityRule(settings: MotionModifierRuleSettings?, event: MoveEvent) {
        settings ?: return
        val player = mc.thePlayer ?: return
        if (!settings.editTickEnabled()) return
        if (!passesRuleFilters(settings)) return

        val strafe = MathHelper.clamp_float(settings.strafePercentage!!.get(), 0f, 100f)
        if (settings.editStaticY!!.get()) {
            event.y = settings.staticY!!.get().sample().toDouble()
        }
        if (settings.jump!!.get()) player.tryJump()
        applySelfDamage(settings)
        if (settings.spoofGround!!.get()) player.onGround = true
        if (settings.editStaticXZ!!.get()) {
            val speed = settings.staticXZ!!.get().sample().toDouble()
            if (strafe == 0f) {
                setMoveSpeed(event, speed)
            } else {
                MovementUtils.strafe(speed.toFloat(), moveEvent = event, strength = (strafe / 100f).toDouble())
            }
        }
        if (settings.editAddY!!.get()) {
            event.y += settings.addY!!.get().sample().toDouble()
        }
        if (settings.editAddXZ!!.get()) {
            addMotion(settings.addXZ!!.get().sample().toDouble(), applyToEvent = true, event = event)
        }
        if (settings.editMultiplyY!!.get()) {
            event.y *= settings.multiplyY!!.get().sample().toDouble()
        }
        if (settings.editMultiplyXZ!!.get()) {
            val factor = settings.multiplyXZ!!.get().sample().toDouble()
            event.x *= factor
            event.z *= factor
        }
        if (settings.editTimerSpeed!!.get()) {
            mc.timer.timerSpeed = settings.timerSpeed!!.get().sample().coerceAtLeast(0.01f)
        }
        if (strafe > 0f) {
            MovementUtils.strafe(moveEvent = event, strength = strafe / 100.0)
        }
    }

    private fun passesRuleFilters(settings: MotionModifierRuleSettings): Boolean {
        val player = mc.thePlayer ?: return false
        if (settings.notWhileKB!!.get() && player.hurtTime > 0) return false
        if (settings.onlyInWeb!!.get() && !player.isInWeb) return false
        if (settings.onlyInWater!!.get() && !player.isInWater) return false
        if (settings.onlyAtLadder!!.get() && !player.isOnLadder) return false
        return true
    }

    private fun applySelfDamage(settings: MotionModifierRuleSettings) {
        val player = mc.thePlayer ?: return
        val mode = settings.selfDamageModeValue()
        if (mode == "None") return
        SelfDamageHelper.apply(
            player,
            SelfDamageHelper.Options(
                mode = mode,
                motion = settings.motion?.get()?.toDouble() ?: 0.0,
                loops = settings.loops?.get() ?: 0,
                yAddInLoopFirst = settings.yAddInLoopFirst?.get()?.toDouble() ?: 0.0,
                secondPacket = settings.secondPacket?.get() == true,
                yAddInLoopSecond = settings.yAddInLoopSecond?.get()?.toDouble() ?: 0.0,
                finishPacket = settings.finishPacket?.get() == true,
                yAddFinish = settings.yAddFinish?.get()?.toDouble() ?: 0.0,
                setPositionYAdd = settings.setPositionYAdd?.get()?.toDouble() ?: 0.0,
            ),
        )
    }

    private fun shouldApplyInitialSelfDamage(player: net.minecraft.client.entity.EntityPlayerSP): Boolean {
        if (initialSelfDamageApplied) return false
        if (selfDamageRuleSettings.selfDamageModeValue() == "3Jump") return false
        if (!player.onGround && selfDamageRuleSettings.onlyOnGround!!.get()) return false
        return true
    }

    private fun setMoveSpeed(event: MoveEvent, speed: Double) {
        val player = mc.thePlayer ?: return
        MovementUtils.setSpeed(event, speed, player.movementInput.moveForward, player.movementInput.moveStrafe, player.rotationYaw)
    }

    private fun addMotion(amount: Double, applyToEvent: Boolean, event: MoveEvent? = null) {
        val player = mc.thePlayer ?: return
        val yaw = Math.toRadians(player.rotationYaw.toDouble())
        val dx = -kotlin.math.sin(yaw) * amount
        val dz = kotlin.math.cos(yaw) * amount
        if (applyToEvent && event != null) {
            event.x += dx
            event.z += dz
        } else {
            player.motionX += dx
            player.motionZ += dz
        }
    }

    private fun ClosedFloatingPointRange<Float>.sample(): Float {
        val low = start
        val high = endInclusive
        if (low >= high) return low
        return (low + Math.random().toFloat() * (high - low))
    }
}
