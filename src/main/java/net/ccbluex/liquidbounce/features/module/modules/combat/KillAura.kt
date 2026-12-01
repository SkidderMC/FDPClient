/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.FDPClient
import net.ccbluex.liquidbounce.config.*
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.Backtrack.runWithSimulatedPosition
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.features.module.modules.player.Blink
import net.ccbluex.liquidbounce.features.module.modules.other.Fucker
import net.ccbluex.liquidbounce.features.module.modules.other.Nuker
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.*
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Text
import net.ccbluex.liquidbounce.ui.font.Fonts
import net.ccbluex.liquidbounce.utils.*
import net.ccbluex.liquidbounce.utils.attack.CPSCounter
import net.ccbluex.liquidbounce.utils.attack.CooldownHelper.getAttackCooldownProgress
import net.ccbluex.liquidbounce.utils.attack.CooldownHelper.resetLastAttackedTicks
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.attack.TargetPriority
import net.ccbluex.liquidbounce.utils.attack.TargetTracker
import net.ccbluex.liquidbounce.utils.client.BlinkUtils
import net.ccbluex.liquidbounce.utils.client.ClientUtils.runTimeTicks
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPackets
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.entity.PositionExtrapolation
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils.serverOpenInventory
import net.ccbluex.liquidbounce.utils.inventory.ItemUtils.isConsumingItem
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.movement.MovementUtils
import net.ccbluex.liquidbounce.utils.render.ColorSettingsInteger
import net.ccbluex.liquidbounce.utils.render.Render3D
import net.ccbluex.liquidbounce.utils.rotation.RandomizationSettings
import net.ccbluex.liquidbounce.utils.rotation.RaycastUtils.raycastEntity
import net.ccbluex.liquidbounce.utils.rotation.RaycastUtils.runWithModifiedRaycastResult
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationPriority
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.PostRotationExecutor
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.getVectorForRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.isRotationFaced
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.isVisible
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.rotationDifference
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.searchCenter
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.serverRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.toRotation
import net.ccbluex.liquidbounce.utils.rotation.point.PointTracker
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.ccbluex.liquidbounce.utils.timing.TickedActions.nextTick
import net.ccbluex.liquidbounce.utils.timing.ClickPattern
import net.ccbluex.liquidbounce.utils.timing.ClickPatterns
import net.ccbluex.liquidbounce.utils.timing.Clicker
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.client.gui.ScaledResolution
import net.minecraft.client.gui.inventory.GuiContainer
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.item.EntityArmorStand
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.item.*
import net.minecraft.network.Packet
import net.minecraft.network.play.client.C00PacketKeepAlive
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.client.C02PacketUseEntity.Action.*
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.network.play.client.C07PacketPlayerDigging
import net.minecraft.network.play.client.C07PacketPlayerDigging.Action.RELEASE_USE_ITEM
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement
import net.minecraft.network.play.client.C09PacketHeldItemChange
import net.minecraft.network.play.client.C0FPacketConfirmTransaction
import net.minecraft.network.play.server.S14PacketEntity
import net.minecraft.network.play.server.S18PacketEntityTeleport
import net.minecraft.potion.Potion
import net.minecraft.util.*
import org.lwjgl.input.Keyboard
import org.lwjgl.opengl.GL11
import java.awt.Color
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

object KillAura : Module("KillAura", Category.COMBAT, Category.SubCategory.COMBAT_RAGE, Keyboard.KEY_G) {
    /**
     * OPTIONS
     */

    private val simulateCooldown by boolean("SimulateCooldown", false)
        .describe("Wait for the vanilla attack cooldown.")
    private val simulateDoubleClicking by boolean("SimulateDoubleClicking", false) { !simulateCooldown }
        .describe("Occasionally click twice in a tick like a human.")

    // CPS - Attack speed. BlinkS paces its own hits, so CPS is hidden there.
    private val cps by intRange("CPS", 5..8, 1..50) {
        !simulateCooldown
    }.onChanged {
        attackDelay = clicker.nextDelay(clickPattern, it.first, it.last)
    }

    private val clickPatternValue = choices("ClickPattern", ClickPatterns.names, "Stabilized") { !simulateCooldown }
    private val clickPatternName: String by clickPatternValue
    private val clickPattern: ClickPattern get() = ClickPatterns.byName(clickPatternName)
    private val clicker = Clicker()

    private val hurtTime by int("HurtTime", 10, 0..10) { !simulateCooldown }
        .describe("Only attack when target hurt-time is at or below this.")

    private val activationSlot by boolean("ActivationSlot", false)
        .describe("Only run while a specific hotbar slot is held.")
    private val preferredSlot by int("PreferredSlot", 1, 1..9) { activationSlot }
        .describe("Hotbar slot that activates the aura.")

    private val clickOnly by boolean("ClickOnly", false)
        .describe("Only attack while the attack key is held.")

    // Range
    // TODO: Make block range independent from attack range
    private val range: Float by float("Range", 3.7f, 1f..8f).onChanged {
        blockRange = blockRange.coerceAtMost(it)
    }
    private val scanRange by float("ScanRange", 2f, 0f..10f)
        .describe("Extra range used to search for the aim spot.")
    private val throughWallsRange by float("ThroughWallsRange", 3f, 0f..8f)
        .describe("Max distance to attack targets through walls.")
    private val rangeSprintReduction by float("RangeSprintReduction", 0f, 0f..0.4f)
        .describe("Range reduction applied while sprinting.")
    private val rangeChance by int("RangeChance", 100, 1..100, "%")
        .describe("Chance to use the full range each roll.")
    private var rolledRange = -1f
    private var rangeRollCounter = 0

    // Modes
    private val priority by choices(
        "Priority", arrayOf(
            "Health",
            "Distance",
            "Direction",
            "LivingTime",
            "Armor",
            "HurtResistance",
            "HurtTime",
            "HealthAbsorption",
            "RegenAmplifier",
            "OnLadder",
            "InLiquid",
            "InWeb"
        ), "Armor"
    )
    private val targetMode by choices("TargetMode", arrayOf("Single", "Switch", "Multi"), "Switch")
        .describe("How many targets to engage at once.")
    private val stickyTarget by boolean("StickyTarget", false) { targetMode == "Single" }
        .describe("Keep the current target while valid instead of re-picking each tick.")
    private val limitedMultiTargets by int("LimitedMultiTargets", 0, 0..50) { targetMode == "Multi" }
        .describe("Max targets to hit in multi mode, 0 is no limit.")
    private val maxSwitchFOV by float("MaxSwitchFOV", 90f, 30f..180f) { targetMode == "Switch" }
        .describe("Max angle to switch to another target.")

    private val targetTracker = TargetTracker(
        range = { maxRange },
        fov = { fov },
        distance = { entity ->
            Backtrack.runWithNearestTrackedDistance(entity) {
                mc.thePlayer?.getDistanceToEntityBox(entity) ?: Double.MAX_VALUE
            }
        },
    )

    // Delay
    private val switchDelay by int("SwitchDelay", 15, 1..1000) { targetMode == "Switch" }
        .describe("Delay before switching targets.")

    // Bypass
    private val swing by boolean("Swing", true)
        .describe("Swing the arm when attacking.")
    private val keepSprintMode by choices("KeepSprint", arrayOf("Standard", "Watchdog", "Off"), "Standard")
        .describe(
            "Standard: keep sprinting after the hit. Watchdog: stop sprinting one tick before the hit, " +
                "hit at walking speed and resume one tick after. Off: vanilla cancels sprint."
        )

    // Settings
    private val autoF5 by boolean("AutoF5", false)
        .describe("Switch to third person while a target exists.")
    private val onSwording by boolean("OnSwording", true)
        .describe("Only attack while holding a sword.")
    private val onScaffold by boolean("OnScaffold", false)
        .describe("Allow attacking while scaffolding.")
    private val onDestroyBlock by boolean("OnDestroyBlock", false)
        .describe("Allow attacking while breaking blocks.")

    private val postRotationAttack by boolean("PostRotationAttack", false)
        .describe("Attack only after the rotation reaches the target.")
    private val noScaffold by boolean("NoScaffold", false)
        .describe("Disable the aura while Scaffold is on.")
    private val noFly by boolean("NoFly", false)
        .describe("Disable the aura while Flight is on.")
    private val noEat by boolean("NoEat", false)
        .describe("Disable the aura while eating or drinking.")
    private val noBlocking by boolean("NoBlocking", false)
        .describe("Disable the aura while using a block item.")
    private val blinkCheck by boolean("BlinkCheck", false)
        .describe("Disable the aura while Blink is on.")

    // AutoBlock
    val autoBlock by choices(
        "AutoBlock", arrayOf("Off", "Packet", "Fake", "BlinkS"), "Packet"
    ).describe(
        "How to auto block with a sword. BlinkS: slot-swap blink cycle."
    )
    private val blockMaxRange by float("BlockMaxRange", 3f, 0f..8f) {
        autoBlock == "Packet" || autoBlock == "BlinkS"
    }
        .describe("Max distance at which auto block engages.")

    /** Both blink paths drive the same queue, abort path and tick ownership. */
    private val isBlinkAutoBlock: Boolean
        get() = autoBlock == "BlinkS"

    private val unblockMode by choices(
        "UnblockMode", arrayOf("Stop", "Switch", "Empty"), "Stop"
    ) { autoBlock == "Packet" }
    private val releaseAutoBlock by boolean("ReleaseAutoBlock", true) {
        autoBlock !in arrayOf(
            "Off", "Fake", "BlinkS"
        )
    }
        .describe("Release the block before each attack.")
    private val forceBlockRenderOption by boolean("ForceBlockRender", true) {
        autoBlock !in arrayOf(
            "Off", "Fake", "BlinkS"
        ) && releaseAutoBlock
    }

    /** All blink modes force the pose, so the option is hidden there and this stays true. */
    val forceBlockRender: Boolean
        get() = isBlinkAutoBlock || forceBlockRenderOption
    private val ignoreTickRule by boolean("IgnoreTickRule", false) {
        autoBlock !in arrayOf(
            "Off", "Fake"
        ) && releaseAutoBlock
    }
    private val blockRate by int("BlockRate", 100, 1..100) {
        autoBlock !in arrayOf(
            "Off", "Fake", "BlinkS"
        ) && releaseAutoBlock
    }
        .describe("Chance to actually block on each attack.")

    private val uncpAutoBlock by boolean("UpdatedNCPAutoBlock", false) {
        autoBlock !in arrayOf(
            "Off", "Fake", "BlinkS"
        ) && !releaseAutoBlock
    }

    private val switchStartBlock by boolean("SwitchStartBlock", false) {
        autoBlock !in arrayOf("Off", "Fake", "BlinkS")
    }
        .describe("Switch slot when starting to block.")

    private val interactAutoBlock by boolean("InteractAutoBlock", true) {
        autoBlock !in arrayOf("Off", "Fake")
    }
        .describe("Send an interact packet when starting to block.")

    val blinkAutoBlock by boolean("BlinkAutoBlock", false) { autoBlock !in arrayOf("Off", "Fake", "BlinkS") }
        .describe("Use blink while auto blocking.")

    private val blinkBlockTicks by int("BlinkBlockTicks", 3, 2..5) {
        autoBlock !in arrayOf(
            "Off", "Fake", "BlinkS"
        ) && blinkAutoBlock
    }

    // BlinkS — x: [C09 away][C03]; x+1: [C09 back][C03][C0A C02][interact x2][C08]; then unblink.
    private val blinkSC08TicksMin by int("BlinkSC08TicksMin", 1, 1..3) {
        autoBlock == "BlinkS"
    }.describe("Minimum number of ticks the C08 block is held in a BlinkS cycle.")

    private val blinkSC08TicksMax by int("BlinkSC08TicksMax", 1, 1..3) {
        autoBlock == "BlinkS"
    }.describe("Maximum number of ticks the C08 block is held in a BlinkS cycle.")

    private val blinkSC07Chance by int("BlinkSC07Chance", 0, 0..100, "%") {
        autoBlock == "BlinkS"
    }.describe("Chance to send a C07 release right before the outbound C09 on the first BlinkS tick.")

    private val blinkSEarlyHitChance by int("BlinkSEarlyHitChance", 0, 0..100, "%") {
        autoBlock == "BlinkS"
    }.describe(
        "Chance to pull the return C09 and the hit into the x tick: [C09 away][C09 back][C0A C02]. " +
            "x+1 then keeps only the interact pair and C08, with no C09."
    )

    private val blinkSXHit by boolean("BlinkSXHit", false) {
        autoBlock == "BlinkS"
    }.describe(
        "Non-EarlyHit only: if the target's hurt-time already allows damage on the x tick, hit there and " +
            "skip x+1; otherwise x+1 keeps its hit exactly as before."
    )

    // AutoBlock conditions
    private val smartAutoBlock by boolean("SmartAutoBlock", false) { autoBlock == "Packet" }
        .describe("Only block when it is actually useful.")

    // Ignore all blocking conditions, except for block rate, when standing still
    private val forceBlock by boolean("ForceBlockWhenStill", true) { smartAutoBlock }
        .describe("Always block when standing still.")

    // Don't block if target isn't holding a sword or an axe
    private val checkWeapon by boolean("CheckEnemyWeapon", true) { smartAutoBlock }
        .describe("Only block when the target holds a sword or axe.")

    // TODO: Make block range independent from attack range
    private var blockRange: Float by float("BlockRange", range, 1f..8f) {
        smartAutoBlock
    }.onChange { _, new ->
        new.coerceAtMost(this@KillAura.range)
    }

    // Don't block when you can't get damaged
    private val maxOwnHurtTime by int("MaxOwnHurtTime", 3, 0..10) { smartAutoBlock }
        .describe("Skip blocking when your hurt-time is above this.")

    // Don't block if target isn't looking at you
    private val maxDirectionDiff by float("MaxOpponentDirectionDiff", 60f, 30f..180f) { smartAutoBlock }
        .describe("Skip blocking if the target is not facing you.")

    // Don't block if target is swinging an item and therefore cannot attack
    private val maxSwingProgress by int("MaxOpponentSwingProgress", 1, 0..5) { smartAutoBlock }
        .describe("Skip blocking while the target is mid-swing.")

    // Rotations
    private val options = RotationSettings(this).withoutKeepRotation().withRequestPriority(RotationPriority.HIGH)
    private val pointTracker = PointTracker().also { addValue(it) }

    // Raycast
    private val raycastValue = boolean("RayCast", true) { options.rotationsActive }
        .describe("Require a raycast hit to confirm the target.")
    private val raycast by raycastValue
    private val raycastIgnored by boolean(
        "RayCastIgnored", false
    ) { raycastValue.isActive() && options.rotationsActive }
    private val livingRaycast by boolean("LivingRayCast", true) { raycastValue.isActive() && options.rotationsActive }
        .describe("Only count living entities for the raycast.")
    private val raytraceMode by choices("Raytrace", arrayOf("Normal", "Strict"), "Normal") { raycastValue.isActive() && options.rotationsActive }
        .describe("How strictly the raycast must land on the target.")

    // Hit delay
    private val useHitDelay by boolean("UseHitDelay", false)
        .describe("Delay hits after the raycast target type changes.")
    private val hitDelayTicks by int("HitDelayTicks", 1, 1..5) { useHitDelay }
        .describe("Ticks to wait after a target type change.")

    private val generateClicksBasedOnDist by boolean("GenerateClicksBasedOnDistance", false)
        .describe("Scale clicks by distance to the target.")
    private val cpsMultiplier by intRange("CPS-Multiplier", 1..2, 1..10) { generateClicksBasedOnDist }
        .describe("Multiplier range for distance-based clicks.")
    private val distanceFactor by floatRange("DistanceFactor", 5F..10F, 1F..10F) { generateClicksBasedOnDist }
        .describe("Distance divisor used to scale clicks.")

    private val generateSpotBasedOnDistance by boolean("GenerateSpotBasedOnDistance", false) { options.rotationsActive }
    private val stickyAim by boolean("StickyAim", false) { options.rotationsActive }
    private val usePointTracker by boolean("UsePointTracker", false) { options.rotationsActive }
        .describe("Pick aim spot scaled by distance to target.")

    private val randomization = RandomizationSettings(this) { options.rotationsActive }
    private val outBorder by boolean("OutBorder", false) { options.rotationsActive }
        .describe("Aim at the edge of the hitbox at times.")

    private val highestBodyPointToTargetValue = choices(
        "HighestBodyPointToTarget", arrayOf("Head", "Body", "Feet"), "Head"
    ) {
        options.rotationsActive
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
        options.rotationsActive
    }.onChange { _, new ->
        val newPoint = RotationUtils.BodyPoint.fromString(new)
        val highestPoint = RotationUtils.BodyPoint.fromString(highestBodyPointToTarget)
        val coercedPoint = RotationUtils.coerceBodyPoint(newPoint, RotationUtils.BodyPoint.FEET, highestPoint)
        coercedPoint.displayName
    }

    private val lowestBodyPointToTarget: String by lowestBodyPointToTargetValue

    private val horizontalBodySearchRange by floatRange(
        "HorizontalBodySearchRange", 0f..1f, 0f..1f
    ) { options.rotationsActive }

    private val fov by float("FOV", 180f, 0f..180f)
        .describe("Field of view in which targets are valid.")

    // Prediction
    private val predictClientMovement by int("PredictClientMovement", 2, 0..5)
        .describe("Ticks of your own movement to predict ahead.")
    private val predictOnlyWhenOutOfRange by boolean(
        "PredictOnlyWhenOutOfRange", false
    ) { predictClientMovement != 0 }
    private val predictEnemyPosition by float("PredictEnemyPosition", 1.5f, -1f..2f)
        .describe("How far ahead to predict the enemy position.")

    private val predictExitingRange by boolean("PredictExitingRange", false) { !simulateCooldown }
        .describe("Fire an early last-hit click when you are about to move out of reach of the target.")
    private val exitPredictTicks by int("ExitPredictTicks", 2, 1..5) { predictExitingRange && !simulateCooldown }
        .describe("Ticks ahead to check for leaving the target's range.")

    private val forceFirstHit by boolean("ForceFirstHit", false) { !respectMissCooldown && !useHitDelay }
        .describe("Force a click on the first hittable tick.")

    // Extra swing
    private val failSwing by boolean("FailSwing", true) { swing && options.rotationsActive }
        .describe("Swing even when no target can be hit.")
    private val respectMissCooldown by boolean(
        "RespectMissCooldown", false
    ) { swing && failSwing && options.rotationsActive }
    private val swingOnlyInAir by boolean("SwingOnlyInAir", true) { swing && failSwing && options.rotationsActive }
        .describe("Only fail-swing when the raycast misses.")
    private val maxRotationDifferenceToSwing by float(
        "MaxRotationDifferenceToSwing", 180f, 0f..180f
    ) { swing && failSwing && options.rotationsActive }
    private val swingWhenTicksLate = boolean("SwingWhenTicksLate", false) {
        swing && failSwing && maxRotationDifferenceToSwing != 180f && options.rotationsActive
    }
    private val ticksLateToSwing by int(
        "TicksLateToSwing", 4, 0..20
    ) { swing && failSwing && swingWhenTicksLate.isActive() && options.rotationsActive }
    private val renderBoxOnSwingFail by boolean("RenderBoxOnSwingFail", false) { failSwing }
        .describe("Render a box where a fail swing happened.")
    private val renderBoxColor = ColorSettingsInteger(this, "RenderBoxColor") { renderBoxOnSwingFail }.with(Color.CYAN)
    private val renderBoxFadeSeconds by float("RenderBoxFadeSeconds", 1f, 0f..5f) { renderBoxOnSwingFail }
        .describe("How long the fail-swing box stays visible.")
    private val soundOnSwingFail by boolean("SoundOnSwingFail", false) { failSwing }
        .describe("Play a sound when a swing misses.")
    private val swingFailSoundVolume by float("SwingFailSoundVolume", 0.5f, 0f..1f) { soundOnSwingFail && failSwing }
        .describe("Volume of the miss sound.")
    private val swingFailSoundPitch by float("SwingFailSoundPitch", 1.2f, 0.5f..2f) { soundOnSwingFail && failSwing }
        .describe("Pitch of the miss sound.")

    // Inventory
    private val simulateClosingInventory by boolean("SimulateClosingInventory", false) { !noInventoryAttack }
        .describe("Briefly close the inventory to attack.")
    private val noInventoryAttack by boolean("NoInvAttack", false)
        .describe("Do not attack while an inventory is open.")
    private val noInventoryDelay by int("NoInvDelay", 200, 0..500) { noInventoryAttack }
        .describe("Delay after closing an inventory before attacking.")
    private val noConsumeAttack by choices(
        "NoConsumeAttack", arrayOf("Off", "NoHits", "NoRotation"), "Off"
    ).subjective()


    private val displayDebug by boolean("Debug", false)
        .describe("Show on-screen combat debug info.")

    // RenderAimPoint
    private val renderAimPointBox by boolean("RenderAimPointBox", false).subjective()
        .describe("Render a box at the current aim point.")
    private val aimPointBoxColor by color("AimPointBoxColor", Color.CYAN) { renderAimPointBox }.subjective()
        .describe("Color of the aim point box.")
    private val aimPointBoxSize by float("AimPointBoxSize", 0.1f, 0f..0.2F) { renderAimPointBox }.subjective()
        .describe("Size of the aim point box.")

    // RangeIndicator
    private val rangeIndicator by boolean("RangeIndicator", false).subjective()
        .describe("Draw a reach ring on the ground around you.")
    private val rangeIndicatorColor by color("RangeIndicatorColor", Color(80, 180, 255, 90)) { rangeIndicator }.subjective()
        .describe("Ring color when no target is in reach.")
    private val rangeIndicatorActiveColor by color("RangeIndicatorActiveColor", Color(90, 255, 120, 110)) { rangeIndicator }.subjective()
        .describe("Ring color when a target is in reach.")
    private val rangeIndicatorOutline by boolean("RangeIndicatorOutline", true) { rangeIndicator }.subjective()
        .describe("Draw an outline around the reach ring.")

    private val clickerGroup = Configurable("Clicker")
    private val rangeGroup = Configurable("Range")
    private val targetGroup = Configurable("Target")
    private val targetFiltersGroup = Configurable("Filters")
    private val rotationsGroup = Configurable("Rotations")
    private val aimPointGroup = Configurable("AimPoint")
    private val raycastGroup = Configurable("Raycast")
    private val autoBlockingGroup = Configurable("AutoBlocking")
    private val smartAutoBlockingGroup = Configurable("SmartAutoBlock")
    private val failSwingGroup = Configurable("FailSwing")
    private val targetRenderingGroup = Configurable("TargetRendering")
    private val rangeIndicatorGroup = Configurable("RangeIndicator")

    init {
        moveValues(clickerGroup,
            "SimulateCooldown", "SimulateDoubleClicking", "CPS", "ClickPattern", "HurtTime", "ClickOnly",
            "GenerateClicksBasedOnDistance", "CPS-Multiplier", "DistanceFactor", "UseHitDelay",
            "HitDelayTicks", "ForceFirstHit", "RespectMissCooldown", "PostRotationAttack")

        moveValues(rangeGroup,
            "Range", "ScanRange", "ThroughWallsRange", "RangeSprintReduction", "RangeChance", "FOV")

        moveValues(targetFiltersGroup,
            "OnSwording", "OnScaffold", "OnDestroyBlock", "NoScaffold", "NoFly", "NoEat",
            "NoBlocking", "BlinkCheck")
        targetGroup.addValue(targetFiltersGroup)
        moveValues(targetGroup,
            "TargetMode", "StickyTarget", "LimitedMultiTargets", "MaxSwitchFOV", "SwitchDelay", "Priority",
            "ActivationSlot", "PreferredSlot")

        options.nestInto(rotationsGroup)
        randomization.nestInto(rotationsGroup)
        rotationsGroup.addValue(pointTracker)
        moveValues(rotationsGroup,
            "GenerateSpotBasedOnDistance", "StickyAim", "OutBorder", "PredictClientMovement",
            "PredictOnlyWhenOutOfRange", "PredictEnemyPosition", "PredictExitingRange", "ExitPredictTicks",
            "UsePointTracker")

        moveValues(aimPointGroup,
            "HighestBodyPointToTarget", "LowestBodyPointToTarget", "HorizontalBodySearchRange")
        moveValues(raycastGroup, "RayCast", "RayCastIgnored", "LivingRayCast", "Raytrace")

        moveValues(smartAutoBlockingGroup,
            "SmartAutoBlock", "ForceBlockWhenStill", "CheckEnemyWeapon", "BlockRange",
            "MaxOwnHurtTime", "MaxOpponentDirectionDiff", "MaxOpponentSwingProgress")
        autoBlockingGroup.addValue(smartAutoBlockingGroup)
        moveValues(autoBlockingGroup,
            "AutoBlock", "BlockMaxRange", "UnblockMode", "ReleaseAutoBlock", "ForceBlockRender",
            "IgnoreTickRule", "BlockRate", "UpdatedNCPAutoBlock", "SwitchStartBlock",
            "InteractAutoBlock", "BlinkAutoBlock", "BlinkBlockTicks",
            "BlinkSC08TicksMin", "BlinkSC08TicksMax", "BlinkSC07Chance",
            "BlinkSEarlyHitChance", "BlinkSXHit")

        moveValues(failSwingGroup,
            "Swing", "FailSwing", "SwingOnlyInAir", "MaxRotationDifferenceToSwing",
            "SwingWhenTicksLate", "TicksLateToSwing", "RenderBoxOnSwingFail", "RenderBoxColor",
            "RenderBoxFadeSeconds", "SoundOnSwingFail", "SwingFailSoundVolume", "SwingFailSoundPitch")
        moveValues(targetRenderingGroup, "RenderAimPointBox", "AimPointBoxColor", "AimPointBoxSize")
        moveValues(rangeIndicatorGroup,
            "RangeIndicator", "RangeIndicatorColor", "RangeIndicatorActiveColor", "RangeIndicatorOutline")

        addValues(listOf(
            clickerGroup, rangeGroup, targetGroup, rotationsGroup, aimPointGroup, raycastGroup,
            autoBlockingGroup, failSwingGroup, targetRenderingGroup, rangeIndicatorGroup,
        ))
    }
    /**
     * MODULE
     */

    // Target
    var target: EntityLivingBase? = null
    private var hittable = false
    private val prevTargetEntities = mutableListOf<Int>()

    // Attack delay
    private val attackTimer = MSTimer()
    private var attackDelay = 0
    private var clicks = 0
    private var attackTickTimes = mutableListOf<Pair<MovingObjectPosition, Int>>()

    private enum class SprintResetStage { IDLE, STOPPED, ATTACKED }

    private const val SPRINT_RESET_TIMEOUT_TICKS = 3

    private var sprintResetStage = SprintResetStage.IDLE
    private var sprintResetTick = 0
    private var sprintResetAttackTick = -1
    private var sprintResumeTick = -1

    private var sprintResetWantSprint = false
    private var sprintResetCarryClick = false

    // Container Delay
    private var containerOpen = -1L

    // Block status
    var renderBlocking = false
    var blockStatus = false
    private var blockStopInDead = false

    // Switch Delay
    private val switchTimer = MSTimer()

    // Blink AutoBlock
    private var blinked = false

    /** Shared phase counter: BlinkS uses its own 30..33 range. */
    private var blinkPhase = 0

    // BlinkS phases live in their own range so the shared "cycle owns the tick" guard keeps working.
    private val blinkSPhaseAttack = 30
    private val blinkSPhaseIdle = 31
    private val blinkSPhaseGap = 32
    private val blinkSPhaseReblink = 33

    private var blinkSSlot = -1

    /** Last held-item slot that left the client; Grim flags a second C09 with the same id. */
    private var lastC09Slot = -1

    
    private val blinkSEntityFilter: (Packet<*>) -> Boolean = { packet ->
        packet !is S14PacketEntity && packet !is S18PacketEntityTeleport
    }
    private var blinkSHoldLeft = 0
    private var blinkSGapLeft = 0
    private var blinkSEarlyHitRoll = false
    private var blinkSHitOnX = false
    private var blinkSC07Sent = false
    private var blinkSPendingXHit = false

    // Swing fails
    private val swingFails = mutableListOf<SwingFailData>()

    // text
    private val textElement = Text()
    /**
     * Disable kill aura module
     */
    override fun onToggle(state: Boolean) {
        target = null
        hittable = false
        prevTargetEntities.clear()
        attackTickTimes.clear()
        attackTimer.reset()
        clicker.reset()
        clicks = 0

        if (!state) {
            val player = mc.thePlayer
            if (player != null) finishSprintReset(player) else clearSprintResetState()
        }

        if (blinked || BlinkUtils.isBlinking || blinkPhase != 0) {
            BlinkUtils.unblink()
            blinked = false
        }

        // BlinkS can leave the server on the away slot; bring it back before the queue is dropped.
        // Slot 0 is valid here too, so the check has to be the full hotbar range.
        if (blinkSSlot in 0..8) {
            sendReturnC09()
        }

        blinkPhase = 0
        blinkSSlot = -1
        blinkSHoldLeft = 0
        blinkSHitOnX = false
        blinkSC07Sent = false
        blinkSPendingXHit = false

        if (autoF5) mc.gameSettings.thirdPersonView = 0

        stopBlocking(true)

        synchronized(swingFails) {
            swingFails.clear()
        }
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        update()
    }

    fun update() {
        if (cancelRun || (noInventoryAttack && (mc.currentScreen is GuiContainer || System.currentTimeMillis() - containerOpen < noInventoryDelay))) return

        // Update target
        updateTarget()

        if (autoF5) {
            if (mc.gameSettings.thirdPersonView != 1 && target != null) {
                mc.gameSettings.thirdPersonView = 1
            }
        }
    }

    val onWorld = handler<WorldEvent> {
        attackTickTimes.clear()

        clearSprintResetState()

        lastC09Slot = -1

        if (blinked || BlinkUtils.isBlinking || blinkPhase != 0) {
            BlinkUtils.unblink()
            blinked = false
        }

        blinkPhase = 0
        blinkSSlot = -1
        blinkSHoldLeft = 0
        blinkSHitOnX = false
        blinkSC07Sent = false
        blinkSPendingXHit = false

        synchronized(swingFails) {
            swingFails.clear()
        }
    }

    override fun onDisable() {
        // Disabling mid-cycle must not leave blink holding the queue: [onPacket] stops running the
        // moment the module is off, so nothing would ever flush it again and the player would be
        // frozen. The backlog goes out first - a release sent before it would reach the server in
        // front of the moves it belongs behind.
        if (blinkPhase != 0 || blinked) {
            if (BlinkUtils.isBlinking) {
                reorderBlinkQueueForTickStructure()
                BlinkUtils.unblink()
            }

            abortBlink()
        }

        if (sprintResetStage == SprintResetStage.IDLE) return

        val player = mc.thePlayer
        if (player != null) finishSprintReset(player) else clearSprintResetState()
    }

    /**
     * Tick event
     */
    val onTick = handler<GameTickEvent>(priority = 2) {
        val player = mc.thePlayer ?: return@handler

        if (!isBlinkAutoBlock && blinkPhase != 0) {
            abortBlink()
        }

        // blink no longer belongs to any mode: hand the queue back instead of leaving it held.
        if (blinked && !isBlinkAutoBlock && !(autoBlock != "Off" && blinkAutoBlock)) {
            BlinkUtils.unblink()
            blinked = false
        }

        if (keepSprintMode == "Watchdog") {
            tickWatchdogSprintReset(player)
        } else if (sprintResetStage != SprintResetStage.IDLE) {
            finishSprintReset(player)
        }

        if (sprintResetCarryClick) {
            sprintResetCarryClick = false
            if (clicks < 1) clicks = 1
        }

        if (blockStatus && player.heldItem?.item !is ItemSword) {
            if (isBlinkAutoBlock && blinkPhase != 0) {
                abortBlink()
            } else {
                blockStatus = false
                renderBlocking = false
            }

            return@handler
        }

        if (isBlinkAutoBlock && blinkPhase != 0) {
            clicks = 0

            if (tickBlinkS()) {
                return@handler
            }
        }

        if (shouldPrioritize()) {
            target = null
            renderBlocking = false
            return@handler
        }

        if (clickOnly && !mc.gameSettings.keyBindAttack.isKeyDown) {
            clicks = 0
            return@handler
        }

        if (blockStatus && autoBlock == "Packet" && releaseAutoBlock && !ignoreTickRule) {
            clicks = 0
            stopBlocking()
            return@handler
        }

        if (cancelRun) {
            target = null
            hittable = false
            stopBlocking()
            return@handler
        }

        val inventoryOpen = mc.currentScreen is GuiContainer
        val inventoryDelayActive = System.currentTimeMillis() - containerOpen < noInventoryDelay
        if (noInventoryAttack && (inventoryOpen || inventoryDelayActive)) {
            target = null
            hittable = false
            if (inventoryOpen) containerOpen = System.currentTimeMillis()
            return@handler
        }

        if (simulateCooldown && getAttackCooldownProgress() < 1f) {
            return@handler
        }

        if (target == null && !blockStopInDead) {
            blockStopInDead = true
            stopBlocking()
            return@handler
        }

        if (blinkAutoBlock && !isBlinkAutoBlock) {
            when (player.ticksExisted % (blinkBlockTicks + 1)) {
                0 -> {
                    if (blockStatus && !blinked && !BlinkUtils.isBlinking) {
                        blinked = true
                    }
                }

                1 -> {
                    if (blockStatus && blinked && BlinkUtils.isBlinking) {
                        stopBlocking()
                    }
                }

                blinkBlockTicks -> {
                    if (!blockStatus && blinked && BlinkUtils.isBlinking) {
                        BlinkUtils.unblink()
                        blinked = false

                        startBlocking(target!!, interactAutoBlock, autoBlock == "Fake") // block again
                    }
                }
            }
        }

        if (target != null) {
            if (player.getDistanceToEntityBox(target!!) > blockMaxRange && blockStatus) {
                stopBlocking(true)
                return@handler
            } else {
                if (autoBlock != "Off" && !isBlinkAutoBlock && !releaseAutoBlock) {
                    renderBlocking = true
                }
            }

            // Usually when you butterfly click, you end up clicking two (and possibly more) times in a single tick.
            // Sometimes you also do not click. The positives outweigh the negatives, however.
            val extraClicks = if (simulateDoubleClicking && !simulateCooldown) nextInt(-1, 1) else 0

            // Generate clicks based on distance from us to target.
            val generatedClicks = if (generateClicksBasedOnDist) {
                val distance = player.getDistanceToEntityBox(target!!)
                ((distance / distanceFactor.random()) * cpsMultiplier.random()).roundToInt()
            } else 0

            var maxClicks = clicks + extraClicks + generatedClicks

            val prevHittable = hittable

            updateHittable()

            if (!prevHittable && hittable && maxClicks == 0 && forceFirstHit) {
                maxClicks++
            }

            repeat(maxClicks) {
                val wasBlocking = blockStatus

                runAttack(it == 0, it + 1 == maxClicks)
                if (clicks > 0) clicks--

                if (wasBlocking && !blockStatus &&
                    (!isBlinkAutoBlock && (releaseAutoBlock && !ignoreTickRule) || autoBlock == "Off")
                ) {
                    return@handler
                }
            }
        } else {
            renderBlocking = false
        }
    }

    /**
     * Render event
     */
    val onRender3D = handler<Render3DEvent> {
        handleFailedSwings()

        drawAimPointBox()

        renderRangeIndicator()

        if (cancelRun) {
            target = null
            hittable = false
            return@handler
        }

        if (noInventoryAttack && (mc.currentScreen is GuiContainer || System.currentTimeMillis() - containerOpen < noInventoryDelay)) {
            target = null
            hittable = false
            if (mc.currentScreen is GuiContainer) containerOpen = System.currentTimeMillis()
            return@handler
        }

        target ?: return@handler

        if (attackTimer.hasTimePassed(attackDelay)) {
            if (cps.last > 0) clicks++
            attackTimer.reset()
            attackDelay = clicker.nextDelay(clickPattern, cps.first, cps.last)
        } else if (shouldQueuePredictedExitClick()) {
            clicks++
            attackTimer.reset()
            attackDelay = clicker.nextDelay(clickPattern, cps.first, cps.last)
        }
    }

    /**
     * Render event
     */
    val onRender2D = handler<Render2DEvent> {
        if (displayDebug) {
            val sr = ScaledResolution(mc)
            val blockingStatus = blockStatus
            val maxRange = this.maxRange

            val reach = if (target != null) {
                mc.thePlayer.getDistanceToEntityBox(target!!)
            } else {
                0.0
            }

            val formattedReach = String.format("%.2f", reach)

            val rangeString = "Range: $maxRange"
            val reachString = "Reach: $formattedReach"

            val cpsString = textElement.getReplacement("cps")
            val status = "Blocking: ${if (blockingStatus) "Yes" else "No"}, CPS: $cpsString, $reachString, $rangeString"
            Fonts.minecraftFont.drawStringWithShadow(
                status,
                sr.scaledWidth / 2f - Fonts.minecraftFont.getStringWidth(status) / 2f,
                sr.scaledHeight / 2f - 60f,
                Color.orange.rgb
            )
        }
    }

    /**
     * Attack enemy
     */
    private fun runAttack(isFirstClick: Boolean, isLastClick: Boolean) {
        val currentTarget = this.target ?: return

        val player = mc.thePlayer ?: return
        val world = mc.theWorld ?: return

        if (noConsumeAttack == "NoHits" && isConsumingItem()) {
            return
        }

        // Settings
        val multi = targetMode == "Multi"
        val manipulateInventory = simulateClosingInventory && !noInventoryAttack && serverOpenInventory

        if (hittable && currentTarget.hurtTime > hurtTime) {
            return
        }

        // Check if enemy is not hittable
        if (!hittable && options.rotationsActive) {
            if (swing && failSwing) {
                val rotation = currentRotation ?: player.rotation

                // Can humans keep click consistency when performing massive rotation changes?
                // (10-30 rotation difference/doing large mouse movements for example)
                // Maybe apply to attacks too?
                if (rotationDifference(rotation) > maxRotationDifferenceToSwing) {
                    // At the same time there is also a chance of the user clicking at least once in a while
                    // when the consistency has dropped a lot.
                    val shouldIgnore = swingWhenTicksLate.isActive() && ticksSinceClick() >= ticksLateToSwing

                    if (!shouldIgnore) {
                        return
                    }
                }

                runWithModifiedRaycastResult(rotation, range.toDouble(), throughWallsRange.toDouble()) {
                    if (swingOnlyInAir && !it.typeOfHit.isMiss) {
                        return@runWithModifiedRaycastResult
                    }

                    // Left click miss cool-down logic:
                    // When you click and miss, you receive a 10 tick cool down.
                    // It decreases gradually (tick by tick) when you hold the button.
                    // If you click and then release the button, the cool down drops from where it was immediately to 0.
                    // Most humans will release the button 1-2 ticks max after clicking, leaving them with an average of 10 CPS.
                    // The maximum CPS allowed when you miss a hit is 20 CPS, if you click and release immediately, which is highly unlikely.
                    // With that being said, we force an average of 10 CPS by doing this below, since 10 CPS when missing is possible.
                    if (respectMissCooldown && ticksSinceClick() <= 1 && it.typeOfHit.isMiss) {
                        return@runWithModifiedRaycastResult
                    }

                    val shouldEnterBlockBreakProgress =
                        !shouldDelayClick(it.typeOfHit) || attackTickTimes.lastOrNull()?.first?.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK

                    if (shouldEnterBlockBreakProgress) {
                        // Close inventory when open
                        if (manipulateInventory && isFirstClick) serverOpenInventory = false
                    }

                    val prevCooldown = mc.leftClickCounter

                    // Is any GUI coming from our client?
                    val isAnyClientGuiActive = mc.currentScreen?.javaClass?.`package`?.name?.contains(
                        FDPClient.CLIENT_NAME, ignoreCase = true
                    ) == true

                    if (isAnyClientGuiActive) {
                        mc.leftClickCounter = 0
                    }

                    if (!shouldDelayClick(it.typeOfHit)) {
                        attackTickTimes += it to runTimeTicks

                        if (it.typeOfHit.isEntity) {
                            val entity = it.entityHit

                            // Use own function instead of clickMouse() to maintain keep sprint, auto block, etc
                            if (entity is EntityLivingBase && isSelected(entity, true)) {
                                attackEntity(entity, isLastClick)
                            } else attackTickTimes -= it to runTimeTicks
                        } else {
                            // Imitate game click
                            mc.clickMouse()

                            if (soundOnSwingFail) {
                                mc.thePlayer.playSound("gui.button.press", swingFailSoundVolume, swingFailSoundPitch)
                            }

                            if (renderBoxOnSwingFail) {
                                synchronized(swingFails) {
                                    val centerDistance = (currentTarget.hitBox.center - player.eyes).lengthVector()
                                    val spot = player.eyes + getVectorForRotation(rotation) * centerDistance

                                    swingFails += SwingFailData(spot, System.currentTimeMillis())
                                }
                            }
                        }
                    }

                    if (shouldEnterBlockBreakProgress && isLastClick) {
                        /**
                         * This is used to update the block breaking progress, resulting in sending an animation packet.
                         *
                         * Setting this function's parameter to [false] would still obey vanilla clicking logic,
                         * but only if you were releasing the click button immediately after pressing. Does not seem legit
                         * in the long term, right? This is why we are going to set it to [true], so it can send the animation packet.
                         */
                        mc.sendClickBlockToController(true)
                        /**
                         * Since we want to simulate proper clicking behavior, we schedule the block break progress stop
                         * in the next tick, since that is a doable action by the average player.
                         */
                        nextTick {
                            mc.sendClickBlockToController(false)

                            // Swings are sent a tick after stopping the block break progress.
                            clicks = 0

                            // [manipulateInventory] could have been changed at that point, but it is okay because
                            // serverOpenInventory's backing fields check for same values.
                            if (manipulateInventory) serverOpenInventory = true
                        }
                    }

                    if (isAnyClientGuiActive) {
                        mc.leftClickCounter = prevCooldown
                    }
                }
            }

            return
        }

        // Close inventory when open
        if (manipulateInventory && isFirstClick) serverOpenInventory = false

        blockStopInDead = false

        if (!multi) {
            dispatchAttack(currentTarget, isLastClick)
        } else {
            var targets = 0

            for (entity in world.loadedEntityList.toList()) {
                val distance = player.getDistanceToEntityBox(entity)

                if (entity is EntityLivingBase && isSelected(entity, true) && distance <= getRange(entity)) {
                    dispatchAttack(entity, isLastClick)

                    targets += 1

                    if (limitedMultiTargets != 0 && limitedMultiTargets <= targets) break
                }
            }
        }

        if (!isLastClick) return

        val switchMode = targetMode == "Switch"

        if (switchMode && switchTimer.hasTimePassed(switchDelay)) {
            prevTargetEntities += currentTarget.entityId
            switchTimer.reset()
        }

        // Open inventory
        if (manipulateInventory) serverOpenInventory = true
    }

    /**
     * Update current target
     */
    private fun updateTarget() {
        if (shouldPrioritize()) return

        val switchMode = targetMode == "Switch"

        val thePlayer = mc.thePlayer ?: return

        val previousTarget = target?.takeIf { stickyTarget && targetMode == "Single" }

        // Reset fixed target to null
        target = null

        val selectedPriority = TargetPriority.fromName(priority) ?: TargetPriority.ARMOR
        targetTracker.priorities(TargetPriority.TYPE, selectedPriority, TargetPriority.DISTANCE)

        if (previousTarget != null && isSelected(previousTarget, true) &&
            thePlayer.getDistanceToEntityBox(previousTarget) <= maxRange &&
            (fov >= 180f || thePlayer.isLookingOn(previousTarget, fov.toDouble())) &&
            Backtrack.runWithNearestTrackedDistance(previousTarget) { updateRotations(previousTarget) }
        ) {
            target = previousTarget
            return
        }

        targetTracker.select(
            predicate = { entity ->
                val distance = Backtrack.runWithNearestTrackedDistance(entity) {
                    thePlayer.getDistanceToEntityBox(entity)
                }
                (!switchMode || entity.entityId !in prevTargetEntities) &&
                    (!switchMode || distance <= range || prevTargetEntities.isEmpty()) &&
                    (!switchMode || thePlayer.isLookingOn(entity, maxSwitchFOV.toDouble()))
            }
        ) { candidate ->
            if (Backtrack.runWithNearestTrackedDistance(candidate) { updateRotations(candidate) }) candidate else null
        }?.let { selected ->
            target = selected
            return
        }

        if (prevTargetEntities.isNotEmpty()) {
            prevTargetEntities.clear()
            updateTarget()
        }
    }

    private fun passWatchdogSprintGate(player: EntityPlayerSP): Boolean {
        val now = runTimeTicks

        if (sprintResetAttackTick == now) return false

        return when (sprintResetStage) {
            SprintResetStage.IDLE -> {
                if (!player.isSprinting) {
                    sprintResetAttackTick = now
                    true
                } else if (now <= sprintResumeTick) {
                    false
                } else {
                    beginSprintReset(player)
                    sprintResetStage = SprintResetStage.STOPPED
                    sprintResetTick = now
                    sprintResetCarryClick = true
                    false
                }
            }

            SprintResetStage.STOPPED -> {
                if (now > sprintResetTick) {
                    sprintResetAttackTick = now
                    sprintResetStage = SprintResetStage.ATTACKED
                    true
                } else {
                    false
                }
            }

            SprintResetStage.ATTACKED -> false
        }
    }

    private fun beginSprintReset(player: EntityPlayerSP) {
        sprintResetWantSprint = player.isSprinting

        MovementUtils.sprintResetActive = true
        player.isSprinting = false

        if (player.serverSprintState) {
            sendPacket(C0BPacketEntityAction(player, C0BPacketEntityAction.Action.STOP_SPRINTING))
            player.serverSprintState = false
        }
    }

    private fun tickWatchdogSprintReset(player: EntityPlayerSP) {
        if (sprintResetStage == SprintResetStage.IDLE) {
            sprintResetCarryClick = false
            return
        }

        if (target == null) {
            finishSprintReset(player)
            return
        }

        when (sprintResetStage) {
            SprintResetStage.STOPPED -> {
                sprintResetCarryClick = true

                if (runTimeTicks - sprintResetTick > SPRINT_RESET_TIMEOUT_TICKS) {
                    finishSprintReset(player)
                }
            }

            SprintResetStage.ATTACKED -> {
                if (runTimeTicks > sprintResetAttackTick) {
                    finishSprintReset(player)
                }
            }

            else -> {}
        }
    }

    private fun finishSprintReset(player: EntityPlayerSP) {
        val wasActive = sprintResetStage != SprintResetStage.IDLE
        val restoreSprint = wasActive && sprintResetWantSprint
        clearSprintResetState()

        if (!restoreSprint || !canRestoreSprint(player)) return

        player.isSprinting = true
        MovementUtils.sprintRestoreTick = runTimeTicks
        sprintResumeTick = runTimeTicks
    }

    private fun canRestoreSprint(player: EntityPlayerSP): Boolean {
        if (player.foodStats.foodLevel <= 6 && !player.capabilities.allowFlying) return false
        if (player.isInWater || player.isRiding || player.isSneaking) return false
        if (player.isPotionActive(Potion.blindness)) return false
        if (player.isUsingItem && !player.isBlocking) return false

        return mc.gameSettings.keyBindForward.isKeyDown ||
            player.movementInput.moveForward >= 0.8f ||
            player.moveForward >= 0.8f
    }

    private fun clearSprintResetState() {
        sprintResetStage = SprintResetStage.IDLE
        sprintResetTick = 0
        sprintResetAttackTick = -1
        sprintResumeTick = -1
        sprintResetWantSprint = false
        sprintResetCarryClick = false
        MovementUtils.sprintResetActive = false
        MovementUtils.sprintRestoreTick = -1
    }

    /**
     * Attack [entity]
     */
    private fun attackEntity(entity: EntityLivingBase, isLastClick: Boolean, fromBlink: Boolean = false): Boolean {
        val thePlayer = mc.thePlayer

        if (shouldPrioritize()) return false

        if (isBlinkAutoBlock && blinkPhase != 0 && !fromBlink) return false

        if (!fromBlink && thePlayer.isBlocking && (autoBlock == "Off" && blockStatus || autoBlock == "Packet" && releaseAutoBlock)) {
            stopBlocking()

            if (!ignoreTickRule || autoBlock == "Off") {
                return false
            }
        }

        // The function is only called when we are facing an entity
        if (shouldDelayClick(MovingObjectPosition.MovingObjectType.ENTITY)) {
            return false
        }

        val classicBlinkHold = !isBlinkAutoBlock && blinkAutoBlock && BlinkUtils.isBlinking

        if (!classicBlinkHold) {
            if (keepSprintMode == "Watchdog" && !passWatchdogSprintGate(thePlayer)) {
                return false
            }

            val affectSprint = when (keepSprintMode) {
                "Watchdog" -> null
                else -> false.takeIf { KeepSprint.handleEvents() || keepSprintMode == "Standard" }
            }

            // BlinkS: the x tick normally only swaps slots and the hit belongs to x+1. EarlyHit puts
            // the hit after the return C09; BlinkSXHit keeps it on this tick when a C07 went out.
            if (!fromBlink && autoBlock == "BlinkS" && blinkPhase == 0 &&
                (thePlayer.isBlocking || canBlock)
            ) {
                val earlyHit =
                    blinkSEarlyHitChance > 0 && nextInt(endExclusive = 100) < blinkSEarlyHitChance
                val c07 = blinkSC07Chance > 0 && nextInt(endExclusive = 100) < blinkSC07Chance

                if (earlyHit) {
                    // [C07?][C09 away][C09 back][C0A C02]: the hit sits after the return C09.
                    openBlinkSCycle(earlyHit = true, c07 = c07)
                    sendBlinkSC09Away()
                    sendReturnC09()
                    blinkSSlot = -1
                } else if (blinkSXHit && c07 && hittable && entity.hurtTime <= hurtTime) {
                    // [C07][C0A C02][C09 away]: the hit rides right behind the C07 and the C09
                    // closes the tick after it.
                    openBlinkSCycle(earlyHit = false, c07 = true)
                    blinkSPendingXHit = true
                } else {
                    // No C07 means no forward hit: x only swaps the slot as usual.
                    openBlinkSCycle(earlyHit = false, c07 = c07)
                    sendBlinkSC09Away()
                    resetLastAttackedTicks()
                    return false
                }
            }

            // The swing (C0A) must always immediately precede the attack (C02) — that is the vanilla
            // 1.8 order GrimAC's PacketOrderB enforces ("did not swing for attack"). The old airborne
            // skip (only swing when onGround under FailSwing) meant a jump-attack sent the attack with
            // no preceding swing, spamming PacketOrderB. FailSwing only swings on the miss path (which
            // never reaches a real attack), so swinging here every hit cannot double-swing.
            if (swing) {
                thePlayer.swingItem()
            }
            thePlayer.attackEntityWithModifiedSprint(entity, affectSprint) {}

            // BlinkSXHit: the hit is queued right behind the C07, close the tick with the C09.
            if (blinkSPendingXHit) {
                sendBlinkSC09Away()
                blinkSHitOnX = true
                blinkSPendingXHit = false
            }
        }

        // Start blocking after attack
        val blinkActive = blinkAutoBlock || isBlinkAutoBlock

        if (!fromBlink && autoBlock != "Off" && (thePlayer.isBlocking || canBlock) &&
            (!blinkActive && isLastClick || blinkActive && (!blinked || !BlinkUtils.isBlinking))
        ) {
            if (autoBlock == "BlinkS" && blinkPhase == 0) {
                startBlinkSCycle()
            } else {
                startBlocking(entity, interactAutoBlock, autoBlock == "Fake")
            }
        }

        resetLastAttackedTicks()

        return true
    }

    /**
     * Dispatches the attack either inline or, when [postRotationAttack] is enabled, right after our
     * rotation reaches the server (post-move) so the hit is processed with the synced rotation.
     */
    private fun dispatchAttack(entity: EntityLivingBase, isLastClick: Boolean) {
        // Hitblock's attack (C02) and block-place (C08) must stay inline, before this tick's flying
        // packet. Post-moving them pushes them past the flying boundary into the next tick's bucket,
        // alongside the C07 release -> GrimAC PacketOrderI (invalid combat/use/release tick order) +
        // setback. Keep post-move only for the pure no-autoblock attack, where it is Grim-safe.
        if (postRotationAttack && autoBlock == "Off") {
            PostRotationExecutor.runPostMove { attackEntity(entity, isLastClick) }
        } else {
            attackEntity(entity, isLastClick)
        }
    }

    /**
     * Update rotations to enemy
     */
    private fun updateRotations(entity: Entity): Boolean {
        val player = mc.thePlayer ?: return false
        
        // Early exit if shouldn't rotate
        if (shouldPrioritize() || !options.rotationsActive) {
            return player.getDistanceToEntityBox(entity) <= range
        }

        if (!options.rotationsActive) {
            return player.getDistanceToEntityBox(entity) <= range
        }

        val predictedPosition = PositionExtrapolation.getBestForEntity(entity)
            .getPositionInTicks(predictEnemyPosition.toDouble())
        val prediction = predictedPosition.subtract(entity.currPos)
        val boundingBox = entity.hitBox.offset(prediction)
        val (currPos, oldPos) = player.currPos to player.prevPos

        val simPlayer = SimulatedPlayer.fromClientPlayer(RotationUtils.modifiedInput)

        simPlayer.rotationYaw = (currentRotation ?: player.rotation).yaw

        var pos = currPos

        repeat(predictClientMovement) {
            val previousPos = simPlayer.pos

            simPlayer.tick()

            if (predictOnlyWhenOutOfRange) {
                player.setPosAndPrevPos(simPlayer.pos)

                val currDist = player.getDistanceToEntityBox(entity)

                player.setPosAndPrevPos(previousPos)

                val prevDist = player.getDistanceToEntityBox(entity)

                player.setPosAndPrevPos(currPos, oldPos)
                pos = simPlayer.pos

                if (currDist <= range && currDist <= prevDist) {
                    return@repeat
                }
            }

            pos = previousPos
        }

        player.setPosAndPrevPos(pos)

        val rotation = if (usePointTracker) {
            pointTracker.findBestPoint(entity, player.eyes, currentRotation)?.let { toRotation(it, false) }
        } else searchCenter(
            boundingBox,
            generateSpotBasedOnDistance,
            outBorder && !attackTimer.hasTimePassed(attackDelay / 2),
            randomization,
            predict = false,
            lookRange = range + scanRange,
            attackRange = range,
            throughWallsRange = throughWallsRange,
            bodyPoints = listOf(highestBodyPointToTarget, lowestBodyPointToTarget),
            horizontalSearch = horizontalBodySearchRange,
            preferLastPoint = stickyAim
        )

        if (rotation == null) {
            player.setPosAndPrevPos(currPos, oldPos)

            return false
        }

        RotationUtils.aimTargetEntity = entity
        setTargetRotation(rotation, options = options)

        player.setPosAndPrevPos(currPos, oldPos)

        return true
    }

    private fun ticksSinceClick() = runTimeTicks - (attackTickTimes.lastOrNull()?.second ?: 0)

    /**
     * Check if enemy is hittable with current rotations
     */
private fun rolledRangeFor(): Float {
    if (rangeChance >= 100) return range
    if (rolledRange < 0f || --rangeRollCounter <= 0) {
        rolledRange = if (Math.random() * 100.0 < rangeChance) range else minOf(range, 3f)
        rangeRollCounter = 10
    }
    return minOf(rolledRange, range)
}

private fun willExitRange(ticks: Double): Boolean {
    val player = mc.thePlayer ?: return false
    val currentTarget = target ?: return false

    val futureSelf = PositionExtrapolation.getBestForEntity(player).getPositionInTicks(ticks)
    val futureTarget = PositionExtrapolation.getBestForEntity(currentTarget).getPositionInTicks(ticks)

    val futureEyes = futureSelf.addVector(0.0, player.eyeHeight.toDouble(), 0.0)
    val delta = futureTarget.subtract(currentTarget.currPos)
    val futureBox = currentTarget.hitBox.offset(delta.xCoord, delta.yCoord, delta.zCoord)
    val futureDist = futureEyes.distanceTo(getNearestPointBB(futureEyes, futureBox))

    return futureDist > getRange(currentTarget).toDouble()
}

private fun updateHittable() {
    val player = mc.thePlayer ?: return
    val target = this.target ?: run {
        hittable = false
        return
    }

    val effRange = rolledRangeFor()

    if (shouldPrioritize()) {
        hittable = false
        return
    }
    
    if (!options.rotationsActive) {
        hittable = player.getDistanceToEntityBox(target) <= effRange
        return
    }
    
    val eyes = player.eyes
    val rotation = currentRotation ?: player.rotation
    val lookVec = getVectorForRotation(rotation)
    val distance = player.getDistanceToEntityBox(target)
    
    if (distance > effRange) {
        hittable = false
        return
    }
    
    val targetBox = if (predictEnemyPosition > 0f) {
        val targetMotionX = target.posX - target.prevPosX
        val targetMotionY = target.posY - target.prevPosY
        val targetMotionZ = target.posZ - target.prevPosZ

        target.entityBoundingBox.offset(
            targetMotionX * predictEnemyPosition,
            targetMotionY * predictEnemyPosition,
            targetMotionZ * predictEnemyPosition
        )
    } else {
        target.entityBoundingBox
    }
    
    if (raycast) {
        val raycastEntity = raycastEntity(
            effRange.toDouble(), rotation.yaw, rotation.pitch
        ) { entity -> !livingRaycast || entity is EntityLivingBase && entity !is EntityArmorStand }
        
        if (raycastEntity != null && raycastEntity is EntityLivingBase && (!(raycastEntity is EntityPlayer && raycastEntity.isClientFriend()))) {
            if (raycastIgnored && target != raycastEntity && isSelected(raycastEntity, true)) {
                this.target = raycastEntity
            }
            
            hittable = this.target == raycastEntity
            return
        }
        
        hittable = false

        // Strict: the raytrace is the final word — only attack when the ray actually lands on the
        // target. Skip the lenient through-walls/intercept fallback below. Normal keeps that fallback.
        if (raytraceMode == "Strict") {
            return
        }
    } else {
        hittable = isRotationFaced(target, range.toDouble(), rotation)
        
        if (!hittable && predictEnemyPosition > 0f) {
            val rayEnd = Vec3(
                eyes.xCoord + lookVec.xCoord * range.toDouble(),
                eyes.yCoord + lookVec.yCoord * range.toDouble(),
                eyes.zCoord + lookVec.zCoord * range.toDouble()
            )
            val intercept = targetBox.calculateIntercept(eyes, rayEnd)
            hittable = intercept != null
        }
    }
    
    var specialTrackingApplied = false
    
    if (ForwardTrack.handleEvents()) {
        ForwardTrack.includeEntityTruePos(target) {
            checkIfAimingAtBox(target, rotation, eyes, onSuccess = {
                hittable = true
                specialTrackingApplied = true
            })
        }
    }
    
    if (!hittable && !specialTrackingApplied && Backtrack.handleEvents()) {
        Backtrack.loopThroughBacktrackData(target) {
            var result = false
            
            checkIfAimingAtBox(target, rotation, eyes, onSuccess = {
                hittable = true
                result = true
            }, onFail = {
                result = false
            })
            
            return@loopThroughBacktrackData result
        }
    }

    if (!hittable && !specialTrackingApplied) {
        if (targetBox.isVecInside(eyes)) {
            hittable = true
            return
        }

        val rayEnd = Vec3(
            eyes.xCoord + lookVec.xCoord * range.toDouble(),
            eyes.yCoord + lookVec.yCoord * range.toDouble(),
            eyes.zCoord + lookVec.zCoord * range.toDouble()
        )
        val intercept = targetBox.calculateIntercept(eyes, rayEnd)
        
        hittable = intercept != null && (isVisible(intercept.hitVec) || distance <= throughWallsRange)
    }
}

    /**
     * Start blocking
     */
    private fun startBlocking(interactEntity: Entity, interact: Boolean, fake: Boolean = false) {
        val player = mc.thePlayer ?: return

        if (blockStatus && (!uncpAutoBlock || !blinkAutoBlock) || shouldPrioritize()) return

        if (mc.thePlayer.isBlocking) {
            blockStatus = true
            renderBlocking = true
            return
        }

        if (unblockMode == "Empty" && player.inventory.firstEmptyStack !in 0..8) {
            return
        }

        if (!fake) {
            if (!(blockRate > 0 && nextInt(endExclusive = 100) <= blockRate)) return

            if (interact) {
                val positionEye = player.eyes

                val boundingBox = interactEntity.hitBox

                val (yaw, pitch) = currentRotation ?: player.rotation

                val vec = getVectorForRotation(Rotation(yaw, pitch))

                val lookAt = positionEye.add(vec * maxRange.toDouble())

                val movingObject = boundingBox.calculateIntercept(positionEye, lookAt) ?: return
                val hitVec = movingObject.hitVec

                sendPackets(
                    C02PacketUseEntity(interactEntity, hitVec - interactEntity.positionVector),
                    C02PacketUseEntity(interactEntity, INTERACT)
                )

            }

            if (switchStartBlock) {
                switchToSlot((SilentHotbar.currentSlot + 1) % 9)
            }

            sendPacket(C08PacketPlayerBlockPlacement(player.heldItem))
            blockStatus = true
        }

        renderBlocking = true

        CPSCounter.registerClick(CPSCounter.MouseButton.RIGHT)
    }

    /**
     * Stop blocking
     */
    private fun stopBlocking(forceStop: Boolean = false) {
        val player = mc.thePlayer ?: return

        if (!forceStop) {
            if (blockStatus && !mc.thePlayer.isBlocking) {

                when (unblockMode.lowercase()) {
                    "stop" -> {
                        sendPacket(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                    }

                    "switch" -> {
                        switchToSlot((SilentHotbar.currentSlot + 1) % 9)
                    }

                    "empty" -> {
                        player.inventory.firstEmptyStack.takeIf { it in 0..8 }.let {
                            if (it == null) {
                                sendPacket(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
                                return@let
                            }
                            switchToSlot(it)
                        }
                    }
                }

                blockStatus = false
            }
        } else {
            if (blockStatus) {
                sendPacket(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
            }

            blockStatus = false
        }

        renderBlocking = false
    }

    private fun blinkAttackConfirmed(): Boolean {
        updateHittable()

        return hittable
    }

    /** C07 release-use-item: the packet that ends a 1.8 blocking state on the server. */
    private fun sendReleaseUseItem() {
        sendPacket(C07PacketPlayerDigging(RELEASE_USE_ITEM, BlockPos.ORIGIN, EnumFacing.DOWN))
    }

    /**
     * Rebuilds the blink queue so the server still sees a legal per-tick structure:
     *
     *   interaction packets ... C03 ... transaction
     *
     * The transaction (keep-alive PONG / window confirm) of a tick has to sit directly behind that
     * tick's C03. An interaction packet in between reads as "sent after flying" and is exactly what
     * order checks flag. The cycle itself always sends its interactions in front of the C03, but a
     * transaction is answered from the netty thread and can therefore land anywhere in the queue,
     * including between a C03 and the packets of the next tick.
     *
     * Interaction packets keep their relative order; they are only pulled in front of the next C03,
     * which is where the tick boundary would have put them anyway.
     */
    private fun reorderBlinkQueueForTickStructure() {
        val queue = BlinkUtils.packets

        synchronized(queue) {
            if (queue.size < 2) return

            val reordered = ArrayList<Packet<*>>(queue.size)
            val pending = ArrayList<Packet<*>>()

            for (packet in queue) {
                when {
                    packet is C03PacketPlayer -> {
                        // Everything interactive collected since the previous C03 belongs to this
                        // tick, so it has to go in front of it rather than behind the previous one.
                        reordered += pending
                        pending.clear()
                        reordered += packet
                    }

                    // Transactions belong to the tick whose C03 was just queued.
                    packet is C00PacketKeepAlive || packet is C0FPacketConfirmTransaction ->
                        reordered += packet

                    else -> pending += packet
                }
            }

            // Trailing packets have no next C03 to belong to, so they keep their position.
            reordered += pending

            queue.clear()
            queue += reordered
        }
    }

    /**
     * The interact pair must sit between the attack and C08, or Grim's PacketOrderJ cancels the block.
     */
    private fun startBlinkBlocking(interactEntity: Entity?) {
        val player = mc.thePlayer ?: return

        if (interactEntity != null && interactAutoBlock) {
            val (yaw, pitch) = currentRotation ?: player.rotation
            val lookAt = player.eyes.add(getVectorForRotation(Rotation(yaw, pitch)) * maxRange.toDouble())

            // Fall back to the entity centre so the hit vector is always inside its box.
            val hitVec = interactEntity.hitBox.calculateIntercept(player.eyes, lookAt)?.hitVec
                ?: interactEntity.positionVector.addVector(0.0, interactEntity.height.toDouble() / 2.0, 0.0)

            sendPacket(C02PacketUseEntity(interactEntity, hitVec - interactEntity.positionVector))
            sendPacket(C02PacketUseEntity(interactEntity, INTERACT))
        }

        sendPacket(C08PacketPlayerBlockPlacement(player.heldItem))

        blockStatus = true
        renderBlocking = true

        CPSCounter.registerClick(CPSCounter.MouseButton.RIGHT)
    }

    /**
     * BlinkS — one cycle is:
     *
     *   x    : [C07?] [C09 away] [C03 x]
     *   x+1  : [C09 back] [C03 x+1] [C0A C02] [C02 interact x2] [C08]
     *   x+2+ : idle ticks, then unblink
     *
     * The x tick starts on the attack click, so its C09 is queued in front of that tick's own C03.
     */
    private fun startBlinkSCycle() {
        openBlinkSCycle(
            earlyHit = blinkSEarlyHitChance > 0 && nextInt(endExclusive = 100) < blinkSEarlyHitChance,
            c07 = blinkSC07Chance > 0 && nextInt(endExclusive = 100) < blinkSC07Chance
        )
        sendBlinkSC09Away()
    }

    /**
     * Builds the head of a cycle: the optional C07 and everything this tick sends before the C09.
     * [sendBlinkSC09Away] closes it, so a forward hit can sit between the two.
     */
    private fun openBlinkSCycle(earlyHit: Boolean, c07: Boolean) {
        val player = mc.thePlayer ?: return

        // A queue inherited from a previous cycle must leave before this one starts on top of it.
        if (BlinkUtils.isBlinking) {
            reorderBlinkQueueForTickStructure()
            BlinkUtils.unblink()
        }

        blinked = true

        blinkSHitOnX = false
        blinkSEarlyHitRoll = earlyHit
        blinkSC07Sent = c07
        blinkSSlot = player.inventory.currentItem
        blinkSHoldLeft = 0

        if (c07) {
            sendReleaseUseItem()
        }

        blockStatus = false
        renderBlocking = false
    }

    private fun sendC09(slot: Int) {
        if (slot !in 0..8) return
        if (slot == lastC09Slot) return

        sendPacket(C09PacketHeldItemChange(slot))
        lastC09Slot = slot
    }

    private fun sendBlinkSC09Away(nextPhase: Int = blinkSPhaseAttack) {
        val slot = blinkSSlot

        // Hotbar slot 0 is a real slot: only a value outside 0..8 means "no slot recorded".
        // Advancing the phase even then keeps a broken record from pinning the cycle on Reblink.
        if (slot !in 0..8) {
            blinkPhase = nextPhase
            return
        }

        sendC09((slot + 1) % 9)
        blinkPhase = nextPhase
    }

    private fun sendReturnC09() {
        if (blinkSSlot !in 0..8) return

        sendC09(blinkSSlot)
    }

    private fun rollBlinkSC08Ticks(): Int {
        val min = blinkSC08TicksMin.coerceIn(1, 3)
        val max = blinkSC08TicksMax.coerceIn(min, 3)

        return if (min == max) min else min + nextInt(endExclusive = max - min + 1)
    }

    private fun finishBlinkSCycle() {
        if (blinked || BlinkUtils.isBlinking) {
            reorderBlinkQueueForTickStructure()
            BlinkUtils.unblink()
        }

        blinked = false
        blinkSSlot = -1
        blinkSHoldLeft = 0
        blinkSGapLeft = 0
        blinkSHitOnX = false
        blinkSC07Sent = false
        blinkSPendingXHit = false
    }

    /** Returns true while the cycle owns the tick. */
    private fun tickBlinkS(): Boolean {
        val player = mc.thePlayer ?: return true
        val currentTarget = target

        if (player.isDead || autoBlock != "BlinkS" || player.heldItem?.item !is ItemSword ||
            currentTarget == null || !isAlive(currentTarget) ||
            shouldPrioritize() || player.getDistanceToEntityBox(currentTarget) > blockMaxRange
        ) {
            abortBlink()
            return false
        }

        val inventoryBlocked = noInventoryAttack &&
            (mc.currentScreen is GuiContainer || System.currentTimeMillis() - containerOpen < noInventoryDelay)

        if (cancelRun || inventoryBlocked || clickOnly && !mc.gameSettings.keyBindAttack.isKeyDown) {
            abortBlink()
            return false
        }

        when (blinkPhase) {
            blinkSPhaseAttack -> {
                // With EarlyHit the return C09 already happened on the x tick, so only that packet
                // is skipped here; the hit of x+1 stays.
                if (!blinkSEarlyHitRoll) {
                    sendReturnC09()

                    // The slot is back; a later abort must not send the return C09 twice.
                    blinkSSlot = -1
                }
.
                if (!blinkSHitOnX && blinkAttackConfirmed()) {
                    target?.let { attackEntity(it, true, fromBlink = true) }
                }

                // The hit already landed on the x tick, so this tick only re-blocks: drop the
                // interact pair, keep the C08. When the hit stays here, nothing is removed.
                startBlinkBlocking(if (blinkSHitOnX) null else target)

                val c08Ticks = rollBlinkSC08Ticks()

                if (!blinkSEarlyHitRoll && c08Ticks > 1) {
                    // The C08 closes the cycle on this tick; C08Ticks - 1 idle ticks follow before
                    // the Reblink x tick.
                    val gaps = c08Ticks - 1
                    finishBlinkSCycle()

                    if (gaps > 0) {
                        blinkSGapLeft = gaps
                        blinkPhase = blinkSPhaseGap
                    } else {
                        blinkPhase = blinkSPhaseReblink
                    }
                } else {
                    blinkSHoldLeft = c08Ticks - 1

                    if (blinkSHoldLeft > 0) {
                        blinkPhase = blinkSPhaseIdle
                    } else {
                        // C08Ticks = 1: the C08 is the last packet of the cycle, so the unblink happens
                        // on this very tick. No empty x+2 exists; the next cycle starts on the next tick.
                        finishBlinkSCycle()
                        blinkPhase = 0
                    }
                }
            }

            // The extra ticks carry nothing: the C08 from x+1 already holds the server-side block.
            blinkSPhaseIdle -> if (--blinkSHoldLeft <= 0) {
                finishBlinkSCycle()
                blinkPhase = 0
            }

            blinkSPhaseGap -> if (--blinkSGapLeft <= 0) {
                blinkPhase = blinkSPhaseReblink
            }

            // Reblink is the next cycle's x tick: it re-opens the queue and sends the C07/C09 away.
            blinkSPhaseReblink -> {
                val earlyHit =
                    blinkSEarlyHitChance > 0 && nextInt(endExclusive = 100) < blinkSEarlyHitChance
                val c07 = blinkSC07Chance > 0 && nextInt(endExclusive = 100) < blinkSC07Chance

                if (earlyHit) {
                    openBlinkSCycle(earlyHit = true, c07 = c07)
                    sendBlinkSC09Away()
                    sendReturnC09()
                    blinkSSlot = -1

                    if (blinkAttackConfirmed() && attackEntity(currentTarget, true, fromBlink = true)) {
                        blinkSHitOnX = true
                    }
                } else if (blinkSXHit && c07 && blinkAttackConfirmed() &&
                    currentTarget.hurtTime <= hurtTime
                ) {
                    openBlinkSCycle(earlyHit = false, c07 = true)

                    val hit = attackEntity(currentTarget, true, fromBlink = true)
                    sendBlinkSC09Away()

                    if (hit) {
                        blinkSHitOnX = true
                    }
                } else {
                    openBlinkSCycle(earlyHit = false, c07 = c07)
                    sendBlinkSC09Away()
                    resetLastAttackedTicks()
                }
            }

            // A phase left over after a mode switch: drop it instead of owning every tick.
            else -> {
                abortBlink()
                return false
            }
        }

        return true
    }

    private fun abortBlink() {
        // BlinkS may still sit on the away slot; the server has to be brought back before we stop.
        // Slot 0 is a real slot, so anything outside 0..8 is the "nothing to restore" case.
        if (blinkSSlot in 0..8) {
            sendReturnC09()
            blinkSSlot = -1
        }

        if (blockStatus) {
            sendReleaseUseItem()
        }

        if (blinked || BlinkUtils.isBlinking) {
            reorderBlinkQueueForTickStructure()
            BlinkUtils.unblink()
        }

        blinked = false
        blinkPhase = 0
        blinkSHoldLeft = 0
        blinkSGapLeft = 0
        blinkSHitOnX = false
        blinkSC07Sent = false
        blinkSPendingXHit = false
        blockStatus = false
        renderBlocking = false
    }

    val onPacket = handler<PacketEvent> { event ->
        val player = mc.thePlayer ?: return@handler


        if (event.eventType == EventState.SEND && event.packet is C09PacketHeldItemChange &&
            !event.isCancelled
        ) {
            val slot = (event.packet as C09PacketHeldItemChange).slotId

            if (slot == lastC09Slot) {
                event.cancelEvent()
                return@handler
            }

            lastC09Slot = slot
        }

        if (!blinked) return@handler

        if (player.isDead || player.ticksExisted < 20 ||
            Blink.blinkingSend() || Blink.blinkingReceive()
        ) {
            BlinkUtils.unblink()
            blinked = false
            return@handler
        }

        BlinkUtils.blink(
            event.packet, event,
            receiveFilter = if (autoBlock == "BlinkS") blinkSEntityFilter else null
        )
    }

    /**
     * Checks if raycast landed on a different object
     *
     * The game requires at least 1 tick of cool-down on raycast object type change (miss, block, entity)
     * We are doing the same thing here but allow more cool-down.
     */
    private fun shouldDelayClick(currentType: MovingObjectPosition.MovingObjectType): Boolean {
        if (!useHitDelay) {
            return false
        }

        val lastAttack = attackTickTimes.lastOrNull()

        return lastAttack != null && lastAttack.first.typeOfHit != currentType && runTimeTicks - lastAttack.second <= hitDelayTicks
    }

    private fun checkIfAimingAtBox(
        targetToCheck: Entity, currentRotation: Rotation, eyes: Vec3, onSuccess: () -> Unit,
        onFail: () -> Unit = { },
    ) {
        if (targetToCheck.hitBox.isVecInside(eyes)) {
            onSuccess()
            return
        }

        // Recreate raycast logic
        val intercept = targetToCheck.hitBox.calculateIntercept(
            eyes, eyes + getVectorForRotation(currentRotation) * range.toDouble()
        )

        if (intercept != null) {
            // Is the entity box raycast vector visible? If not, check through-wall range
            hittable =
                isVisible(intercept.hitVec) || mc.thePlayer.getDistanceToEntityBox(targetToCheck) <= throughWallsRange

            if (hittable) {
                onSuccess()
                return
            }
        }

        onFail()
    }

    private fun switchToSlot(slot: Int) {

        SilentHotbar.selectSlotSilently(this, slot, immediate = true)
        SilentHotbar.resetSlot(this, true)
    }

    private fun shouldPrioritize(): Boolean = when {
        !onScaffold && (Scaffold.handleEvents() && (Scaffold.placeRotation != null || currentRotation != null) || Tower.handleEvents() && Tower.isTowering) -> true

        !onDestroyBlock && (Fucker.handleEvents() && !Fucker.noHit && Fucker.pos != null && !Fucker.isOwnBed || Nuker.handleEvents()) -> true

        activationSlot && SilentHotbar.currentSlot != preferredSlot - 1 -> true

        else -> false
    }

    private fun renderRangeIndicator() {
        if (!rangeIndicator) return

        val player = mc.thePlayer ?: return
        if (noInventoryAttack && mc.currentScreen is GuiContainer) return

        val pos = player.interpolatedPosition(player.prevPos)
        val renderPos = mc.renderManager.renderPos
        val x = pos.xCoord - renderPos.xCoord
        val y = pos.yCoord - renderPos.yCoord + 0.02
        val z = pos.zCoord - renderPos.zCoord
        val radius = maxRange.toDouble()

        val ringColor = if (hittable && target != null) rangeIndicatorActiveColor else rangeIndicatorColor
        val steps = 60

        GL11.glPushMatrix()
        GL11.glEnable(GL11.GL_BLEND)
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA)
        GL11.glDisable(GL11.GL_TEXTURE_2D)
        GL11.glEnable(GL11.GL_LINE_SMOOTH)
        GL11.glDisable(GL11.GL_DEPTH_TEST)
        GL11.glDisable(GL11.GL_LIGHTING)
        GL11.glDepthMask(false)

        GL11.glColor4f(ringColor.red / 255f, ringColor.green / 255f, ringColor.blue / 255f, ringColor.alpha / 255f * 0.35f)
        GL11.glBegin(GL11.GL_TRIANGLE_FAN)
        GL11.glVertex3d(x, y, z)
        for (i in 0..steps) {
            val angle = 2.0 * Math.PI * i / steps
            GL11.glVertex3d(x + cos(angle) * radius, y, z + sin(angle) * radius)
        }
        GL11.glEnd()

        if (rangeIndicatorOutline) {
            GL11.glLineWidth(2f)
            GL11.glColor4f(ringColor.red / 255f, ringColor.green / 255f, ringColor.blue / 255f, ringColor.alpha / 255f)
            GL11.glBegin(GL11.GL_LINE_LOOP)
            for (i in 0 until steps) {
                val angle = 2.0 * Math.PI * i / steps
                GL11.glVertex3d(x + cos(angle) * radius, y, z + sin(angle) * radius)
            }
            GL11.glEnd()
        }

        GL11.glDepthMask(true)
        GL11.glEnable(GL11.GL_DEPTH_TEST)
        GL11.glDisable(GL11.GL_LINE_SMOOTH)
        GL11.glEnable(GL11.GL_TEXTURE_2D)
        GL11.glDisable(GL11.GL_BLEND)
        GL11.glPopMatrix()
        GL11.glColor4f(1f, 1f, 1f, 1f)
    }

    private fun shouldQueuePredictedExitClick(): Boolean {
        if (!predictExitingRange || !hittable || cps.last <= 0) return false
        return willExitRange(exitPredictTicks.toDouble())
    }

    private fun handleFailedSwings() {
        if (!renderBoxOnSwingFail) return

        val box = AxisAlignedBB(0.0, 0.0, 0.0, 0.05, 0.05, 0.05)

        synchronized(swingFails) {
            val fadeSeconds = renderBoxFadeSeconds * 1000L
            val colorSettings = renderBoxColor

            val renderManager = mc.renderManager

            swingFails.removeAll {
                val timestamp = System.currentTimeMillis() - it.startTime
                val transparency = (0f..255f).lerpWith(1 - (timestamp / fadeSeconds).coerceAtMost(1.0F))

                val offsetBox = box.offset(it.vec3 - renderManager.renderPos)

                Render3D.drawAxisAlignedBB(offsetBox, colorSettings.color(a = transparency.roundToInt()))

                timestamp > fadeSeconds
            }
        }
    }

    private fun drawAimPointBox() {
        val player = mc.thePlayer ?: return
        val target = this.target ?: return

        if (!renderAimPointBox) {
            return
        }

        val f = aimPointBoxSize.toDouble()

        val box = AxisAlignedBB(0.0, 0.0, 0.0, f, f, f)

        val renderManager = mc.renderManager

        runWithSimulatedPosition(player, player.interpolatedPosition(player.prevPos)) {
            runWithSimulatedPosition(target, target.interpolatedPosition(target.prevPos)) {
                val rotationVec = player.eyes + getVectorForRotation(
                    serverRotation.lerpWith(currentRotation ?: player.rotation, mc.timer.renderPartialTicks)
                ) * player.getDistanceToEntityBox(target).coerceAtMost(range.toDouble())

                val offSetBox = box.offset(rotationVec - renderManager.renderPos)

                Render3D.drawAxisAlignedBB(offSetBox, aimPointBoxColor)
            }
        }
    }

    /**
     * Check if run should be cancelled
     */
    private val cancelRun inline get(): Boolean {
        return mc.thePlayer.isSpectator
                || !isAlive(mc.thePlayer)
                || noConsumeAttack == "NoRotation" && isConsumingItem()
                || shouldCancelDueToModuleState()
                || isEatingDisallowed()
                || isBlockingDisallowed()
    }

    private fun shouldCancelDueToModuleState(): Boolean {
        return (blinkCheck && FDPClient.moduleManager[Blink::class.java.simpleName]?.state == true)
                || (noScaffold && FDPClient.moduleManager[Scaffold::class.java.simpleName]?.state == true)
                || (noFly && FDPClient.moduleManager[Flight::class.java.simpleName]?.state == true)
                || (onSwording && mc.thePlayer.heldItem?.item !is ItemSword)
    }

    private fun isEatingDisallowed(): Boolean {
        return noEat && mc.thePlayer.isUsingItem && (
                mc.thePlayer.heldItem?.item is ItemFood || mc.thePlayer.heldItem?.item is ItemBucketMilk || mc.thePlayer.heldItem?.item is ItemPotion)
    }

    private fun isBlockingDisallowed(): Boolean {
        return noBlocking && mc.thePlayer.isUsingItem && mc.thePlayer.heldItem?.item is ItemBlock
    }

    /**
     * Check if [entity] is alive
     */
    private fun isAlive(entity: EntityLivingBase) = entity.isEntityAlive && entity.health > 0

    /**
     * Check if player is able to block
     */
    private val canBlock: Boolean
        get() {
            val player = mc.thePlayer ?: return false

            if (target != null && player.heldItem?.item is ItemSword) {
                if (smartAutoBlock) {
                    if (player.isMoving && forceBlock) return false

                    if (checkWeapon && target?.heldItem?.item !is ItemSword && target?.heldItem?.item !is ItemAxe) return false

                    if (player.hurtTime > maxOwnHurtTime) return false

                    val rotationToPlayer = toRotation(player.hitBox.center, true, target!!)

                    if (rotationDifference(rotationToPlayer, target!!.rotation) > maxDirectionDiff) return false

                    if (target!!.swingProgressInt > maxSwingProgress) return false

                    if (target!!.getDistanceToEntityBox(player) > blockRange) return false
                }

                if (player.getDistanceToEntityBox(target!!) > blockMaxRange) return false

                return true
            }

            return false
        }

    /**
     * Range
     */
    private val maxRange
        get() = max(range + scanRange, throughWallsRange)

    private fun getRange(entity: Entity) =
        (if (mc.thePlayer.getDistanceToEntityBox(entity) >= throughWallsRange) range + scanRange else throughWallsRange) - if (mc.thePlayer.isSprinting) rangeSprintReduction else 0F

    /**
     * HUD Tag
     */
    override val tag
        get() = targetMode

    val isBlockingChestAura
        get() = handleEvents() && target != null
}

data class SwingFailData(val vec3: Vec3, val startTime: Long)
