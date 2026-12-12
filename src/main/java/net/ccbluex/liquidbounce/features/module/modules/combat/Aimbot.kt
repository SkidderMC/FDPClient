/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.event.MouseRotationEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.player.Reach
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.isFaced
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.performAngleChange
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.rotationDifference
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.searchCenter
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.toRotation
import net.ccbluex.liquidbounce.utils.rotation.point.PointTracker
import net.ccbluex.liquidbounce.utils.rotation.AlwaysRotationSettings
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.entity.Entity
import net.minecraft.util.MathHelper
import java.util.*
import kotlin.math.abs
import kotlin.math.atan

object Aimbot : Module(
    "Aimbot",
    Category.COMBAT,
    Category.SubCategory.COMBAT_LEGIT,
    legacyNames = arrayOf("AimAssist"),
) {

    private val mode by choices("Mode", arrayOf("Rotate", "Assist"), "Rotate")
        .describe("Rotate turns your view onto the target, Assist only nudges your mouse toward it.")
    private val range by float("Range", 4.4F, 1F..10F)
        .describe("Max distance to aim at a target.")
    private val horizontalAim by boolean("HorizontalAim", true)
        .describe("Adjust yaw to track the target.")
    private val verticalAim by boolean("VerticalAim", true)
        .describe("Adjust pitch to track the target.")
    private val generateSpotBasedOnDistance by boolean(
        "GenerateSpotBasedOnDistance", false
    ) { horizontalAim || verticalAim }
        .describe("Pick aim spot scaled by distance to target.")
    private val predictClientMovement by int("PredictClientMovement", 2, 0..5)
        .describe("Ticks of your own movement to predict ahead.")
    private val predictEnemyPosition by float("PredictEnemyPosition", 1.5f, -1f..2f)
        .describe("How far ahead to predict the enemy position.")

    private val highestBodyPointToTargetValue = choices(
        "HighestBodyPointToTarget", arrayOf("Head", "Body", "Feet"), "Head"
    ) {
        verticalAim
    }.onChange { _, new ->
        val newPoint = RotationUtils.BodyPoint.fromString(new)
        val lowestPoint = RotationUtils.BodyPoint.fromString(lowestBodyPointToTarget)
        val coercedPoint = RotationUtils.coerceBodyPoint(newPoint, lowestPoint, RotationUtils.BodyPoint.HEAD)
        coercedPoint.displayName
    }

    private val highestBodyPointToTarget: String by highestBodyPointToTargetValue

    private val lowestBodyPointToTargetValue = choices(
        "LowestBodyPointToTarget", arrayOf("Head", "Body", "Feet"), "Feet"
    ) {
        verticalAim
    }.onChange { _, new ->
        val newPoint = RotationUtils.BodyPoint.fromString(new)
        val highestPoint = RotationUtils.BodyPoint.fromString(highestBodyPointToTarget)
        val coercedPoint = RotationUtils.coerceBodyPoint(newPoint, RotationUtils.BodyPoint.FEET, highestPoint)
        coercedPoint.displayName
    }

    private val lowestBodyPointToTarget: String by lowestBodyPointToTargetValue

    private val horizontalBodySearchRange by floatRange("HorizontalBodySearchRange", 0f..1f, 0f..1f) { horizontalAim }
        .describe("Horizontal span of the target body to search.")

    private val fov by float("FOV", 180F, 1F..180F) { mode == "Rotate" }
        .describe("Field of view in which targets are valid.")
    private val lock by boolean("Lock", true) { mode == "Rotate" && (horizontalAim || verticalAim) }
        .describe("Keep locking onto the target instead of assisting.")
    private val onClick by boolean("OnClick", false) { horizontalAim || verticalAim }
        .describe("Only aim while attacking.")
        .apply { aliases("OnlyWhileClicking") }
    private val jitter by boolean("Jitter", false)
        .describe("Add small random shake to rotations.")
    private val yawJitterMultiplier by float("JitterYawMultiplier", 1f, 0.1f..2.5f)
        .describe("Strength of the yaw jitter.")
    private val pitchJitterMultiplier by float("JitterPitchMultiplier", 1f, 0.1f..2.5f)
        .describe("Strength of the pitch jitter.")
    private val center by boolean("Center", false)
        .describe("Aim at the center of the target hitbox.")
    private val headLock by boolean("Headlock", false) { center && lock }
        .describe("Lock aim onto the target head.")
    private val headLockBlockHeight by float("HeadBlockHeight", -1f, -2f..0f) { headLock && center && lock }
        .describe("Vertical offset applied to the head lock.")
    private val breakBlocks by boolean("BreakBlocks", true) { mode == "Rotate" }
        .describe("Allow aiming while breaking blocks.")

    private val assistHorizontalFov by float("HorizontalFOV", 90f, 1f..180f) { mode == "Assist" }
        .describe("Max angle to the target for the assist to engage.")
    private val assistVerticalFov by float("VerticalFOV", 90f, 1f..180f) { mode == "Assist" }
        .describe("Max pitch gap to the target for the assist to engage.")
    private val horizontalStrength by float("HorizontalStrength", 0.35f, 0.05f..1f) { mode == "Assist" && horizontalAim }
        .describe("Share of the yaw gap added to each mouse movement.")
    private val verticalStrength by float("VerticalStrength", 0.35f, 0.05f..1f) { mode == "Assist" && verticalAim }
        .describe("Share of the pitch gap added to each mouse movement.")
    private val throughWalls by boolean("ThroughWalls", false) { mode == "Assist" }
        .describe("Assist toward targets behind walls.")

    private val pointTracker = PointTracker().also { addValues(it.values) }
    private val usePointTracker by boolean("UsePointTracker", false) { horizontalAim || verticalAim }
    // AlwaysRotationSettings keeps rotationsActive true after Rotations is excluded; a plain
    // exclude leaves the delegate reading false and dead-hides the whole settings tree.
    private val rotationOptions = AlwaysRotationSettings(this) { horizontalAim || verticalAim }.apply {
        applyServerSideValue.excludeWithState(false)
        keepRotationValue.excludeWithState(false)
        resetTicksValue.excludeWithState(1)
    }

    private val clickTimer = MSTimer()

    private val aimGroup = Configurable("Aim")
    private val rotationsGroup = Configurable("Rotations")
    private val aimPointGroup = Configurable("AimPoint")
    private val predictionGroup = Configurable("Prediction")
    private val jitterGroup = Configurable("Jitter")
    private val assistGroup = Configurable("Assist")

    init {
        moveValues(aimGroup,
            "Mode", "Range", "FOV", "HorizontalAim", "VerticalAim", "Lock", "OnClick", "BreakBlocks")

        rotationOptions.nestInto(rotationsGroup)

        moveValues(aimPointGroup,
            "HighestBodyPointToTarget", "LowestBodyPointToTarget", "HorizontalBodySearchRange",
            "Center", "Headlock", "HeadBlockHeight", "UsePointTracker", "Extrapolation", "Resolution")

        moveValues(predictionGroup,
            "GenerateSpotBasedOnDistance", "PredictClientMovement", "PredictEnemyPosition")

        moveValues(jitterGroup, "Jitter", "JitterYawMultiplier", "JitterPitchMultiplier")

        moveValues(assistGroup,
            "HorizontalFOV", "VerticalFOV", "HorizontalStrength", "VerticalStrength", "ThroughWalls")

        listOf(rotationsGroup, aimPointGroup, predictionGroup, jitterGroup).forEach { group ->
            group.setSupport { it && mode == "Rotate" }
        }

        addValues(listOf(
            aimGroup, rotationsGroup, aimPointGroup, predictionGroup, jitterGroup, assistGroup
        ))
    }

    val onMouseRotation = handler<MouseRotationEvent> { event ->
        if (mode != "Assist" || onClick && !mc.gameSettings.keyBindAttack.isKeyDown) return@handler
        val player = mc.thePlayer ?: return@handler
        val target = findAssistTarget(player) ?: return@handler

        val targetRotation = searchCenter(
            bb = target.hitBox,
            outborder = false,
            predict = true,
            lookRange = range,
            attackRange = range,
            throughWallsRange = if (throughWalls) range else 0f,
        ) ?: return@handler
        val currentRotation = player.rotation
        if (rotationDifference(targetRotation, currentRotation) > assistHorizontalFov) return@handler
        if (abs(targetRotation.pitch - currentRotation.pitch) > assistVerticalFov) return@handler

        if (horizontalAim) {
            val yawGap = MathHelper.wrapAngleTo180_float(targetRotation.yaw - currentRotation.yaw)
            event.cursorDeltaX += yawGap * horizontalStrength / 0.15
        }
        if (verticalAim) {
            event.cursorDeltaY += (targetRotation.pitch - currentRotation.pitch) * verticalStrength / 0.15
        }
    }

    val onMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.POST || mode != "Rotate") return@handler

        val player = mc.thePlayer ?: return@handler
        val world = mc.theWorld ?: return@handler

        // Clicking delay
        if (mc.gameSettings.keyBindAttack.isKeyDown) clickTimer.reset()

        if (onClick && (clickTimer.hasTimePassed(150) || !mc.gameSettings.keyBindAttack.isKeyDown && AutoClicker.handleEvents())) {
            return@handler
        }

        // Search for the best enemy to target
        val entity = world.loadedEntityList.filter {
            Backtrack.runWithNearestTrackedDistance(it) {
                isSelected(
                    it,
                    true
                ) && player.canEntityBeSeen(it) && player.getDistanceToEntityBox(it) <= range && rotationDifference(it) <= fov
            }
        }.minByOrNull { player.getDistanceToEntityBox(it) } ?: return@handler

        // Should it always keep trying to lock on the enemy or just try to assist you?
        if (!lock && isFaced(entity, range.toDouble())) return@handler

        val random = Random()

        if (Backtrack.runWithNearestTrackedDistance(entity) { !findRotation(entity) }) return@handler

        // Jitter
        // Some players do jitter on their mouses causing them to shake around. This is trying to simulate this behavior.
        if (jitter) {
            if (random.nextBoolean()) {
                player.fixedSensitivityYaw += ((random.nextGaussian() - 0.5f) * yawJitterMultiplier).toFloat()
            }

            if (random.nextBoolean()) {
                player.fixedSensitivityPitch += ((random.nextGaussian() - 0.5f) * pitchJitterMultiplier).toFloat()
            }
        }
    }

    private fun findAssistTarget(player: Entity): Entity? {
        val world = mc.theWorld ?: return null
        return world.loadedEntityList
            .filter { isSelected(it, true) && player.getDistanceToEntityBox(it) <= range }
            .minByOrNull { player.getDistanceToEntityBox(it) }
    }

    private fun findRotation(entity: Entity): Boolean {
        val player = mc.thePlayer ?: return false

        if (mc.playerController.isHittingBlock && breakBlocks) {
            return false
        }

        val prediction = entity.currPos.subtract(entity.prevPos).times(2 + predictEnemyPosition.toDouble())

        val boundingBox = entity.hitBox.offset(prediction)
        val (currPos, oldPos) = player.currPos to player.prevPos

        val simPlayer = SimulatedPlayer.fromClientPlayer(RotationUtils.modifiedInput)

        simPlayer.rotationYaw = (currentRotation ?: player.rotation).yaw

        repeat(predictClientMovement) {
            simPlayer.tick()
        }

        player.setPosAndPrevPos(simPlayer.pos)

        var destinationRotation = if (center) {
            toRotation(boundingBox.center, true)
        } else if (usePointTracker) {
            pointTracker.findBestPoint(entity, player.eyes, currentRotation)?.let { toRotation(it, true) }
        } else {
            searchCenter(
                boundingBox,
                generateSpotBasedOnDistance,
                outborder = false,
                predict = true,
                lookRange = range,
                attackRange = if (Reach.handleEvents()) Reach.combatReach else 3f,
                bodyPoints = listOf(highestBodyPointToTarget, lowestBodyPointToTarget),
                horizontalSearch = horizontalBodySearchRange
            )
        }

        if (destinationRotation == null) {
            player.setPosAndPrevPos(currPos, oldPos)
            return false
        }

        // look headLockBlockHeight higher
        if (headLock && center && lock) {
            val distance = player.getDistanceToEntityBox(entity)
            val playerEyeHeight = player.eyeHeight
            val blockHeight = headLockBlockHeight

            // Calculate the pitch offset needed to shift the view one block up
            val pitchOffset = Math.toDegrees(atan((blockHeight + playerEyeHeight) / distance)).toFloat()

            destinationRotation = destinationRotation.copy(pitch = destinationRotation.pitch - pitchOffset)
        }

        val rotation = performAngleChange(player.rotation, destinationRotation, rotationOptions)

        rotation.toPlayer(player, horizontalAim, verticalAim)

        player.setPosAndPrevPos(currPos, oldPos)

        return true
    }
}
