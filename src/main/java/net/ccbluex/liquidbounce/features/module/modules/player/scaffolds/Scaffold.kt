/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player.scaffolds

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.event.async.TickScheduler
import net.ccbluex.liquidbounce.event.async.loopSequence
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.movement.Sprint
import net.ccbluex.liquidbounce.utils.attack.CPSCounter
import net.ccbluex.liquidbounce.utils.block.*
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils.blocksAmount
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.inventory.hotBarSlot
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.ccbluex.liquidbounce.utils.movement.projectedVanillaJumpHeight
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.ccbluex.liquidbounce.utils.rotation.PlaceRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationMath
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationPriority
import net.ccbluex.liquidbounce.utils.rotation.RotationSettingsWithRotationModes
import net.ccbluex.liquidbounce.injection.implementations.IMixinEntityPlayerSP
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.canUpdateRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.getFixedAngleDelta
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.getVectorForRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.rotationDifference
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.toRotation
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.ccbluex.liquidbounce.utils.timing.*
import net.minecraft.block.BlockBush
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.client.settings.GameSettings
import net.minecraft.init.Blocks.air
import net.minecraft.item.ItemBlock
import net.minecraft.item.ItemStack
import net.minecraft.network.play.client.C0APacketAnimation
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.network.play.client.C03PacketPlayer.C06PacketPlayerPosLook
import net.minecraft.potion.Potion
import net.minecraft.util.*
import net.minecraft.world.WorldSettings
import net.ccbluex.liquidbounce.injection.lunar.ForgeCompat
import org.lwjgl.input.Keyboard
import java.awt.Color
import kotlin.math.*

object Scaffold : Module("Scaffold", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST,Keyboard.KEY_V) {

    /**
     * TOWER MODES & SETTINGS
     */

    // -->

    private val towerMode by Tower.towerModeValues

    init {
        addValues(Tower.values)
    }

    // <--

    /**
     * SCAFFOLD MODES & SETTINGS
     */

    // -->

    val scaffoldMode by choices(
        "ScaffoldMode", arrayOf("Normal", "Rewinside", "Expand", "Telly", "GodBridge", "Sprint", "Breezily", "Jump", "Sneak"), "Normal"
    )
        .describe("Bridging technique to use.")

    private val ticksUntilRotation by intRange("TicksUntilRotation", 3..3, 1..8) { scaffoldMode == "Telly" }
        .describe("Hold the natural look for this many air ticks after the jump before aiming at the block. Keeping the look still on the ground is what lets the jump fire, and aiming only once airborne is what puts the block under you. Raise if blocks land behind you, lower if the bridge feels slow.")

    private val tellyDebug by boolean("TellyDebug", false)
        .describe("Log Telly jump/place timing to the client log for debugging.")

    // Breezily
    private val breezilyEdge by float("BreezilyEdge", 0.22f, 0.05f..0.45f) { scaffoldMode == "Breezily" }
        .describe("How far back from the edge to start placing.")

    // Expand
    private val omniDirectionalExpand by boolean("OmniDirectionalExpand", false) { scaffoldMode == "Expand" }
        .describe("Expand bridge in all directions, not just forward.")
    private val expandLength by int("ExpandLength", 1, 1..6) { scaffoldMode == "Expand" }
        .describe("How many blocks ahead to expand.")

    // Placeable delay
    private val placeDelayValue = boolean("PlaceDelay", true) { scaffoldMode != "GodBridge" }
        .describe("Add a delay between block placements.")
    private val delay by intRange("Delay", 0..0, 0..1000) { placeDelayValue.isActive() }
        .describe("Random delay range between placements in ms.")

    // Extra clicks
    private val extraClicks by boolean("DoExtraClicks", false)
        .describe("Send extra clicks to improve placement reliability.")
    private val simulateDoubleClicking by boolean("SimulateDoubleClicking", false) { extraClicks }
        .describe("Mimic human double-clicking when placing.")
    private val extraClickCPS by intRange("ExtraClickCPS", 3..7, 0..50) { extraClicks }
        .describe("Clicks-per-second range for the extra clicks.")
    private val placementAttempt by choices(
        "PlacementAttempt", arrayOf("Fail", "Independent"), "Fail"
    ) { extraClicks }
        .describe("When extra clicks fire relative to placement.")

    // Autoblock
    private val autoBlock by choices("AutoBlock", arrayOf("Off", "Pick", "Spoof", "FakeSpoof", "Switch"), "Spoof")
        .describe("How to switch to a block before placing.")
    private val sortByHighestAmount by boolean("SortByHighestAmount", false) { autoBlock != "Off" }
        .describe("Pick the hotbar block with the highest count first.")
    private val earlySwitch by boolean("EarlySwitch", false) { autoBlock != "Off" && !sortByHighestAmount }
        .describe("Switch to the next slot before running out.")
    private val amountBeforeSwitch by int(
        "SlotAmountBeforeSwitch", 3, 1..10
    ) { earlySwitch && !sortByHighestAmount }
        .describe("Block count left before switching slots.")

    // Settings
    private val autoF5 by boolean("AutoF5", false).subjective()
        .describe("Force third-person front view while bridging.")

    // Basic stuff
    val sprint by boolean("Sprint", false)
        .describe("Allow sprinting while bridging.")
    val sprintMode by choices(
        "SprintMode", arrayOf("Normal", "MotionSprint", "OnlyOnGround", "OnlyInAir"), "Normal"
    ) { sprint }
        .describe("When sprinting is permitted, and how the sprint state stays in sync with the server across a jump.")
    val alignJumpImpulseToPacketYaw by boolean("AlignJumpImpulseToPacketYaw", false) { sprint }
        .describe("Use the movement packet yaw for the sprint-jump impulse.")
    private val swing by boolean("Swing", true).subjective()
        .describe("Swing the arm when placing.")
    private val down by boolean("Down", true) { !sameY && scaffoldMode !in arrayOf("GodBridge", "Telly") }
        .describe("Look downward while bridging.")
    private val autoJump by boolean("AutoJump", false) { scaffoldMode !in arrayOf("GodBridge", "Telly") }
        .describe("Automatically jump while bridging.")

    // GodBridge mode sub-values
    private val waitForRots by boolean("WaitForRotations", false) { supportsGodBridgeRotations }
        .describe("Wait until the rotation lands before placing.")
    private val useOptimizedPitch by boolean("UseOptimizedPitch", false) { supportsGodBridgeRotations }
        .describe("Auto-tune the GodBridge pitch.")
    private val customGodPitch by float(
        "GodBridgePitch", 73.5f, 0f..90f
    ) { supportsGodBridgeRotations && !useOptimizedPitch }
        .describe("Manual pitch angle for GodBridge.")

    val jumpAutomatically by boolean("JumpAutomatically", true) { scaffoldMode == "GodBridge" }
        .describe("Jump on a timer instead of per block count.")
    private val blocksToJumpRange by intRange("BlocksToJumpRange", 4..4, 1..8) {  scaffoldMode == "GodBridge" && !jumpAutomatically }
        .describe("Blocks placed between each jump.")
    private val godbridgeMovementMode by choices("GodBridgeMovementMode", arrayOf("Jump", "Sneak", "Both"), "Jump") { scaffoldMode == "GodBridge" }
        .describe("Movement used to keep the GodBridge going.")

    // Telly mode sub-values
    private val startHorizontally by boolean("StartHorizontally", true) { scaffoldMode == "Telly" }
        .describe("Begin the Telly pattern with horizontal placements.")
    private val horizontalPlacementsRange by intRange("HorizontalPlacementsRange", 1..1, 1..10) { scaffoldMode == "Telly" }
        .describe("Horizontal blocks placed per Telly cycle.")
    private val verticalPlacementsRange by intRange("VerticalPlacementsRange", 1..1, 1..10) { scaffoldMode == "Telly" }
        .describe("Vertical blocks placed per Telly cycle.")

    private val jumpTicksRange by intRange("JumpTicksRange", 0..0, 0..10) { scaffoldMode == "Telly" }
        .describe("Ticks to hold the jump in Telly mode.")

    private val allowClutching by boolean("AllowClutching", true) { scaffoldMode !in arrayOf("Telly", "Expand") }
        .describe("Place blocks to recover when falling off.")
    private val horizontalClutchBlocks by int("HorizontalClutchBlocks", 3, 1..5) {
        allowClutching && scaffoldMode !in arrayOf("Telly", "Expand")
    }
        .describe("Horizontal reach allowed when clutching.")
    private val verticalClutchBlocks by int("VerticalClutchBlocks", 2, 1..3) {
        allowClutching && scaffoldMode !in arrayOf("Telly", "Expand")
    }
        .describe("Vertical reach allowed when clutching.")
    private val blockSafe by boolean("BlockSafe", false) { !isGodBridgeBehaviorEnabled }
        .describe("Only place when standing on a safe spot.")

    // Eagle
    private val eagleValue =
        choices("Eagle", arrayOf("Normal", "Silent", "Off"), "Normal") { scaffoldMode != "GodBridge" }
            .describe("Sneak at block edges to avoid falling.")
    val eagle by eagleValue
    private val eagleMode by choices("EagleMode", arrayOf("Both", "OnGround", "InAir"), "Both")
    { eagle != "Off" && scaffoldMode != "GodBridge" }
        .describe("When eagle sneaking is active.")
    private val adjustedSneakSpeed by boolean("AdjustedSneakSpeed", true)
    { eagle == "Silent" && scaffoldMode != "GodBridge" }
        .describe("Compensate speed for silent sneaking.")
    private val eagleSpeed by float("EagleSpeed", 0.3f, 0.3f..1.0f) { eagle != "Off" && scaffoldMode != "GodBridge" }
        .describe("Movement speed while eagle sneaking.")
    val eagleSprint by boolean("EagleSprint", false) { eagle == "Normal" && scaffoldMode != "GodBridge" }
        .describe("Keep sprinting while eagle sneaking.")
    private val blocksToEagle by intRange("BlocksToEagle", 0..0, 0..10) { eagle != "Off" && scaffoldMode != "GodBridge" }
        .describe("Blocks placed between eagle sneaks.")
    private val edgeDistance by float("EagleEdgeDistance", 0f, 0f..0.5f)
    { eagle != "Off" && scaffoldMode != "GodBridge" }
        .describe("Distance from the edge to start sneaking.")
    private val useMaxSneakTime by boolean("UseMaxSneakTime", true) { eagle != "Off" && scaffoldMode != "GodBridge" }
        .describe("Limit how long eagle sneaking lasts.")
    private val maxSneakTicks by intRange("MaxSneakTicks", 3..3, 0..10) { useMaxSneakTime }
        .describe("Maximum ticks to hold the eagle sneak.")
    private val blockSneakingAgainUntilOnGround by boolean("BlockSneakingAgainUntilOnGround", true)
    { useMaxSneakTime && eagleMode != "OnGround" }
        .describe("Stop re-sneaking until back on the ground.")

    // Rotation Options
    private val modeList =
        choices(
            "Rotations",
            arrayOf(
                "Off", "Normal", "Stabilized", "NearestRotation", "ReverseYaw", "AAC", "Custom", "Advanced",
                "Backwards", "GodBridge"
            ),
            "Normal"
        )
            .describe("Rotation style used while placing.")
    private val jumpRotationMode by choices(
        "JumpRotations",
        arrayOf(
            "Same", "Off", "Normal", "Stabilized", "NearestRotation", "ReverseYaw", "AAC", "Custom", "Advanced",
            "Backwards", "GodBridge"
        ),
        "Same"
    )
        .describe("Rotation style used while jumping.")
    private val aacYawOffset by int("AACYawOffset", 0, -180..180) { supportsAacRotations }
        .describe("Yaw offset applied in AAC rotation mode.")
    private val customYaw by int("CustomYaw", -145, -180..180) { supportsCustomRotations }
        .describe("Fixed yaw used in Custom rotation mode.")
    private val customPitch by float("CustomPitch", 82.4f, -90f..90f) { supportsCustomRotations }
        .describe("Fixed pitch used in Custom rotation mode.")
    private val advancedYawMode by choices(
        "AdvancedYawMode",
        arrayOf("Offset", "Static", "RoundStatic", "Vanilla", "Round", "MoveDirection", "OffsetMove", "RoundMoveDir"),
        "MoveDirection"
    ) { supportsAdvancedRotations }
        .describe("How yaw is computed in Advanced rotation mode.")
    private val advancedPitchMode by choices(
        "AdvancedPitchMode", arrayOf("Offset", "Static", "Vanilla", "Backwards"), "Static"
    ) { supportsAdvancedRotations }
        .describe("How pitch is computed in Advanced rotation mode.")
    private val advancedYawOffset by int("AdvancedYawOffset", -15, -180..180) {
        supportsAdvancedRotations && advancedYawMode == "Offset"
    }
        .describe("Yaw offset for the Advanced Offset yaw mode.")
    private val advancedYawMoveOffset by int("AdvancedYawMoveOffset", -15, -180..180) {
        supportsAdvancedRotations && advancedYawMode == "OffsetMove"
    }
        .describe("Yaw offset relative to movement direction.")
    private val advancedYawStatic by int("AdvancedYawStatic", 145, -180..180) {
        supportsAdvancedRotations && advancedYawMode in arrayOf("Static", "RoundStatic")
    }
        .describe("Static yaw for the Advanced Static yaw modes.")
    private val advancedYawRoundValue by int("AdvancedYawRoundValue", 45, 1..180) {
        supportsAdvancedRotations && advancedYawMode in arrayOf("Round", "RoundStatic", "RoundMoveDir")
    }
        .describe("Rounding step for the Advanced Round yaw modes.")
    private val advancedPitchOffset by float("AdvancedPitchOffset", -0.4f, -90f..90f) {
        supportsAdvancedRotations && advancedPitchMode == "Offset"
    }
        .describe("Pitch offset for the Advanced Offset pitch mode.")
    private val advancedPitchStatic by float("AdvancedPitchStatic", 82.4f, -90f..90f) {
        supportsAdvancedRotations && advancedPitchMode == "Static"
    }
        .describe("Static pitch for the Advanced Static pitch mode.")

    private val options: RotationSettingsWithRotationModes = RotationSettingsWithRotationModes(this, modeList).apply {
        modernTicksUntilResetValue.setSupport { it && scaffoldMode != "Telly" }
        withRequestPriority(RotationPriority.HIGH)
        rotationModeProvider = { this@Scaffold.activeRotationMode }
        rotationsActiveProvider = { this@Scaffold.hasConfiguredRotations }
    }

    private val rotationTiming by choices("RotationTiming", arrayOf("Normal", "OnTick", "OnTickSnap"), "Normal")
        .describe("When the rotation is applied each tick.")

    // Search options
    val searchMode by choices("SearchMode", arrayOf("Area", "Center"), "Area") { scaffoldMode != "GodBridge" }
        .describe("How target block faces are searched.")
    private val minDist by float("MinDist", 0f, 0f..0.2f) { scaffoldMode !in arrayOf("GodBridge", "Telly") }
        .describe("Minimum distance from the block edge to aim.")

    // Zitter
    private val zitterMode by choices("Zitter", arrayOf("Off", "Teleport", "Smooth"), "Off")
        .describe("Side-to-side jitter movement style.")
    private val zitterSpeed by float("ZitterSpeed", 0.13f, 0.1f..0.3f) { zitterMode == "Teleport" }
        .describe("Speed of the teleport zitter movement.")
    private val zitterStrength by float("ZitterStrength", 0.05f, 0f..0.2f) { zitterMode == "Teleport" }
        .describe("Sideways strength of the teleport zitter.")
    private val zitterTicks by intRange("ZitterTicks", 2..3, 0..6) { zitterMode == "Smooth" }
        .describe("Ticks between smooth zitter direction flips.")

    private val useSneakMidAir by boolean("UseSneakMidAir", false) { zitterMode == "Smooth" }
        .describe("Sneak in mid-air during smooth zitter.")

    // Game
    val timer by float("Timer", 1f, 0.1f..10f)
        .describe("Game-speed timer multiplier while bridging.")
    private val speedModifier by float("SpeedModifier", 1f, 0f..2f)
        .describe("Multiplier applied to movement speed.")
    private val speedLimiter by boolean("SpeedLimiter", false) { !slow }
        .describe("Cap movement speed to a fixed limit.")
    private val speedLimit by float("SpeedLimit", 0.11f, 0.01f..0.12f) { !slow && speedLimiter }
        .describe("Maximum allowed movement speed.")
    private val slow by boolean("Slow", false)
        .describe("Slow down to place more reliably.")
    private val slowGround by boolean("SlowOnlyGround", false) { slow }
        .describe("Only apply the slowdown while on the ground.")
    private val slowSpeed by float("SlowSpeed", 0.6f, 0.2f..0.8f) { slow }
        .describe("Movement speed while slowed.")

    // Jump Strafe
    private val jumpStrafe by boolean("JumpStrafe", false)
        .describe("Strafe while jumping to keep momentum.")
    private val jumpStraightStrafe by floatRange("JumpStraightStrafe", 0.4f..0.45f, 0.1f..1f) { jumpStrafe }
        .describe("Strafe speed range when moving straight.")
    private val jumpDiagonalStrafe by floatRange("JumpDiagonalStrafe", 0.4f..0.45f, 0.1f..1f) { jumpStrafe }
        .describe("Strafe speed range when moving diagonally.")

    // Safety
    private val sameY by boolean("SameY", false) { scaffoldMode != "GodBridge" }
        .describe("Only bridge at the current Y level.")
    private val jumpOnUserInput by boolean("JumpOnUserInput", true) { sameY && scaffoldMode != "GodBridge" }
        .describe("Allow jumping when you press jump.")

    private val safeWalkValue = boolean("SafeWalk", true) { scaffoldMode != "GodBridge" }
        .describe("Prevent walking off block edges.")
    private val airSafe by boolean("AirSafe", false) { safeWalkValue.isActive() }
        .describe("Extend safe-walk protection while airborne.")

    // Visuals
    private val mark by boolean("Mark", false).subjective()
        .describe("Highlight the block about to be placed.")
    private val trackCPS by boolean("TrackCPS", false).subjective()
        .describe("Show the current placement clicks-per-second.")

    private val generalGroup = Configurable("General")
    private val placementGroup = Configurable("Placement")
    private val autoBlockGroup = Configurable("AutoBlock")
    private val modesGroup = Configurable("Modes")
    private val godBridgeGroup = Configurable("GodBridge")
    private val rotationsGroup = Configurable("Rotations")
    private val movementGroup = Configurable("Movement")
    private val eagleGroup = Configurable("Eagle")
    private val zitterGroup = Configurable("Zitter")
    private val safeWalkGroup = Configurable("SafeWalk")
    private val visualsGroup = Configurable("Visuals")

    init {
        moveValues(generalGroup,
            "ScaffoldMode", "AutoF5", "Timer", "SpeedModifier")

        moveValues(placementGroup,
            "PlaceDelay", "Delay", "DoExtraClicks", "SimulateDoubleClicking", "ExtraClickCPS",
            "PlacementAttempt", "SearchMode", "MinDist", "BlockSafe")

        moveValues(autoBlockGroup,
            "AutoBlock", "SortByHighestAmount", "EarlySwitch", "SlotAmountBeforeSwitch")

        moveValues(modesGroup,
            "BreezilyEdge", "OmniDirectionalExpand", "ExpandLength",
            "StartHorizontally", "HorizontalPlacementsRange", "VerticalPlacementsRange", "JumpTicksRange")

        moveValues(godBridgeGroup,
            "WaitForRotations", "UseOptimizedPitch", "GodBridgePitch", "JumpAutomatically",
            "BlocksToJumpRange", "GodBridgeMovementMode")

        options.nestInto(rotationsGroup)
        moveValues(rotationsGroup,
            "JumpRotations", "AACYawOffset", "CustomYaw", "CustomPitch", "AdvancedYawMode",
            "AdvancedPitchMode", "AdvancedYawOffset", "AdvancedYawMoveOffset", "AdvancedYawStatic",
            "AdvancedYawRoundValue", "AdvancedPitchOffset", "AdvancedPitchStatic", "ConsiderInventory",
            "RotationTiming")

        moveValues(movementGroup,
            "Sprint", "SprintMode", "AlignJumpImpulseToPacketYaw", "Swing", "Down", "AutoJump", "AllowClutching",
            "HorizontalClutchBlocks", "VerticalClutchBlocks", "SpeedLimiter", "SpeedLimit", "Slow",
            "SlowOnlyGround", "SlowSpeed", "JumpStrafe", "JumpStraightStrafe", "JumpDiagonalStrafe")

        moveValues(eagleGroup,
            "Eagle", "EagleMode", "AdjustedSneakSpeed", "EagleSpeed", "EagleSprint", "BlocksToEagle",
            "EagleEdgeDistance", "UseMaxSneakTime", "MaxSneakTicks", "BlockSneakingAgainUntilOnGround")

        moveValues(zitterGroup,
            "Zitter", "ZitterSpeed", "ZitterStrength", "ZitterTicks", "UseSneakMidAir")

        moveValues(safeWalkGroup,
            "SameY", "JumpOnUserInput", "SafeWalk", "AirSafe")

        moveValues(visualsGroup,
            "Mark", "TrackCPS")

        addValues(listOf(
            generalGroup, placementGroup, autoBlockGroup, modesGroup, godBridgeGroup, rotationsGroup,
            movementGroup, eagleGroup, zitterGroup, safeWalkGroup, visualsGroup,
        ))
    }
    // Target placement
    var placeRotation: PlaceRotation? = null

    // Launch position
    private var launchY = -999

    val shouldJumpOnInput
        get() = !jumpOnUserInput || !mc.gameSettings.keyBindJump.isKeyDown && mc.thePlayer.posY >= launchY && !mc.thePlayer.onGround

    private val shouldKeepLaunchPosition
        get() = sameY && shouldJumpOnInput && scaffoldMode != "GodBridge"

    // Zitter
    private var zitterDirection = false

    // Delay
    private val delayTimer = object : DelayTimer(delay.first, delay.last, MSTimer()) {
        override fun hasTimePassed() = !placeDelayValue.isActive() || super.hasTimePassed()
    }

    private val zitterTickTimer = TickDelayTimer(zitterTicks.first, zitterTicks.last)

    // Eagle
    private var placedBlocksWithoutEagle = 0

    var eagleSneaking = false

    private var requestedStopSneak = false
    private val eagleSneakTask = Any()
    private val eagleGroundBlockTask = Any()

    private val isEagleEnabled
        get() = eagle != "Off" && !shouldGoDown && scaffoldMode != "GodBridge"

    // Downwards
    val shouldGoDown
        get() = down && !sameY && GameSettings.isKeyDown(mc.gameSettings.keyBindSneak) && scaffoldMode !in arrayOf(
            "GodBridge", "Telly"
        ) && blocksAmount() > 1

    // Current rotation
    private val currRotation
        get() = RotationUtils.currentRotation ?: mc.thePlayer.rotation

    // Extra clicks
    private var extraClick = ExtraClickInfo(TimeUtils.randomClickDelay(extraClickCPS.first, extraClickCPS.last), 0L, 0)

    // GodBridge
    private var blocksPlacedUntilJump = 0

    private val isManualJumpOptionActive
        get() = scaffoldMode == "GodBridge" && !jumpAutomatically

    private var blocksToJump = blocksToJumpRange.random()

    private val hasJumpRotationOverride: Boolean
        get() = jumpRotationMode != "Same"

    private val defaultRotationMode: String
        get() = if (scaffoldMode == "GodBridge") "GodBridge" else options.rotationMode

    private val activeRotationMode: String
        get() = if (mc.gameSettings.keyBindJump.isKeyDown && hasJumpRotationOverride) {
            jumpRotationMode
        } else {
            defaultRotationMode
        }

    private val currentRotationsActive: Boolean
        get() = activeRotationMode != "Off"

    private val hasConfiguredRotations: Boolean
        get() = scaffoldMode == "GodBridge" || options.rotationMode != "Off" || jumpRotationMode !in arrayOf("Same", "Off")

    private val supportsGodBridgeRotations: Boolean
        get() = scaffoldMode == "GodBridge" || options.rotationMode == "GodBridge" || jumpRotationMode == "GodBridge"

    private val supportsAacRotations: Boolean
        get() = options.rotationMode == "AAC" || jumpRotationMode == "AAC"

    private val supportsCustomRotations: Boolean
        get() = options.rotationMode == "Custom" || jumpRotationMode == "Custom"

    private val supportsAdvancedRotations: Boolean
        get() = options.rotationMode == "Advanced" || jumpRotationMode == "Advanced"

    private val isGodBridgeBehaviorEnabled: Boolean
        get() = scaffoldMode == "GodBridge" || activeRotationMode == "GodBridge"

    private val usesLegacyRotationPlacement: Boolean
        get() = activeRotationMode in arrayOf("AAC", "Custom", "Advanced", "Backwards")

    private val shouldUseGodBridgeRotations: Boolean
        get() = activeRotationMode == "GodBridge"

    private var godBridgeTargetRotation: Rotation? = null

    private val isLookingDiagonally: Boolean
        get() {
            val player = mc.thePlayer ?: return false

            val directionDegree = MovementUtils.direction.toDegreesF()

            // Round the direction rotation to the nearest multiple of 45 degrees so that way we check if the player faces diagonally
            val yaw = round(abs(MathHelper.wrapAngleTo180_float(directionDegree)) / 45f) * 45f

            val isYawDiagonal = yaw % 90 != 0f
            val isMovingDiagonal = player.movementInput.moveForward != 0f && player.movementInput.moveStrafe == 0f
            val isStrafing = mc.gameSettings.keyBindRight.isKeyDown || mc.gameSettings.keyBindLeft.isKeyDown

            return isYawDiagonal && (isMovingDiagonal || isStrafing)
        }

    private fun isHalfBlockLevel(y: Double) = abs(y - floor(y) - 0.5) <= 1E-3

    private fun canJumpTwoBlocksHigh(player: net.minecraft.client.entity.EntityPlayerSP): Boolean {
        val amplifier = player.getActivePotionEffect(Potion.jump)?.amplifier ?: -1
        val initialMotionY = 0.42 + (amplifier + 1).coerceAtLeast(0) * 0.1
        return projectedVanillaJumpHeight(initialMotionY) >= 2.0
    }

    private fun isUsableBlockStack(stack: ItemStack?, fullCubeOnly: Boolean = false): Boolean {
        val itemBlock = stack?.item as? ItemBlock ?: return false
        val block = itemBlock.block

        return stack.stackSize > 0
                && block !in InventoryUtils.BLOCK_BLACKLIST
                && block !is BlockBush
                && (!fullCubeOnly || block.isFullCube)
    }

    // Telly
    private var ticksUntilJump = 0
    private var blocksUntilAxisChange = 0
    private var jumpTicks = jumpTicksRange.random()
    private var horizontalPlacements = horizontalPlacementsRange.random()
    private var verticalPlacements = verticalPlacementsRange.random()
    private var placeYawJitterSteps = 0
    private val shouldPlaceHorizontally
        get() = scaffoldMode == "Telly" && mc.thePlayer.isMoving && (startHorizontally && blocksUntilAxisChange <= horizontalPlacements || !startHorizontally && blocksUntilAxisChange > verticalPlacements)

    private var suppressSprintForPlacement = false

    fun consumeSprintSuppression(): Boolean {
        val suppressed = suppressSprintForPlacement
        suppressSprintForPlacement = false
        return suppressed
    }

    // <--

    // Enabling module
    override fun onEnable() {
        val player = mc.thePlayer ?: return

        launchY = player.posY.roundToInt()
        blocksUntilAxisChange = 0
        blocksPlacedUntilJump = 0
        blocksToJump = blocksToJumpRange.random()
        godBridgeTargetRotation = null
        placeRotation = null
        ticksUntilJump = 0
        jumpTicks = jumpTicksRange.random()
        suppressSprintForPlacement = false
    }

    // Events
    val onUpdate = loopSequence {
        val player = mc.thePlayer ?: return@loopSequence

        if (mc.playerController.currentGameType == WorldSettings.GameType.SPECTATOR) return@loopSequence
        // Release the last placement yaw before Sprint computes this grounded tick's wire state.
        if (scaffoldMode == "Telly" && player.onGround && RotationUtils.currentRotation != null) {
            RotationUtils.cancelTargetRotation(options, immediate = true)
        }


        mc.timer.timerSpeed = timer

        // Telly
        if (player.onGround) ticksUntilJump++

        if (shouldGoDown) {
            mc.gameSettings.keyBindSneak.pressed = false
        }

        if (slow) {
            if (!slowGround || slowGround && player.onGround) {
                player.motionX *= slowSpeed
                player.motionZ *= slowSpeed
            }
        }

        // Eagle
        if (isEagleEnabled) {
            var dif = 0.5
            val blockPos = BlockPos(player).down()

            for (side in EnumFacing.entries) {
                if (side.axis == EnumFacing.Axis.Y) {
                    continue
                }

                val neighbor = blockPos.offset(side)

                if (neighbor.isReplaceable) {
                    val calcDif = (if (side.axis == EnumFacing.Axis.Z) {
                        abs(neighbor.z + 0.5 - player.posZ)
                    } else {
                        abs(neighbor.x + 0.5 - player.posX)
                    }) - 0.5

                    if (calcDif < dif) {
                        dif = calcDif
                    }
                }
            }

            val blockSneaking = TickScheduler.hasScheduled(eagleGroundBlockTask)
            val alreadySneaking = TickScheduler.hasScheduled(eagleSneakTask)

            val options = mc.gameSettings

            run {
                if (placedBlocksWithoutEagle < blocksToEagle.random() && !alreadySneaking && !blockSneaking && !eagleSneaking && !requestedStopSneak) {
                    return@run
                }

                val eagleCondition = when (eagleMode) {
                    "OnGround" -> player.onGround
                    "InAir" -> !player.onGround
                    else -> true
                }

                // For better sneak support we could move this to MovementInputEvent
                val pressedOnKeyboard = Keyboard.isKeyDown(options.keyBindSneak.keyCode)

                var shouldEagle =
                    eagleCondition && (blockPos.isReplaceable || dif < edgeDistance) || pressedOnKeyboard

                val shouldSchedule = !requestedStopSneak

                if (requestedStopSneak) {
                    requestedStopSneak = false

                    if (!player.onGround) {
                        shouldEagle = pressedOnKeyboard
                    }
                } else if (blockSneaking || alreadySneaking) {
                    return@run
                }

                if (eagle == "Silent") {
                    if (eagleSneaking != shouldEagle) {
                        sendPacket(
                            C0BPacketEntityAction(
                                player, if (shouldEagle) {
                                    C0BPacketEntityAction.Action.START_SNEAKING
                                } else {
                                    C0BPacketEntityAction.Action.STOP_SNEAKING
                                }
                            )
                        )

                        // Adjust speed when silent sneaking
                        if (adjustedSneakSpeed && shouldEagle) {
                            player.motionX *= eagleSpeed
                            player.motionZ *= eagleSpeed
                        }
                    }

                    eagleSneaking = shouldEagle
                } else {
                    options.keyBindSneak.pressed = shouldEagle
                    eagleSneaking = shouldEagle
                }

                if (eagleSneaking && shouldSchedule) {
                    if (useMaxSneakTime) {
                        TickScheduler.scheduleConditional(eagleSneakTask) { elapsed ->
                            (elapsed >= maxSneakTicks.random() + 1).also { requestedStopSneak = it }
                        }
                    }

                    if (blockSneakingAgainUntilOnGround && !player.onGround) {
                        TickScheduler.scheduleConditional(eagleGroundBlockTask) {
                            mc.thePlayer?.onGround.also { if (it != false) requestedStopSneak = true } ?: true
                        }
                    }
                }

                placedBlocksWithoutEagle = 0
            }
        }

        if (player.onGround) {
            // Still a thing?
            if (scaffoldMode == "Rewinside") {
                MovementUtils.strafe(0.2F)
                player.motionY = 0.0
            }
        }
    }

    val onStrafe = handler<StrafeEvent> {
        val player = mc.thePlayer ?: return@handler

        if (autoJump && !Tower.isTowering && !shouldGoDown && player.onGround && player.isMoving) {
            player.tryJump()
        }

        // Jumping needs to be done here, so it doesn't get detected by movement-sensitive anti-cheats.
        // The look has to still be the player's own: TicksUntilRotation keeps it that way on the ground,
        // and anything aiming early would hold this gate shut for good.
        val tellyReadyToJump = scaffoldMode == "Telly" && player.onGround && player.isMoving && !Tower.isTowering
        // Compared within one quantization step, not for equality: the engine hands the look back
        // snapped to the sensitivity GCD, so an untouched look still reads one step off and an exact
        // match never holds. A look that is actually moving travels several steps per tick, so this
        // still keeps the gate shut while aiming.
        val tellyLookIdle = rotationDifference(currRotation, player.rotation) <= getFixedAngleDelta()

        if (tellyReadyToJump && tellyLookIdle && ticksUntilJump >= jumpTicks) {
            if (tellyDebug) LOGGER.info(
                "[TellyDbg] JUMP airTicks=${player.airTicks} tuj=$ticksUntilJump jt=$jumpTicks " +
                    "placeRot=${placeRotation != null}"
            )
            player.tryJump()

            ticksUntilJump = 0
            jumpTicks = jumpTicksRange.random()
        } else if (tellyReadyToJump && tellyDebug) {
            LOGGER.info(
                "[TellyDbg] JUMP-BLOCKED curRot=$currRotation playerRot=${player.rotation} " +
                    "tuj=$ticksUntilJump jt=$jumpTicks"
            )
        }


        // Jump: hop along the bridge for a higher, faster line.
        if (scaffoldMode == "Jump" && player.onGround && player.isMoving && !shouldGoDown) {
            player.tryJump()
        }
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        val player = mc.thePlayer ?: return@handler

        if (player.ticksExisted == 1) {
            launchY = player.posY.roundToInt()
        }

        update()

        val ticks = if (scaffoldMode == "Telly") 1 else options.effectiveResetTicks

        if (!Tower.isTowering && shouldUseGodBridgeRotations && currentRotationsActive) {
            generateGodBridgeRotations(ticks)

            return@handler
        }

        if (currentRotationsActive) {
            val placeRot = this.placeRotation

            if (placeRot != null) {
                setRotation(placeRot.rotation, ticks)
            } else if (scaffoldMode == "Telly" && RotationUtils.currentRotation != null) {
                // Target gone (block placed or nothing to place): flick back instantly like a real
                // telly player instead of letting the reset path crawl for several ticks, which kept
                // the engine busy and blocked the next jump.
                RotationUtils.cancelTargetRotation(options, immediate = true)
            }
        }
    }

    val onTick = handler<GameTickEvent> {
        val target = placeRotation?.placeInfo

        val raycastProperly =
            !(scaffoldMode == "Expand" && expandLength > 1 || shouldGoDown) && currentRotationsActive && !usesLegacyRotationPlacement

        /**
         * Calculate block raytracing process once to simulate proper vanilla ray-cast update logic.
         *
         * @see net.minecraft.client.Minecraft.runTick Line 1345
         */
        val onTickRotation = if (shouldUseModernOnTickRotation && target != null) {
            placeRotation?.rotation?.copy()?.fixedSensitivity()
        } else {
            null
        }

        // Gate the placement raycast on the rotation the server actually holds this tick
        // (serverRotation = the last rotation dispatched on the wire), NOT on the still-interpolating
        // target. The place packet leaves this GameTickEvent before the tick's own movement packet, so
        // the server re-runs its block raytrace from serverRotation; placing straight from the target
        // makes that server-side raytrace miss and the placement is silently rejected (the block "tries"
        // to place but never appears, and stricter anticheat flags the mismatch). We only place once the
        // smoothed rotation has genuinely reached the block on the server side; the engine keeps driving
        // the rotation toward the target through the normal setRotation path, so convergence is quick.
        //
        // Telly is the exception: it picks a new block and flicks to it within the same jump, so the
        // rotation the server holds is always the previous one and this raycast would test last tick's
        // aim against this tick's target — which never matches, and nothing is ever placed.
        val raycastRotation = onTickRotation
            ?: (RotationUtils.serverRotation.copy()
                .takeIf { raycastProperly && target != null && scaffoldMode != "Telly" })
            ?: currRotation
        val raycast = performBlockRaytrace(raycastRotation, mc.playerController.blockReachDistance)

        var alreadyPlaced = false

        if (extraClicks) {
            val doubleClick = if (simulateDoubleClicking) RandomUtils.nextInt(-1, 1) else 0

            val clicks = extraClick.clicks + doubleClick

            repeat(clicks) {
                extraClick.clicks--

                doPlaceAttempt(raycast, it + 1 == clicks) { alreadyPlaced = true }
            }
        }

        if (target == null) {
            if (placeDelayValue.isActive()) {
                delayTimer.reset()
            }
            return@handler
        }

        // Change/Schedule slot once per tick according to vanilla-logic
        if (alreadyPlaced || SilentHotbar.modifiedThisTick) {
            return@handler
        }

        raycast.let {
            // Telly places PRE-flying (this GameTickEvent runs before the tick's movement packet), so
            // no extra packet is needed and Grim's Post check stays happy. The server re-runs the place
            // raytrace from the rotation it already holds (serverRotation, which is what we raycast
            // from), so we require the raycast to actually land on the intended target; the hit face
            // and hitVec come from our own raytrace so they are identical to the server's. Placing at
            // whatever the raytrace happened to hit (looser) made the server disagree on the block and
            // flooded RotationPlace, because the player's position drifts ahead of what the server has.
            // Telly is exempt from the face check: the block is chosen mid-jump while the position is
            // still moving, so the face the raytrace lands on is often a neighbouring one even when the
            // block itself matches. Requiring the exact face here drops almost every placement.
            val sideOk = !raycastProperly || it?.sideHit == target.enumFacing || scaffoldMode == "Telly"
            val gatePass = !currentRotationsActive || it != null && it.typeOfHit.isBlock &&
                it.blockPos == target.blockPos && sideOk

            if (tellyDebug && scaffoldMode == "Telly") {
                LOGGER.info(
                    "[TellyDbg] GATE pass=$gatePass airTicks=${mc.thePlayer?.airTicks} onGround=${mc.thePlayer?.onGround} " +
                        "hit=${it?.blockPos} target=${target.blockPos} side=${it?.sideHit}/${target.enumFacing} " +
                        "srvRot=${RotationUtils.serverRotation}"
                )
            }

            if (gatePass) {
                val result = if (raycastProperly && it != null) {
                    PlaceInfo(it.blockPos, it.sideHit, it.hitVec)
                } else {
                    target
                }

                if (onTickRotation != null && !applyModernOnTickRotation(onTickRotation)) {
                    return@handler
                }

                place(result)

                if (onTickRotation != null && rotationTiming == "OnTick") {
                    restoreModernOnTickRotation()
                }
            }
        }
    }

    val onSneakSlowDown = handler<SneakSlowDownEvent> { event ->
        if (!isEagleEnabled || eagle != "Normal") {
            return@handler
        }

        event.forward *= eagleSpeed / 0.3f
        event.strafe *= eagleSpeed / 0.3f
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        val player = mc.thePlayer ?: return@handler

        // Sneak: hold sneak on the ground so you never walk off the edge while bridging.
        if (scaffoldMode == "Sneak") {
            if (player.onGround) {
                event.originalInput.sneak = true
            }
            return@handler
        }

        // Breezily: sneak as you reach the leading edge of the block so the next block places
        // at extended reach. Use with Eagle off so the two don't fight over the sneak key.
        if (scaffoldMode == "Breezily") {
            if (player.onGround && player.isMoving) {
                val edge = breezilyEdge.toDouble()
                val fracX = player.posX - Math.floor(player.posX)
                val fracZ = player.posZ - Math.floor(player.posZ)
                if (fracX < edge || fracX > 1.0 - edge || fracZ < edge || fracZ > 1.0 - edge) {
                    event.originalInput.sneak = true
                }
            }
            return@handler
        }

        if (!isGodBridgeBehaviorEnabled || !player.onGround) return@handler

        if (waitForRots) {
            godBridgeTargetRotation?.run {
                event.originalInput.sneak =
                    event.originalInput.sneak || rotationDifference(this, currRotation) > getFixedAngleDelta()
            }
        }

        val simPlayer = SimulatedPlayer.fromClientPlayer(RotationUtils.modifiedInput)

        simPlayer.rotationYaw = currRotation.yaw

        simPlayer.tick()

        val shouldTriggerMovement = if (isManualJumpOptionActive) {
            blocksPlacedUntilJump >= blocksToJump
        } else {
            !simPlayer.onGround
        }

        if (shouldTriggerMovement) {
            // Strong Jump Boost can clear two blocks and break the bridge rhythm.
            val shouldAvoidJump = isLookingDiagonally || canJumpTwoBlocksHigh(player)

            when (godbridgeMovementMode) {
                "Jump" -> if (shouldAvoidJump) {
                    event.originalInput.sneak = true
                } else {
                    event.originalInput.jump = true
                }
                "Sneak" -> event.originalInput.sneak = true
                "Both" -> {
                    if (!shouldAvoidJump && RandomUtils.nextBoolean()) {
                        event.originalInput.jump = true
                    } else {
                        event.originalInput.sneak = true
                    }
                }
            }

            blocksPlacedUntilJump = 0

            blocksToJump = blocksToJumpRange.random()
        }
    }

    fun update() {
        val player = mc.thePlayer ?: return
        val holdingItem = player.heldItem?.item is ItemBlock

        if (!holdingItem && (autoBlock == "Off" || InventoryUtils.findBlockInHotbar() == null)) {
            return
        }

        findBlock(scaffoldMode == "Expand" && expandLength > 1, searchMode == "Area")
    }

    private fun setRotation(rotation: Rotation, ticks: Int) {
        val player = mc.thePlayer ?: return

        // Telly aims late on purpose. While the look is untouched the jump gate below sees the engine
        // matching the player's own rotation and fires; the moment something aims down, that gate stops
        // matching and the jump never happens. Holding the aim for the first air ticks also means the
        // block is chosen from where the jump actually took us, not from mid-rotation.
        if (scaffoldMode == "Telly" && player.isMoving && !Tower.isTowering) {
            if (player.airTicks < ticksUntilRotation.random() && ticksUntilJump >= jumpTicks) {
                return
            }

            // Snap once the hold is over. Smoothing walks the aim toward the block a few degrees per
            // tick, so the raytrace keeps landing on whatever is under the old aim and the placement
            // gate never sees the target before the jump is spent — the aim has to arrive at once.
            options.instant = true
        }

        if (shouldUseModernOnTickRotation) {
            return
        }

        setTargetRotation(rotation, options, ticks)
    }

    private val shouldUseModernOnTickRotation: Boolean
        get() = rotationTiming != "Normal"

    private fun applyModernOnTickRotation(rotation: Rotation): Boolean {
        val player = mc.thePlayer ?: return false

        if (!RotationUtils.canRequestRotation(options)) {
            return false
        }

        if (rotationDifference(rotation, RotationUtils.serverRotation) > getFixedAngleDelta()) {
            // This raw send bypasses the PacketEvent bus (RotationUtils.onPacket), so unwrap the yaw
            // here the same way onPacket does: emit the shortest continuous offset from the last yaw
            // the server holds, so the wire delta stays <= 180 and never seam-jumps (GrimAC AimModulo360).
            val sr = RotationUtils.serverRotation
            val continuousYaw = RotationMath.continuousYaw(sr.yaw, rotation.yaw)
            sendPacket(
                C06PacketPlayerPosLook(
                    player.posX, player.posY, player.posZ,
                    continuousYaw, rotation.pitch,
                    player.onGround
                ),
                false
            )
            RotationUtils.serverRotation = Rotation(continuousYaw, rotation.pitch)
            // The raw send already delivered this rotation; sync the client's last-reported look so the
            // same-tick movement packet emits a position-only update instead of re-sending an identical
            // look (GrimAC AimDuplicateLook = from==to).
            (player as? IMixinEntityPlayerSP)?.syncLastReportedRotation(rotation.yaw, rotation.pitch)
        }

        if (rotationTiming == "OnTickSnap") {
            if (!setTargetRotation(rotation, options, options.effectiveResetTicks)) {
                return false
            }

            RotationUtils.currentRotation = rotation.copy()
        }

        return true
    }

    private fun restoreModernOnTickRotation() {
        val player = mc.thePlayer ?: return
        val rotation = player.rotation.fixedSensitivity()

        if (rotationDifference(rotation, RotationUtils.serverRotation) <= getFixedAngleDelta()) {
            return
        }

        // Raw send bypasses onPacket; unwrap the yaw to a continuous offset (GrimAC AimModulo360).
        val sr = RotationUtils.serverRotation
        val continuousYaw = RotationMath.continuousYaw(sr.yaw, rotation.yaw)
        sendPacket(
            C06PacketPlayerPosLook(
                player.posX, player.posY, player.posZ,
                continuousYaw, rotation.pitch,
                player.onGround
            ),
            false
        )
        RotationUtils.serverRotation = Rotation(continuousYaw, rotation.pitch)
        (player as? IMixinEntityPlayerSP)?.syncLastReportedRotation(rotation.yaw, rotation.pitch)
    }

    // Search for new target block
    private fun searchExpand(player: EntityPlayerSP, blockPosition: BlockPos, area: Boolean) {
        val yaw = player.rotationYaw.toRadiansD()
        val x = if (omniDirectionalExpand) -sin(yaw).roundToInt() else player.horizontalFacing.directionVec.x
        val z = if (omniDirectionalExpand) cos(yaw).roundToInt() else player.horizontalFacing.directionVec.z

        repeat(expandLength) {
            if (search(blockPosition.add(x * it, 0, z * it), false, area)) return
        }
        placeRotation = null
    }

    /**
     * Airborne Telly pins the target to the level it jumped from, so the bridge stays flat instead of
     * following the jump arc upwards and stacking into a tower. Towering wants that climb, so it keeps
     * the level tracking the player, otherwise the target stays under the old floor and nothing can be
     * placed to stand on.
     */
    private val tellyPinsLaunchLevel: Boolean
        get() {
            val player = mc.thePlayer ?: return false

            return scaffoldMode == "Telly" && !player.onGround && !Tower.isTowering
        }

    private fun findBlock(expand: Boolean, area: Boolean) {
        val player = mc.thePlayer ?: return

        if (!shouldKeepLaunchPosition && !tellyPinsLaunchLevel) {
            launchY = player.posY.roundToInt()
        }

        val blockPosition = if (shouldGoDown) {
            if (isHalfBlockLevel(player.posY)) {
                BlockPos(player.posX, player.posY - 0.6, player.posZ)
            } else {
                BlockPos(player.posX, player.posY - 0.6, player.posZ).down()
            }
        } else if (shouldKeepLaunchPosition && launchY <= player.posY) {
            BlockPos(player.posX, launchY - 1.0, player.posZ)
        } else if (tellyPinsLaunchLevel) {
            BlockPos(player.posX, launchY - 1.0, player.posZ)
        } else if (isHalfBlockLevel(player.posY)) {
            BlockPos(player)
        } else {
            BlockPos(player).down()
        }

        // Every "nothing to place" exit must clear the previous target: a stale placeRotation keeps
        // the engine aiming at an unreachable old block, which locks the Telly jump gate (the engine
        // never goes idle) and feeds the placement gate a target the raycast can never hit again.
        if (!expand) {
            if (blockPosition.isReplaceable) {
                if (search(blockPosition, !shouldGoDown, area, shouldPlaceHorizontally)) {
                    return
                }
            } else if (scaffoldMode != "Telly") {
                // A solid anchor means nothing to fill right here. For Telly that just means we are
                // standing over the bridge, so fall through to the box search below to find the
                // leading-edge air cell ahead; clamping the anchor to the (solid) launch level was
                // otherwise bailing out before ever finding the next block to place.
                placeRotation = null
                return
            }
        }

        if (expand) {
            searchExpand(player, blockPosition, area)
            return
        }

        val (horizontal, vertical) = if (scaffoldMode == "Telly") {
            5 to 3
        } else if (allowClutching) {
            horizontalClutchBlocks to verticalClutchBlocks
        } else {
            1 to 1
        }

        BlockPos.getAllInBox(
            blockPosition.add(-horizontal, 0, -horizontal), blockPosition.add(horizontal, -vertical, horizontal)
        ).sortedBy {
            BlockUtils.getCenterDistance(it)
        }.forEach {
            // A solid candidate near the center means the bridge is continuous there; keep the last
            // valid target (the direct fill search above can fail on odd face angles for a tick or
            // two) instead of nulling, or the target flickers and the engine never converges.
            if (it.canBeClicked() || search(it, !shouldGoDown, area, shouldPlaceHorizontally)) {
                return
            }
        }

        placeRotation = null
    }

    private fun place(placeInfo: PlaceInfo) {
        val player = mc.thePlayer ?: return
        val world = mc.theWorld ?: return

        if (!delayTimer.hasTimePassed() || shouldKeepLaunchPosition && launchY - 1 != placeInfo.vec3.yCoord.toInt() && scaffoldMode != "Expand") return

        val currentSlot = SilentHotbar.currentSlot

        var stack = player.hotBarSlot(currentSlot).stack

        // Determine whether the slot the block is held in must be (re)selected before placing.
        // When AutoBlock is active we must guarantee the held block slot is actually selected, otherwise
        // the placement happens with the wrong/empty hand and gets flagged. The currently held stack being a
        // usable block is not enough on its own: if no AutoBlock state is enforced yet for this module, the
        // slot still has to be asserted so the server-side held item matches the placement packet.
        val needsSlotSelection = !isUsableBlockStack(stack) || sortByHighestAmount || earlySwitch ||
                (autoBlock != "Off" && !SilentHotbar.isSlotModified(this))

        if (needsSlotSelection) {
            val blockSlot = if (sortByHighestAmount) {
                InventoryUtils.findLargestBlockStackInHotbar() ?: return
            } else if (earlySwitch) {
                InventoryUtils.findBlockStackInHotbarGreaterThan(amountBeforeSwitch)
                    ?: InventoryUtils.findBlockInHotbar() ?: return
            } else if (isUsableBlockStack(stack)) {
                // Already holding a usable block: keep this slot, just (re)assert it.
                currentSlot
            } else {
                InventoryUtils.findBlockInHotbar() ?: return
            }

            val blockStack = player.hotBarSlot(blockSlot).stack ?: return

            if (!isUsableBlockStack(blockStack)) {
                return
            }

            // Check if block is placeable on target side before switching slots
            if ((blockStack.item as? ItemBlock)?.canPlaceBlockOnSide(
                    world, placeInfo.blockPos, placeInfo.enumFacing, player, blockStack
                ) == false
            ) {
                return
            }

            stack = blockStack

            if (autoBlock != "Off") {
                SilentHotbar.selectSlotSilently(
                    this,
                    blockSlot,
                    render = autoBlock in arrayOf("Pick", "FakeSpoof"),
                    renderFirstPerson = autoBlock == "Pick",
                    resetManually = true
                )
            }
        }

        // Never place with an empty/non-block hand: this is the case the issue describes where Spoof
        // silently fails to switch and the placement happens with the wrong item -> anticheat flag.
        val placeStack = stack ?: return

        if (!isUsableBlockStack(placeStack)) {
            return
        }

        tryToPlaceBlock(placeStack, placeInfo.blockPos, placeInfo.enumFacing, placeInfo.vec3)

        if (autoBlock == "Switch") SilentHotbar.resetSlot(this, true)

        // Since we violate vanilla slot switch logic if we send the packets now, we arrange them for the next tick
        findBlockToSwitchNextTick(placeStack)

        if (trackCPS) {
            CPSCounter.registerClick(CPSCounter.MouseButton.RIGHT)
        }
    }

    private fun doPlaceAttempt(raytrace: MovingObjectPosition?, lastClick: Boolean, onSuccess: () -> Unit = { }) {
        val player = mc.thePlayer ?: return
        val world = mc.theWorld ?: return

        val stack = player.hotBarSlot(SilentHotbar.currentSlot).stack ?: return

        if (stack.item !is ItemBlock || InventoryUtils.BLOCK_BLACKLIST.contains((stack.item as ItemBlock).block)) {
            return
        }

        raytrace ?: return

        val block = stack.item as ItemBlock

        val canPlaceOnUpperFace = block.canPlaceBlockOnSide(
            world, raytrace.blockPos, EnumFacing.UP, player, stack
        )

        val shouldPlace = if (placementAttempt == "Fail") {
            !block.canPlaceBlockOnSide(world, raytrace.blockPos, raytrace.sideHit, player, stack)
        } else {
            if (shouldKeepLaunchPosition) {
                raytrace.blockPos.y == launchY - 1 && !canPlaceOnUpperFace
            } else if (shouldPlaceHorizontally) {
                !canPlaceOnUpperFace
            } else {
                raytrace.blockPos.y <= player.posY.toInt() - 1 && !(raytrace.blockPos.y == player.posY.toInt() - 1 && canPlaceOnUpperFace && raytrace.sideHit == EnumFacing.UP)
            }
        }

        if (!raytrace.typeOfHit.isBlock || !shouldPlace) {
            return
        }

        tryToPlaceBlock(stack, raytrace.blockPos, raytrace.sideHit, raytrace.hitVec, attempt = true) { onSuccess() }

        // Since we violate vanilla slot switch logic if we send the packets now, we arrange them for the next tick
        if (lastClick) {
            findBlockToSwitchNextTick(stack)
        }

        if (trackCPS) {
            CPSCounter.registerClick(CPSCounter.MouseButton.RIGHT)
        }
    }

    // Disabling module
    override fun onDisable() {
        RotationUtils.cancelTargetRotation(options, immediate = true)
        TickScheduler.cancel(eagleSneakTask)
        TickScheduler.cancel(eagleGroundBlockTask)

        val player = mc.thePlayer

        if (!GameSettings.isKeyDown(mc.gameSettings.keyBindSneak)) {
            mc.gameSettings.keyBindSneak.pressed = false
            if (eagleSneaking && player?.isSneaking == true) {
                //sendPacket(C0BPacketEntityAction(player, C0BPacketEntityAction.Action.STOP_SNEAKING))

                /**
                 * Should prevent false flag by some AntiCheat (Ex: Verus)
                 */
                player.isSneaking = false
            }
        }

        if (!GameSettings.isKeyDown(mc.gameSettings.keyBindRight)) {
            mc.gameSettings.keyBindRight.pressed = false
        }
        if (!GameSettings.isKeyDown(mc.gameSettings.keyBindLeft)) {
            mc.gameSettings.keyBindLeft.pressed = false
        }

        if (autoF5) {
            mc.gameSettings.thirdPersonView = 0
        }

        placeRotation = null
        godBridgeTargetRotation = null
        blocksPlacedUntilJump = 0
        mc.timer.timerSpeed = 1f

        SilentHotbar.resetSlot(this)

        options.instant = false
    }

    // Entity movement event
    val onMove = handler<MoveEvent> { event ->
        val player = mc.thePlayer ?: return@handler

        if (!safeWalkValue.isActive() || shouldGoDown) {
            return@handler
        }

        if (airSafe || player.onGround) {
            event.isSafeWalk = true
        }
    }

    val jumpHandler = handler<JumpEvent> { event ->
        if (!jumpStrafe) return@handler

        if (event.eventState == EventState.POST) {
            MovementUtils.strafe(
                (if (!isLookingDiagonally) jumpStraightStrafe else jumpDiagonalStrafe).random()
            )
        }
    }

    // Visuals
    val onRender3D = handler<Render3DEvent> {
        val player = mc.thePlayer ?: return@handler

        val shouldBother =
            !(shouldGoDown || scaffoldMode == "Expand" && expandLength > 1) && extraClicks && (player.isMoving || MovementUtils.speed > 0.03)

        if (shouldBother) {
            currRotation.let {
                performBlockRaytrace(it, mc.playerController.blockReachDistance)?.let { raytrace ->
                    val timePassed = System.currentTimeMillis() - extraClick.lastClick >= extraClick.delay

                    if (raytrace.typeOfHit.isBlock && timePassed) {
                        extraClick = ExtraClickInfo(
                            TimeUtils.randomClickDelay(extraClickCPS.first, extraClickCPS.last),
                            System.currentTimeMillis(),
                            extraClick.clicks + 1
                        )
                    }
                }
            }
        }

        if (!mark) {
            return@handler
        }

        repeat(if (scaffoldMode == "Expand") expandLength + 1 else 2) {
            val yaw = player.rotationYaw.toRadiansD()
            val x = if (omniDirectionalExpand) -sin(yaw).roundToInt() else player.horizontalFacing.directionVec.x
            val z = if (omniDirectionalExpand) cos(yaw).roundToInt() else player.horizontalFacing.directionVec.z
            val blockPos = BlockPos(
                player.posX + x * it,
                if (shouldKeepLaunchPosition && launchY <= player.posY) launchY - 1.0 else player.posY - (if (isHalfBlockLevel(player.posY)) 0.0 else 1.0) - if (shouldGoDown) 1.0 else 0.0,
                player.posZ + z * it
            )
            val placeInfo = PlaceInfo.get(blockPos)

            if (blockPos.isReplaceable && placeInfo != null) {
                RenderUtils.drawBlockBox(blockPos, Color(68, 117, 255, 100), false)
                return@handler
            }
        }
    }

    /**
     * Search for placeable block
     *
     * @param blockPosition pos
     * @param raycast visible
     * @param area spot
     * @return
     */

    fun search(
        blockPosition: BlockPos,
        raycast: Boolean,
        area: Boolean,
        horizontalOnly: Boolean = false,
    ): Boolean {
        val player = mc.thePlayer ?: return false

        options.instant = false

        if (!blockPosition.isReplaceable) {
            if (autoF5) mc.gameSettings.thirdPersonView = 0
            return false
        } else {
            if (autoF5 && mc.gameSettings.thirdPersonView != 1) mc.gameSettings.thirdPersonView = 1
        }

        val maxReach = mc.playerController.blockReachDistance

        val eyes = player.eyes
        var placeRotation: PlaceRotation? = null

        var currPlaceRotation: PlaceRotation?

        for (side in EnumFacing.entries) {
            if (horizontalOnly && side.axis == EnumFacing.Axis.Y) {
                continue
            }

            val neighbor = blockPosition.offset(side)

            if (!neighbor.canBeClicked()) {
                continue
            }

            if (!area || isGodBridgeBehaviorEnabled) {
                currPlaceRotation =
                    findTargetPlace(blockPosition, neighbor, Vec3(0.5, 0.5, 0.5), side, eyes, maxReach, raycast)
                        ?: continue

                placeRotation = compareDifferences(currPlaceRotation, placeRotation)
            } else {
                for (x in 0.1..0.9) {
                    for (y in 0.1..0.9) {
                        for (z in 0.1..0.9) {
                            currPlaceRotation =
                                findTargetPlace(blockPosition, neighbor, Vec3(x, y, z), side, eyes, maxReach, raycast)
                                    ?: continue

                            placeRotation = compareDifferences(currPlaceRotation, placeRotation)
                        }
                    }
                }
            }
        }

        placeRotation ?: return false

        if (currentRotationsActive && !shouldUseGodBridgeRotations) {
            val rotationDifference = rotationDifference(placeRotation.rotation, currRotation)
            val rotationDifference2 = rotationDifference(placeRotation.rotation / 90F, currRotation / 90F)

            val simPlayer = SimulatedPlayer.fromClientPlayer(player.movementInput)
            simPlayer.tick()

            // We don't want to use block safe all the time, so we check if it's not needed.
            options.instant =
                blockSafe && simPlayer.fallDistance > player.fallDistance + 0.05 && rotationDifference > rotationDifference2 / 2

            setRotation(placeRotation.rotation, if (scaffoldMode == "Telly") 1 else options.resetTicks)
        }

        this.placeRotation = placeRotation
        return true
    }

    /**
     * For expand scaffold, fixes vector values that should match according to direction vector
     */
    private fun modifyVec(original: Vec3, direction: EnumFacing, pos: Vec3, shouldModify: Boolean): Vec3 {
        if (!shouldModify) {
            return original
        }

        val x = original.xCoord
        val y = original.yCoord
        val z = original.zCoord

        val side = direction.opposite

        return when (side.axis ?: return original) {
            EnumFacing.Axis.Y -> Vec3(x, pos.yCoord + side.directionVec.y.coerceAtLeast(0), z)
            EnumFacing.Axis.X -> Vec3(pos.xCoord + side.directionVec.x.coerceAtLeast(0), y, z)
            EnumFacing.Axis.Z -> Vec3(x, y, pos.zCoord + side.directionVec.z.coerceAtLeast(0))
        }

    }

    private fun findTargetPlace(
        pos: BlockPos, offsetPos: BlockPos, vec3: Vec3, side: EnumFacing, eyes: Vec3, maxReach: Float, raycast: Boolean,
    ): PlaceRotation? {
        val world = mc.theWorld ?: return null

        val vec = (Vec3(pos) + vec3).addVector(
            side.directionVec.x * vec3.xCoord, side.directionVec.y * vec3.yCoord, side.directionVec.z * vec3.zCoord
        )

        val distance = eyes.distanceTo(vec)

        if (raycast && (distance > maxReach || world.rayTraceBlocks(eyes, vec, false, true, false) != null)) {
            return null
        }

        val diff = vec - eyes

        if (side.axis != EnumFacing.Axis.Y) {
            val dist = abs(if (side.axis == EnumFacing.Axis.Z) diff.zCoord else diff.xCoord)

            if (dist < minDist && scaffoldMode != "Telly") {
                return null
            }
        }

        val baseRotation = toRotation(vec, false).fixedSensitivity()
        val rotation = applyRotationMode(baseRotation)
        val rotationForPlacement = if (usesLegacyRotationPlacement) baseRotation else rotation

        // If the current rotation already looks at the target block and side, then return right here
        performBlockRaytrace(currRotation, maxReach)?.let { raytrace ->
            if (raytrace.typeOfHit.isBlock && raytrace.blockPos == offsetPos && (!raycast || raytrace.sideHit == side.opposite)) {
                return PlaceRotation(
                    PlaceInfo(
                        raytrace.blockPos, side.opposite, modifyVec(raytrace.hitVec, side, Vec3(offsetPos), !raycast)
                    ), currRotation
                )
            }
        }

        val raytrace = performBlockRaytrace(rotationForPlacement, maxReach) ?: return null
        val validTarget = raytrace.typeOfHit.isBlock && raytrace.blockPos == offsetPos
        val validSide = !raycast || raytrace.sideHit == side.opposite
        val rotationReady = canUpdateRotation(currRotation, rotationForPlacement, 1)

        if (validTarget && validSide && rotationReady) {
            return PlaceRotation(
                PlaceInfo(
                    raytrace.blockPos, side.opposite, modifyVec(raytrace.hitVec, side, Vec3(offsetPos), !raycast)
                ), rotation
            )
        }

        return null
    }

    private fun performBlockRaytrace(rotation: Rotation, maxReach: Float): MovingObjectPosition? {
        val player = mc.thePlayer ?: return null
        val world = mc.theWorld ?: return null

        val eyes = player.eyes
        val rotationVec = getVectorForRotation(rotation)

        val reach = eyes + (rotationVec * maxReach.toDouble())

        return world.rayTraceBlocks(eyes, reach, false, false, true)
    }

    private fun compareDifferences(
        new: PlaceRotation, old: PlaceRotation?, rotation: Rotation = currRotation,
    ): PlaceRotation {
        if (old == null || rotationDifference(new.rotation, rotation) < rotationDifference(old.rotation, rotation)) {
            return new
        }

        return old
    }

    private fun findBlockToSwitchNextTick(stack: ItemStack) {
        if (autoBlock in arrayOf("Off", "Switch")) return

        val switchAmount = if (earlySwitch) amountBeforeSwitch else 0

        if (stack.stackSize > switchAmount) return

        val switchSlot = if (earlySwitch) {
            InventoryUtils.findBlockStackInHotbarGreaterThan(amountBeforeSwitch) ?: InventoryUtils.findBlockInHotbar()
            ?: return
        } else {
            InventoryUtils.findBlockInHotbar()
        } ?: return

        SilentHotbar.selectSlotSilently(
            this,
            switchSlot,
            render = autoBlock in arrayOf("Pick", "FakeSpoof"),
            renderFirstPerson = autoBlock == "Pick",
            resetManually = true
        )
    }

    private fun updatePlacedBlocksForTelly() {
        if (blocksUntilAxisChange > horizontalPlacements + verticalPlacements) {
            blocksUntilAxisChange = 0

            horizontalPlacements = horizontalPlacementsRange.random()
            verticalPlacements = verticalPlacementsRange.random()
            return
        }

        blocksUntilAxisChange++
    }

    private fun advancePlaceYawJitter() {
        if (scaffoldMode != "Telly") return
        // pick a new nonzero step different from the last so consecutive place yaws never repeat
        placeYawJitterSteps = (-3..3).filter { it != 0 && it != placeYawJitterSteps }.random()
    }

    private fun tryToPlaceBlock(
        stack: ItemStack, clickPos: BlockPos, side: EnumFacing, hitVec: Vec3, attempt: Boolean = false,
        onSuccess: () -> Unit = { }
    ): Boolean {
        val thePlayer = mc.thePlayer ?: return false

        val prevSize = stack.stackSize
        val suppressFirstPersonSwitchAnimation = autoBlock == "FakeSpoof" && SilentHotbar.isSlotModified(this)
        val shouldSuppressSprint = sprint && sprintMode == "MotionSprint" && Sprint.packetsEnabled

        val clickedSuccessfully = thePlayer.onPlayerRightClick(clickPos, side, hitVec, stack)
        // Apply MotionSprint to the following movement tick so the local speed and wire state agree.

        if (clickedSuccessfully && shouldSuppressSprint && thePlayer.isMoving) {
            suppressSprintForPlacement = true
        }
        if (clickedSuccessfully) {
            if (!attempt) {
                delayTimer.reset()

                if (thePlayer.onGround) {
                    thePlayer.motionX *= speedModifier
                    thePlayer.motionZ *= speedModifier
                }
            }

            if (swing) thePlayer.swingItem()
            else sendPacket(C0APacketAnimation())

            if (isManualJumpOptionActive) blocksPlacedUntilJump++

            updatePlacedBlocksForTelly()
            advancePlaceYawJitter()

            if (stack.stackSize <= 0) {
                thePlayer.inventory.mainInventory[SilentHotbar.currentSlot] = null
                ForgeCompat.onPlayerDestroyItem(thePlayer, stack)
            } else if (!suppressFirstPersonSwitchAnimation && (stack.stackSize != prevSize || mc.playerController.isInCreativeMode)) {
                mc.entityRenderer.itemRenderer.resetEquippedProgress()
            }

            placeRotation = null

            placedBlocksWithoutEagle++

            onSuccess()
        } else {
            if (thePlayer.sendUseItem(stack) && !suppressFirstPersonSwitchAnimation) {
                mc.entityRenderer.itemRenderer.resetEquippedProgress2()
            }
        }

        return clickedSuccessfully
    }

    fun handleMovementOptions(input: MovementInput) {
        val player = mc.thePlayer ?: return

        if (!state) {
            return
        }

        if (!slow && speedLimiter && MovementUtils.speed > speedLimit) {
            input.moveStrafe = 0f
            input.moveForward = 0f
            return
        }

        when (zitterMode.lowercase()) {
            "off" -> {
                return
            }

            "smooth" -> {
                val notOnGround = !player.onGround || !player.isCollidedVertically

                if (player.onGround) {
                    input.sneak = eagleSneaking || GameSettings.isKeyDown(mc.gameSettings.keyBindSneak)
                }

                if (input.jump || mc.gameSettings.keyBindJump.isKeyDown || notOnGround) {
                    zitterTickTimer.reset()

                    if (useSneakMidAir) {
                        input.sneak = true
                    }

                    if (!notOnGround && !input.jump) {
                        // Attempt to move against the direction
                        input.moveStrafe = if (zitterDirection) 1f else -1f
                    } else {
                        input.moveStrafe = 0f
                    }

                    zitterDirection = !zitterDirection

                    // Recreate input in case the user was indeed pressing inputs
                    if (mc.gameSettings.keyBindLeft.isKeyDown) {
                        input.moveStrafe++
                    }

                    if (mc.gameSettings.keyBindRight.isKeyDown) {
                        input.moveStrafe--
                    }
                    return
                }

                if (zitterTickTimer.hasTimePassed()) {
                    zitterDirection = !zitterDirection
                    zitterTickTimer.reset()
                } else {
                    zitterTickTimer.update()
                }

                if (zitterDirection) {
                    input.moveStrafe = -1f
                } else {
                    input.moveStrafe = 1f
                }
            }

            "teleport" -> {
                MovementUtils.strafe(zitterSpeed)
                val yaw = (player.rotationYaw + if (zitterDirection) 90.0 else -90.0).toRadians()
                player.motionX -= sin(yaw) * zitterStrength
                player.motionZ += cos(yaw) * zitterStrength
                zitterDirection = !zitterDirection
            }
        }
    }

    private var isOnRightSide = false

    val canSprint: Boolean
        get() {
            val player = mc.thePlayer ?: return false

            return when (sprintMode) {
                "OnlyOnGround" -> player.onGround
                "OnlyInAir" -> !player.onGround
                else -> true
            }
        }

    private fun movementDirectionYaw(): Float = MovementUtils.direction.toDegreesF()

    private fun backwardsPitch(yaw: Float): Float = if ((round(yaw / 45f) * 45f) % 90f == 0f) 82f else 78f

    private fun applyRotationMode(baseRotation: Rotation): Rotation {
        val player = mc.thePlayer ?: return baseRotation

        val roundYaw90 = round(baseRotation.yaw / 90f) * 90f
        val roundYaw45 = round(baseRotation.yaw / 45f) * 45f
        val movingYaw = movementDirectionYaw() - 180f

        val rotation = when (activeRotationMode) {
            "Stabilized" -> Rotation(roundYaw45, baseRotation.pitch)
            "ReverseYaw" -> Rotation(if (!isLookingDiagonally) roundYaw90 else roundYaw45, baseRotation.pitch)
            "AAC" -> Rotation(
                player.rotationYaw + if (player.movementInput.moveForward < 0) 0f else 180f + aacYawOffset,
                baseRotation.pitch
            )
            "Custom" -> Rotation(player.rotationYaw + customYaw, customPitch)
            "Backwards" -> {
                val yaw = round(movingYaw / 45f) * 45f
                Rotation(yaw, backwardsPitch(yaw))
            }
            "Advanced" -> {
                val advancedYaw = when (advancedYawMode) {
                    "Offset" -> baseRotation.yaw + advancedYawOffset
                    "Static" -> player.rotationYaw + advancedYawStatic
                    "RoundStatic" -> round((player.rotationYaw + advancedYawStatic) / advancedYawRoundValue) * advancedYawRoundValue
                    "Vanilla" -> baseRotation.yaw
                    "Round" -> round(baseRotation.yaw / advancedYawRoundValue) * advancedYawRoundValue
                    "MoveDirection" -> movingYaw
                    "OffsetMove" -> movingYaw + advancedYawMoveOffset
                    "RoundMoveDir" -> round((baseRotation.yaw - movingYaw) / advancedYawRoundValue) * advancedYawRoundValue + movingYaw
                    else -> baseRotation.yaw
                }
                val advancedPitch = when (advancedPitchMode) {
                    "Offset" -> baseRotation.pitch + advancedPitchOffset
                    "Static" -> advancedPitchStatic
                    "Backwards" -> backwardsPitch(advancedYaw)
                    else -> baseRotation.pitch
                }
                Rotation(advancedYaw, advancedPitch)
            }
            else -> baseRotation
        }

        // Anti-DuplicateRotPlace: Telly's mode-quantized place yaw is bit-identical every place, so
        // GrimAC sees a repeated yaw delta and flags. Nudge by a GCD-quantized step (a multiple of the
        // sensitivity GCD, so AimA/GCD detection stays clean); the step advances only per successful
        // place, keeping every candidate within one search consistent while consecutive places differ
        // by >= 1 GCD (well above the 0.0001 duplicate threshold, still on the block face).
        if (scaffoldMode == "Telly") {
            return Rotation(
                rotation.yaw + placeYawJitterSteps * getFixedAngleDelta(),
                rotation.pitch
            ).fixedSensitivity()
        }

        return rotation.fixedSensitivity()
    }

    /**
     * God-bridge rotation generation method.
     *
     * Credits to @opZywl
     */
    private fun generateGodBridgeRotations(ticks: Int) {
        val player = mc.thePlayer ?: return

        val direction = if (options.applyServerSide) {
            MovementUtils.direction.toDegreesF() + 180f
        } else MathHelper.wrapAngleTo180_float(player.rotationYaw)

        val movingYaw = round(direction / 45) * 45

        val steps45 = arrayListOf(-135f, -45f, 45f, 135f)

        val isMovingStraight = if (options.applyServerSide) {
            movingYaw % 90 == 0f
        } else movingYaw in steps45 && player.movementInput.isSideways

        if (!player.isNearEdge(2.5f)) return

        if (!player.isMoving) {
            placeRotation?.run {
                val axisMovement = floor(this.rotation.yaw / 90) * 90

                val yaw = axisMovement + 45f
                val pitch = 75f

                setRotation(Rotation(yaw, pitch), ticks)
                return
            }

            if (!options.keepRotation) return
        }

        val rotation = if (isMovingStraight) {
            if (player.onGround) {
                isOnRightSide = floor(player.posX + cos(movingYaw.toRadians()) * 0.5) != floor(player.posX) || floor(
                    player.posZ + sin(movingYaw.toRadians()) * 0.5
                ) != floor(player.posZ)

                val posInDirection =
                    BlockPos(player.positionVector.offset(EnumFacing.fromAngle(movingYaw.toDouble()), 0.6))

                val isLeaningOffBlock = player.position.down().block == air
                val nextBlockIsAir = posInDirection.down().block == air

                if (isLeaningOffBlock && nextBlockIsAir) {
                    isOnRightSide = !isOnRightSide
                }
            }

            val side = if (options.applyServerSide) {
                if (isOnRightSide) 45f else -45f
            } else 0f

            Rotation(movingYaw + side, if (useOptimizedPitch) 73.5f else customGodPitch)
        } else {
            Rotation(movingYaw, 75.6f)
        }.fixedSensitivity()

        godBridgeTargetRotation = rotation

        setRotation(rotation, ticks)
    }

    override val tag
        get() = if (towerMode != "None") ("$scaffoldMode | $towerMode") else scaffoldMode

    data class ExtraClickInfo(val delay: Int, val lastClick: Long, var clicks: Int)
}
