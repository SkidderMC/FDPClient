/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.FDPClient.hud
import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.timerrange.TimerRangeV2Engine
import net.ccbluex.liquidbounce.features.module.modules.combat.timerrange.TimerRangeV3Engine
import net.ccbluex.liquidbounce.features.module.modules.player.Reach
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Notification
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Type
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.BlinkUtils
import net.ccbluex.liquidbounce.utils.client.EntityLookup
import net.ccbluex.liquidbounce.utils.client.PacketUtils
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawEntityBox
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawPlatform
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.searchCenter
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.point.PointTracker
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.Packet
import net.minecraft.network.play.client.C07PacketPlayerDigging
import net.minecraft.network.play.client.C12PacketUpdateSign
import net.minecraft.network.play.client.C19PacketResourcePackStatus
import net.minecraft.network.play.server.S06PacketUpdateHealth
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.network.play.server.S27PacketExplosion
import java.awt.Color

object TimerRange : Module("TimerRange", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private var playerTicks = 0
    private var smartTick = 0
    private var cooldownTick = 0
    private var randomRange = 0f

    private val packets = mutableListOf<Packet<*>>()
    private val packetsReceived = mutableListOf<Packet<*>>()
    private var blinked = false

    // Condition to confirm
    private var shouldReset = false
    private var confirmTick = false
    private var confirmStop = false

    // Condition to prevent getting timer speed stuck
    private var confirmAttack = false

    private val timerBoostMode by choices("TimerMode", arrayOf("Normal", "Smart", "Modern", "V2", "V3"), "Modern")
    private val pointTracker = PointTracker().also { addValues(it.values) }
    private val usePointTracker by boolean("UsePointTracker", false)
        .describe("Which timer-range algorithm to use.")

    private val ticksValue by int("Ticks", 10, 1..20)
        .describe("How many ticks the timer effect lasts.")

    // Min & Max Boost Delay Settings
    private val timerBoostValue by float("TimerBoost", 1.5f, 0.01f..35f)
        .describe("Timer speed during the boost phase.")
    private val boostDelay by floatRange("BoostDelay", 0.5f..0.55f, 0.1f..1f)
        .describe("Progress fraction range for the boost phase.")

    // Min & Max Charged Delay Settings
    private val timerChargedValue by float("TimerCharged", 0.45f, 0.05f..5f)
        .describe("Timer speed during the charged phase.")
    private val chargedDelay by floatRange("ChargedDelay", 0.75f..0.9f, 0.1f..1.0f)
        .describe("Progress fraction range for the charged phase.")

    // Normal Mode Settings
    private val rangeValue by float("Range", 3.5f, 1f..5f) { timerBoostMode == "Normal" }
        .describe("Attack range for Normal mode.")
    private val cooldownTickValue by int("CooldownTick", 10, 1..50) { timerBoostMode == "Normal" }
        .describe("Cooldown ticks between boosts in Normal mode.")

    // Smart & Modern Mode Range
    private val range by floatRange("MinMaxRange", 2.5f..3f, 2f..8f) { timerBoostMode != "Normal" }
        .describe("Attack distance range for Smart and Modern modes.")

    private val scanRange by float("ScanRange", 8f, 2f..12f) { timerBoostMode != "Normal" }.onChange { _, new ->
        new.coerceAtLeast(range.endInclusive)
    }

    // Min & Max Tick Delay
    private val tickDelay by intRange("TickDelay", 30..60, 1..200) { timerBoostMode != "Normal" }
        .describe("Tick delay range between timer effects.")

    // Blink Option
    private val blink by boolean("Blink", false)
        .describe("Hold packets while the timer effect runs.")

    // Prediction Settings
    private val predictClientMovement by int("PredictClientMovement", 2, 0..5)
        .describe("How many ticks of your movement to predict.")
    private val predictEnemyPosition by float("PredictEnemyPosition", 1.5f, -1f..2f)
        .describe("How far ahead to predict the enemy position.")

    private val maxAngleDifference by float("MaxAngleDifference", 5f, 5f..90f) { timerBoostMode == "Modern" }
        .describe("Max view angle off the target to still trigger.")

    // Distance-gated speed scaling (layered on top of the tick progression)
    // Defaults keep the effective timer identical to the existing behavior.
    private val distanceToStartWorking by float("DistanceToStartWorking", 100f, 0f..500f)
        .describe("Only apply the timer when a target is within this.")
    private val distanceToSpeedUp by float("DistanceToSpeedUp", 100f, 0f..500f)
        .describe("Use in-range speed when closer than this.")
    private val inRangeSpeed by float("InRangeSpeed", 1f, 0.1f..10f)
        .describe("Timer speed scale when within speed-up distance.")
    private val normalSpeed by float("NormalSpeed", 1f, 0.1f..10f)
        .describe("Timer speed scale when outside speed-up distance.")

    // Mark Option
    private val markMode by choices("Mark", arrayOf("Off", "Box", "Platform"), "Off") { timerBoostMode == "Modern" }
        .describe("How to highlight the nearby target.")
    private val outline by boolean("Outline", false) { timerBoostMode == "Modern" && markMode == "Box" }
        .describe("Draw an outline around the marker box.")

    // Optional
    private val onWeb by boolean("OnWeb", false)
        .describe("Allow the timer effect while in cobwebs.")
    private val onLiquid by boolean("onLiquid", false)
        .describe("Allow the timer effect while in liquid.")
    private val onForwardOnly by boolean("OnForwardOnly", true)
        .describe("Only count as moving when going straight forward.")
    private val resetOnlagBack by boolean("ResetOnLagback", false)
        .describe("Reset the timer when the server lags you back.")
    private val resetOnKnockback by boolean("ResetOnKnockback", false)
        .describe("Reset the timer when you take knockback.")
    private val chatDebug by boolean("ChatDebug", true) { resetOnlagBack || resetOnKnockback }
        .describe("Print timer reset events to chat.")
    private val notificationDebug by boolean("NotificationDebug", false) { resetOnlagBack || resetOnKnockback }
        .describe("Show a notification on timer reset events.")

    private val v2DynamicLagTicks by boolean("DynamicLagTicks", true) { timerBoostMode == "V2" }
    private val v2LagTickDiff by int("LagTickDiff", 3, 0..10) { timerBoostMode == "V2" && v2DynamicLagTicks }
    private val v2LagTicks by int("LagTicks", 1, 0..10) { timerBoostMode == "V2" && !v2DynamicLagTicks }
    private val v2TimerTicks by int("TimerTicks", 5, 1..10) { timerBoostMode == "V2" }
    private val v2MaxTargetHurtTime by int("MaxTargetHurttime", 3, 0..10) { timerBoostMode == "V2" }
    private val v2DelayValue = int("Delay", 500, 0..4000, suffix = "ms") { timerBoostMode == "V2" }
    private val v2Delay by v2DelayValue
    private val v2Correct by boolean("Correct", false) { timerBoostMode == "V2" }
    private val v2Dynamic by boolean("Dynamic", true) { timerBoostMode == "V2" }
    private val v2OnlyOnGround by boolean("OnlyOnGround", false) { timerBoostMode == "V2" }
    private val v2NotInLiquid by boolean("NotInLiquid", false) { timerBoostMode == "V2" }
    private val v2FixMode by choices("FixMode", arrayOf("None", "Fix1", "Fix2"), "None") { timerBoostMode == "V2" }
    private val v2Extreme by boolean("Extreme", false) { timerBoostMode == "V2" }
    private val v2OnlyKillAura by boolean("OnlyWhileKillAura", true) { timerBoostMode == "V2" }
    private val v2PreAimRange by float("PreAimRange", 4f, 0f..15f) { timerBoostMode == "V2" && !v2OnlyKillAura }
    private val v2Debug by boolean("Debug", false) { timerBoostMode == "V2" }.subjective()

    private val v3BlinkTicks by int("BlinkTicks", 2, 0..10) { timerBoostMode == "V3" }
    private val v3TimerTicks by int("TimerTicksV3", 5, 1..10) { timerBoostMode == "V3" }
    private val v3MaxTargetHurtTime by int("MaxTargetHurttimeV3", 3, 0..10) { timerBoostMode == "V3" }
    private val v3Correct by boolean("CorrectV3", false) { timerBoostMode == "V3" }
    private val v3Dynamic by boolean("DynamicV3", true) { timerBoostMode == "V3" }
    private val v3Debug by boolean("DebugV3", false) { timerBoostMode == "V3" }.subjective()

    private val v2Engine = TimerRangeV2Engine()
    private val v3Engine = TimerRangeV3Engine()

    private val entities by EntityLookup<EntityLivingBase>()
        .filter { isSelected(it, true) }
        .filter { entity ->
            Backtrack.runWithNearestTrackedDistance(entity) {
                val distance = mc.thePlayer.getDistanceToEntityBox(entity)

                when (timerBoostMode.lowercase()) {
                    "normal" -> distance <= rangeValue
                    "smart", "modern" -> distance <= scanRange + randomRange
                    else -> false
                }
            }
        }

    private val modesGroup = Configurable("Modes")
    private val rangeGroup = Configurable("Range")
    private val timerGroup = Configurable("Timer")
    private val predictionGroup = Configurable("Prediction")
    private val lagbackGroup = Configurable("Lagback")
    private val conditionsGroup = Configurable("Conditions")
    private val renderGroup = Configurable("Render")
    private val v2Group = Configurable("V2")
    private val v3Group = Configurable("V3")

    init {
        moveValues(modesGroup, "TimerMode", "UsePointTracker", "Ticks")

        moveValues(rangeGroup,
            "Range", "MinMaxRange", "CooldownTick", "ScanRange", "TickDelay", "MaxAngleDifference")

        moveValues(timerGroup,
            "TimerBoost", "BoostDelay", "TimerCharged", "ChargedDelay",
            "DistanceToStartWorking", "DistanceToSpeedUp", "InRangeSpeed", "NormalSpeed")

        moveValues(predictionGroup,
            "PredictClientMovement", "PredictEnemyPosition", "Extrapolation", "Resolution")

        moveValues(lagbackGroup,
            "Blink", "ResetOnLagback", "ResetOnKnockback", "ChatDebug", "NotificationDebug")

        moveValues(conditionsGroup, "OnWeb", "onLiquid", "OnForwardOnly")

        moveValues(renderGroup, "Mark", "Outline")

        moveValues(v2Group,
            "DynamicLagTicks", "LagTickDiff", "LagTicks", "TimerTicks", "MaxTargetHurttime",
            "Correct", "Dynamic", "OnlyOnGround", "NotInLiquid", "FixMode", "Extreme",
            "OnlyWhileKillAura", "PreAimRange", "Debug")
        // "Delay" is ambiguous at module root: the point tracker also exposes a group with that name.
        // Move only the V2 leaf, otherwise V2 ends up with two siblings called "Delay".
        v2Group.addValue(v2DelayValue)
        moveValues(v3Group,
            "BlinkTicks", "TimerTicksV3", "MaxTargetHurttimeV3", "CorrectV3", "DynamicV3", "DebugV3")

        addValues(listOf(
            modesGroup, rangeGroup, timerGroup, predictionGroup, lagbackGroup,
            conditionsGroup, renderGroup, v2Group, v3Group,
        ))
    }

    private fun v2Settings() = TimerRangeV2Engine.Settings(
        dynamicLagTicks = v2DynamicLagTicks,
        lagTickDiff = v2LagTickDiff,
        lagTicks = v2LagTicks,
        timerTicks = v2TimerTicks,
        maxTargetHurtTime = v2MaxTargetHurtTime,
        cooldownMs = v2Delay,
        correct = v2Correct,
        dynamic = v2Dynamic,
        onlyOnGround = v2OnlyOnGround,
        notInLiquid = v2NotInLiquid,
        fixMode = v2FixMode,
        extreme = v2Extreme,
        onlyWhileKillAura = v2OnlyKillAura,
        preAimRange = v2PreAimRange,
        debug = v2Debug,
    )

    private fun v3Settings() = TimerRangeV3Engine.Settings(
        blinkTicks = v3BlinkTicks,
        timerTicks = v3TimerTicks,
        maxTargetHurtTime = v3MaxTargetHurtTime,
        correct = v3Correct,
        dynamic = v3Dynamic,
        debug = v3Debug,
    )

    override fun onDisable() {
        v2Engine.onDisable()
        v3Engine.onDisable()
        mc.timer.timerSpeed = 1f
        shouldResetTimer()
        BlinkUtils.unblink()

        smartTick = 0
        cooldownTick = 0
        playerTicks = 0

        shouldReset = false
        blinked = false

        confirmTick = false
        confirmStop = false
        confirmAttack = false
    }

    /**
     * Attack event (Normal & Smart Mode)
     */
    val onGameTickExtra = handler<GameTickEvent> {
        when (timerBoostMode) {
            "V2" -> v2Engine.onGameTick(v2Settings())
            "V3" -> v3Engine.onGameTick(v3Settings())
        }
    }

    val onPlayerTickExtra = handler<PlayerTickEvent> { event ->
        when (timerBoostMode) {
            "V2" -> v2Engine.onPlayerTick(event, v2Settings())
            "V3" -> v3Engine.onPlayerTick(event, v3Settings())
        }
    }

    val onAttack = handler<AttackEvent> { event ->
        if (timerBoostMode == "V2" || timerBoostMode == "V3") return@handler
        val player = mc.thePlayer ?: return@handler

        if (event.targetEntity !is EntityLivingBase && playerTicks >= 1) {
            shouldResetTimer()
            return@handler
        } else {
            confirmAttack = true
        }

        val targetEntity = event.targetEntity ?: return@handler
        val entityDistance = targetEntity.let { player.getDistanceToEntityBox(it) }
        val randomTickDelay = tickDelay.random()
        val shouldReturn = Backtrack.runWithNearestTrackedDistance(targetEntity) { !updateDistance(targetEntity) }

        if (shouldReturn || (player.isInWeb && !onWeb) || (player.isInLiquid && !onLiquid)) {
            return@handler
        }

        smartTick++
        cooldownTick++

        val shouldSlowed = when (timerBoostMode) {
            "Normal" -> cooldownTick >= cooldownTickValue && entityDistance <= rangeValue
            "Smart" -> smartTick >= randomTickDelay && entityDistance <= randomRange
            else -> false
        }

        if (shouldSlowed && confirmAttack) {
            if (updateDistance(targetEntity)) {
                confirmAttack = false
                playerTicks = ticksValue
                cooldownTick = 0
                smartTick = 0
            }
        } else {
            shouldResetTimer()
        }
    }

    /**
     * Move event (Modern Mode)
     */
    val onMove = handler<MoveEvent> {
        if (timerBoostMode == "V2" || timerBoostMode == "V3") return@handler
        val player = mc.thePlayer ?: return@handler

        if (timerBoostMode != "Modern") return@handler

        val nearbyEntity = getNearestEntityInRange() ?: return@handler

        val randomTickDelay = tickDelay.random()

        val shouldReturn = Backtrack.runWithNearestTrackedDistance(nearbyEntity) { !updateDistance(nearbyEntity) }

        if (shouldReturn || (player.isInWeb && !onWeb) || (player.isInLiquid && !onLiquid)) {
            return@handler
        }

        if (isPlayerMoving()) {
            smartTick++

            if (smartTick >= randomTickDelay) {
                confirmTick = true
                smartTick = 0
            }
        } else {
            smartTick = 0
        }

        if (isPlayerMoving() && !confirmStop) {
            if (player.isLookingOn(nearbyEntity, maxAngleDifference.toDouble())) {
                val entityDistance = player.getDistanceToEntityBox(nearbyEntity)
                if (confirmTick && entityDistance in randomRange..range.endInclusive) {
                    if (updateDistance(nearbyEntity)) {
                        playerTicks = ticksValue
                        confirmTick = false
                    }
                }
            } else {
                shouldResetTimer()
            }
        } else {
            shouldResetTimer()
        }
    }

    private fun updateDistance(entity: Entity): Boolean {
        val player = mc.thePlayer ?: return false

        val prediction = entity.currPos.subtract(entity.prevPos).times(2 + predictEnemyPosition.toDouble())

        val boundingBox = entity.hitBox.offset(prediction)
        val (currPos, oldPos) = player.currPos to player.prevPos

        val simPlayer = SimulatedPlayer.fromClientPlayer(player.movementInput)

        repeat(predictClientMovement + 1) {
            simPlayer.tick()
        }

        player.setPosAndPrevPos(simPlayer.pos)

        val distance = if (usePointTracker) {
            pointTracker.findBestPoint(entity, player.eyes, currentRotation)
        } else searchCenter(
            boundingBox,
            outborder = false,
            predict = true,
            lookRange = if (timerBoostMode == "Normal") rangeValue else randomRange,
            attackRange = if (Reach.handleEvents()) Reach.combatReach else 3f,
        )

        if (distance == null) {
            player.setPosAndPrevPos(currPos, oldPos)
            return false
        }

        player.setPosAndPrevPos(currPos, oldPos)

        return true
    }

    /**
     * Motion event
     * (Resets player speed when less/more than target distance)
     */
    val onMotion = handler<MotionEvent> { event ->
        if (blink && event.eventState == EventState.POST) {
            synchronized(packetsReceived) {
                PacketUtils.schedulePacketProcess(packetsReceived)
            }
            packetsReceived.clear()
        }
    }

    /**
     * World Event
     * (Clear packets on disconnect)
     */
    val onWorld = handler<WorldEvent> { event ->
        if (blink && event.worldClient == null) {
            packets.clear()
            packetsReceived.clear()
        }
    }

    /**
     * Update event
     */
    val onUpdate = handler<UpdateEvent> {
        if (timerBoostMode == "V2" || timerBoostMode == "V3") return@handler
        // Randomize the timer & charged delay a bit, to bypass some AntiCheat
        val timerBoost = boostDelay.random()
        val charged = chargedDelay.random()

        if (mc.thePlayer != null && mc.theWorld != null) {
            randomRange = range.random()
        }

        // Distance gate: only apply the timer effect when a target is within working range.
        // Default working range is large, so by default this never suppresses the effect.
        val player = mc.thePlayer
        val targetDistance = player?.let { p -> getNearestEntityInRange()?.let { p.getDistanceToEntityBox(it) } }

        if (playerTicks <= 0 || confirmStop || (targetDistance != null && targetDistance > distanceToStartWorking)) {
            shouldResetTimer()

            if (blink && blinked) {
                BlinkUtils.unblink()
                blinked = false
            }

            return@handler
        }

        val tickProgress = playerTicks.toDouble() / ticksValue.toDouble()
        val playerSpeed = when {
            tickProgress < timerBoost -> timerBoostValue
            tickProgress < charged -> timerChargedValue
            else -> 1f
        }

        // Distance-based speed scale: closer than DistanceToSpeedUp uses InRangeSpeed,
        // otherwise NormalSpeed. Both default to 1.0, so the effective speed is unchanged.
        val distanceScale = when {
            targetDistance == null -> 1f
            targetDistance <= distanceToSpeedUp -> inRangeSpeed
            else -> normalSpeed
        }

        val speedAdjustment = if (playerSpeed >= 0) playerSpeed * distanceScale else 1f + ticksValue - playerTicks
        val adjustedTimerSpeed = maxOf(speedAdjustment, 0f)

        mc.timer.timerSpeed = adjustedTimerSpeed

        playerTicks--
    }

    /**
     * Render event (Mark)
     */
    val onRender3D = handler<Render3DEvent> {
        val player = mc.thePlayer ?: return@handler

        if (timerBoostMode.lowercase() != "modern") return@handler

        getNearestEntityInRange()?.let { nearbyEntity ->
            val entityDistance = player.getDistanceToEntityBox(nearbyEntity)

            if (entityDistance > scanRange) return@let

            val color = if (player.isLookingOn(nearbyEntity, maxAngleDifference.toDouble())) {
                Color(37, 126, 255, 70)
            } else {
                Color(210, 60, 60, 70)
            }

            if (markMode != "Off") {
                when (markMode) {
                    "Box" -> drawEntityBox(nearbyEntity, color, outline)
                    "Platform" -> drawPlatform(nearbyEntity, color)
                }
            }
        }
    }

    /**
     * Check if player is moving
     */
    private fun isPlayerMoving(): Boolean {
        return if (!onForwardOnly) mc.thePlayer?.isMoving == true else {
            mc.thePlayer?.moveForward != 0f && mc.thePlayer?.moveStrafing == 0f
        }
    }

    /**
     * Find the nearest entity in range.
     */
    private fun getNearestEntityInRange(): Entity? {
        val player = mc.thePlayer ?: return null
        return entities.minByOrNull { player.getDistanceToEntityBox(it) }
    }

    /**
     * Separate condition to make it cleaner
     */
    private fun shouldResetTimer() {
        val nearestEntity = getNearestEntityInRange()

        if (nearestEntity == null || nearestEntity.isDead) {
            if (!shouldReset) {
                mc.timer.timerSpeed = 1f
                shouldReset = true
            }
        } else {
            if (!shouldReset && mc.timer.timerSpeed != 1f) {
                mc.timer.timerSpeed = 1f
                shouldReset = true
            } else {
                shouldReset = false
            }
        }
    }

    /**
     * Reset Timer on Lagback & Knockback.
     */
    val onPacket = handler<PacketEvent> { event ->
        val packet = event.packet

        if (mc.thePlayer == null || mc.thePlayer.isDead) return@handler

        when (timerBoostMode) {
            "V2" -> {
                v2Engine.onPacket(event, v2Settings())
                return@handler
            }
            "V3" -> {
                v3Engine.onPacket(event)
                return@handler
            }
        }

        if (blink) {
            if (playerTicks > 0 && !blinked) {
                BlinkUtils.blink(packet, event, sent = false, receive = true)
                blinked = true
            }

            if (blink && blinked) {
                when (packet) {
                    // Flush on doing/getting action.
                    is S08PacketPlayerPosLook, is C07PacketPlayerDigging, is C12PacketUpdateSign, is C19PacketResourcePackStatus -> {
                        BlinkUtils.unblink()
                        return@handler
                    }

                    // Flush on explosion
                    is S27PacketExplosion -> {
                        if (packet.field_149153_g != 0f || packet.field_149152_f != 0f || packet.field_149159_h != 0f) {
                            BlinkUtils.unblink()
                            return@handler
                        }
                    }

                    // Flush on damage
                    is S06PacketUpdateHealth -> {
                        if (packet.health < mc.thePlayer.health) {
                            BlinkUtils.unblink()
                            return@handler
                        }
                    }
                }
            }
        }

        // Check for lagback
        if (resetOnlagBack && packet is S08PacketPlayerPosLook) {
            shouldResetTimer()

            if (shouldReset) {
                if (chatDebug) {
                    chat("Lagback Received | Timer Reset")
                }
                if (notificationDebug) {
                    hud.addNotification(Notification("Lagback Received | Timer Reset", "!!!", Type.INFO, 100))
                }

                shouldReset = false
            }
        }

        // Check for knockback
        if (resetOnKnockback && packet is S12PacketEntityVelocity && mc.thePlayer?.entityId == packet.entityID) {
            shouldResetTimer()

            if (shouldReset) {
                if (chatDebug) {
                    chat("Knockback Received | Timer Reset")
                }
                if (notificationDebug) {
                    hud.addNotification(Notification("Knockback Received | Timer Reset", "!!!", Type.INFO, 100))
                }

                shouldReset = false
            }
        }
    }

    /**
     * HUD Tag
     */
    override val tag
        get() = timerBoostMode
}
