@file:Suppress(
    "CyclomaticComplexMethod",
    "LongMethod",
    "NestedBlockDepth",
    "TooManyFunctions",
    "ComplexCondition",
    "LoopWithTooManyJumpStatements",
)

/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.RotationUpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.player.autoeagle.BridgeEdgeTracker
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.random
import net.ccbluex.liquidbounce.utils.extensions.eyes
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextBoolean
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.getVectorForRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.ccbluex.liquidbounce.utils.timing.ClickPattern
import net.ccbluex.liquidbounce.utils.timing.ClickPatterns
import net.ccbluex.liquidbounce.utils.timing.Clicker
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.init.Blocks
import net.minecraft.item.ItemBlock
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.MovingObjectPosition
import java.util.EnumSet
object AutoEagle : Module("AutoEagle", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val mode by choices("Mode", arrayOf("Eagle", "MoonWalk", "SilentBridge"), "Eagle")
        .describe("Bridging movement style while placing blocks.")

    private val minPitchToBridge by float("MinPitchToBridge", 65f, -90f..90f)
        .describe("Minimum look pitch before bridging assists activate.")
    private val onlyWhileSneak by boolean("OnlyWhileSneak", true)
        .describe("Only bridge while you are sneaking.")
    private val fastPlace by boolean("FastPlace", true)
        .describe("Throttle right clicks at the edge with a CPS pattern.")
    private val cps by intRange("CPS", 10..20, 1..40) { fastPlace }
    private val clickPatternName by choices("ClickPattern", ClickPatterns.names, "Stabilized") { fastPlace }
    private val clickPause by boolean("ClickPause", false) { fastPlace }
        .describe("Pause clicks when not standing on an edge window.")
    private val autoSwap by boolean("AutoSwap", false) { fastPlace }
        .describe("Silently swap to a block in the hotbar while bridging.")

    private val minSneakTicks by intRange("MinSneakTicks", 1..2, 1..5) { mode == "Eagle" }
    private val startDistToBlock by floatRange("StartDistToBlock", 0.05f..0.2f, -0.2f..0.5f) {
        mode == "Eagle" || mode == "MoonWalk"
    }

    private val moonWalkWideness by floatRange("MoonWalkWideness", 0.08f..0.15f, 0f..0.3f) { mode == "MoonWalk" }
    private val postPlacementStrafeTicks by intRange("PostPlacementStrafeTicks", 0..1, 0..8) { mode == "MoonWalk" }
    private val minMoonWalkTicks by intRange("MinMoonwalkTicks", 3..4, 0..10) { mode == "MoonWalk" }
    private val directionChangeDelay by intRange("DirectionChangeDelay", 0..1, 0..3) { mode == "MoonWalk" }
    private val sneakEveryBlocks by boolean("SneakEveryXBlocks", false) { mode == "MoonWalk" }
    private val blocksBetweenSneaks by intRange("BlocksBetweenSneaks", 30..32, 0..128) {
        mode == "MoonWalk" && sneakEveryBlocks
    }
    private val sneakDuration by intRange("SneakDuration", 11..15, 0..20) {
        mode == "MoonWalk" && sneakEveryBlocks
    }


    private val bridgeGroup = Configurable("Bridge")
    private val eagleGroup = Configurable("Eagle")
    private val moonWalkGroup = Configurable("MoonWalk")

    private val clickPattern: ClickPattern get() = ClickPatterns.byName(clickPatternName)
    private val clicker = Clicker()
    private val edgeTracker = BridgeEdgeTracker()
    private val swapTimer = MSTimer()

    private val rotationOptions = RotationSettings(this).withoutKeepRotation()

    private var eagling = false
    private var eagleSneakTicks = 0
    private var wasSneaking = false

    private var moonStrafe = 1
    private var moonWasFullBlock = false
    private var moonWasNearEdge = false
    private var moonTicksSincePlace = 0
    private var moonTicksSinceEdgeLeave = 0
    private var moonTicksSinceDirectionChange = 0
    private var moonLastStrafe = 0
    private var moonBlocksSinceSneak = 0
    private var moonRemainingSneakTicks = 0
    private var moonSneakStartDelay = 0

    private var silentRay: MovingObjectPosition? = null
    private var silentPitch = 0f

    init {
        moveValues(bridgeGroup, "Mode", "MinPitchToBridge", "OnlyWhileSneak", "FastPlace", "CPS",
            "ClickPattern", "ClickPause", "AutoSwap")
        moveValues(eagleGroup, "MinSneakTicks", "StartDistToBlock")
        moveValues(moonWalkGroup, "MoonWalkWideness", "PostPlacementStrafeTicks", "MinMoonwalkTicks",
            "DirectionChangeDelay", "SneakEveryXBlocks", "BlocksBetweenSneaks", "SneakDuration")
        addValues(listOf(bridgeGroup, eagleGroup, moonWalkGroup))
    }

    override fun onEnable() {
        clicker.reset()
        edgeTracker.reset()
        resetMoonWalk()
        silentRay = null
    }

    override fun onDisable() {
        silentRay = null
        SilentHotbar.resetSlot(this)
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        val input = event.originalInput
        if (!isPitchReady()) {
            eagling = false
            return@handler
        }

        val manualSneak = input.sneak || !onlyWhileSneak
        if (!onlyWhileSneak) {
            input.sneak = true
        }

        eagling = fastPlace && manualSneak && isPitchReady()

        when (mode) {
            "Eagle" -> handleEagleMovement(input, manualSneak)
            "MoonWalk" -> handleMoonWalkMovement(input, manualSneak)
            "SilentBridge" -> {
                if (manualSneak || !onlyWhileSneak) {
                    if (player.isMoving && isPitchReady()) {
                        input.sneak = false
                    }
                }
            }
        }

        if (!input.sneak && wasSneaking) {
            eagleSneakTicks = 0
        }
        wasSneaking = input.sneak
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        if (mode != "SilentBridge" || !isPitchReady()) {
            silentRay = null
            return@handler
        }

        val player = mc.thePlayer ?: return@handler
        val inputSneak = player.movementInput.sneak || !onlyWhileSneak
        if (!inputSneak) {
            silentRay = null
            return@handler
        }

        val hit = findSilentBridgeTarget(player.rotationYaw) ?: run {
            silentRay = null
            return@handler
        }

        silentRay = hit.first
        silentPitch = hit.second
        setTargetRotation(Rotation(player.rotationYaw, silentPitch).fixedSensitivity(), rotationOptions)
    }

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null) return@handler

        if (autoSwap && fastPlace && eagling && !swapTimer.hasTimePassed(350)) {
            val held = player.heldItem
            if (held == null || held.item !is ItemBlock || !isBridgeBlock(held.item as ItemBlock)) {
                val slot = findBridgeHotbarSlot()
                if (slot != -1) {
                    SilentHotbar.selectSlotSilently(this, slot, render = false)
                }
            }
        }

        if (silentRay != null && mode == "SilentBridge") {
            mc.objectMouseOver = silentRay
        }

        if (!fastPlace || !eagling) return@handler
        if (!mc.gameSettings.keyBindUseItem.isKeyDown) return@handler

        val mouseOver = mc.objectMouseOver ?: return@handler
        if (mouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return@handler
        val stack = player.heldItem ?: return@handler
        if (stack.item !is ItemBlock) return@handler

        val shouldPlace = edgeTracker.shouldBridgePlace()
        if (clickPause && !shouldPlace) return@handler

        val delay = clicker.nextDelay(clickPattern, cps.first, cps.last)
        if (!placeTimer.hasTimePassed(delay.toLong())) return@handler

        mc.rightClickMouse()
        placeTimer.reset()
        swapTimer.reset()

        if (mode == "MoonWalk") {
            moonTicksSincePlace = 0
            moonBlocksSinceSneak++
        }
    }

    private val placeTimer = MSTimer()

    private fun handleEagleMovement(
        input: net.minecraft.util.MovementInput,
        manualSneak: Boolean,
    ) {
        val player = mc.thePlayer ?: return
        if (!manualSneak && onlyWhileSneak) return
        if (!player.isMoving) return

        val supported = edgeTracker.hasSupportAhead(startDistToBlock.random().toDouble())
        if (input.sneak && !supported) {
            input.sneak = true
            eagleSneakTicks = 0
        } else if (eagleSneakTicks >= minSneakTicks.random() && mc.gameSettings.keyBindUseItem.isKeyDown) {
            input.sneak = false
        }
        eagleSneakTicks++
    }

    private fun handleMoonWalkMovement(
        input: net.minecraft.util.MovementInput,
        manualSneak: Boolean,
    ) {
        val player = mc.thePlayer ?: return
        if (!manualSneak && onlyWhileSneak) {
            resetMoonWalkCounters()
            return
        }

        if (!isMoonWalkPitch() || !player.isMoving) {
            resetMoonWalkCounters()
            return
        }

        if (mc.gameSettings.keyBindUseItem.isKeyDown) {
            input.sneak = false
        }

        if (sneakEveryBlocks) {
            handlePeriodicMoonSneak(input)
        } else {
            moonRemainingSneakTicks = 0
        }

        if (moonRemainingSneakTicks > 0) return

        val pos = BlockPos(player.posX, player.posY, player.posZ).down()
        val isFullBlock = mc.theWorld.getBlockState(pos).block.isFullBlock
        if (moonWasFullBlock != isFullBlock) {
            startDistToBlock.random()
            moonWalkWideness.random()
        }
        moonWasFullBlock = isFullBlock

        val nearEdge = edgeTracker.hasSupportAhead(startDistToBlock.random().toDouble())
        if (!nearEdge && moonWasNearEdge) {
            moonTicksSinceEdgeLeave = 0
            minMoonWalkTicks.random()
        }

        moonTicksSinceEdgeLeave++
        moonTicksSincePlace++

        if (nearEdge) {
            if (moonTicksSincePlace <= postPlacementStrafeTicks.random()
                || moonTicksSinceEdgeLeave <= minMoonWalkTicks.random()
            ) {
                applyMoonStrafe(input, pos)
            }
        } else {
            applyMoonStrafe(input, pos)
        }

        moonWasNearEdge = nearEdge
        moonLastStrafe = input.moveStrafe.toInt()
    }

    private fun handlePeriodicMoonSneak(input: net.minecraft.util.MovementInput) {
        if (moonBlocksSinceSneak >= blocksBetweenSneaks.random()) {
            moonBlocksSinceSneak = 0
            moonRemainingSneakTicks = sneakDuration.random()
            moonSneakStartDelay = RandomUtils.nextInt(3, 4)
        }

        if (moonSneakStartDelay > 0) {
            moonSneakStartDelay--
        }

        if (moonRemainingSneakTicks > 0 && moonSneakStartDelay == 0) {
            moonRemainingSneakTicks--
            input.sneak = true
        }
    }

    private fun applyMoonStrafe(input: net.minecraft.util.MovementInput, pos: BlockPos) {
        val player = mc.thePlayer ?: return
        val width = moonWalkWideness.random().toDouble()
        val strafe = when (player.horizontalFacing) {
            EnumFacing.NORTH -> moonStrafeAlongZ(pos, player.posZ, width, forward = true)
            EnumFacing.SOUTH -> moonStrafeAlongZ(pos, player.posZ, width, forward = false)
            EnumFacing.WEST -> moonStrafeAlongX(pos, player.posX, width, forward = true)
            EnumFacing.EAST -> moonStrafeAlongX(pos, player.posX, width, forward = false)
            else -> 0
        }
        applyDelayedStrafe(input, strafe)
    }

    private fun moonStrafeAlongZ(pos: BlockPos, z: Double, width: Double, forward: Boolean): Int {
        return if (forward) {
            when {
                pos.z + 0.5 - width > z -> -1
                pos.z + 0.5 + width < z -> 1
                else -> 0
            }
        } else {
            when {
                pos.z + 0.5 + width < z -> -1
                pos.z + 0.5 - width > z -> 1
                else -> 0
            }
        }
    }

    private fun moonStrafeAlongX(pos: BlockPos, x: Double, width: Double, forward: Boolean): Int {
        return if (forward) {
            when {
                pos.x + 0.5 - width > x -> -1
                pos.x + 0.5 + width < x -> 1
                else -> 0
            }
        } else {
            when {
                pos.x + 0.5 + width < x -> -1
                pos.x + 0.5 - width > x -> 1
                else -> 0
            }
        }
    }

    private fun applyDelayedStrafe(input: net.minecraft.util.MovementInput, desired: Int) {
        moonTicksSinceDirectionChange++
        if (moonLastStrafe != 0 && desired != 0 && moonLastStrafe != desired) {
            moonTicksSinceDirectionChange = 0
            moonStrafe = 0
        }

        if (moonTicksSinceDirectionChange >= directionChangeDelay.random()) {
            if (desired != 0) {
                moonStrafe = desired
            }
            input.moveStrafe = moonStrafe.toFloat()
        }
    }

    private fun resetMoonWalk() {
        moonStrafe = if (nextBoolean()) -1 else 1
        moonLastStrafe = moonStrafe
        resetMoonWalkCounters()
    }

    private fun resetMoonWalkCounters() {
        moonWasFullBlock = false
        moonWasNearEdge = false
        moonTicksSincePlace = 0
        moonTicksSinceEdgeLeave = 0
        moonTicksSinceDirectionChange = 0
        moonBlocksSinceSneak = 0
        moonRemainingSneakTicks = 0
        moonSneakStartDelay = RandomUtils.nextInt(1, 3)
    }

    private fun isPitchReady(): Boolean = mc.thePlayer?.rotationPitch?.let { it > minPitchToBridge } == true

    private fun isMoonWalkPitch(): Boolean {
        val pitch = mc.thePlayer?.rotationPitch ?: return false
        return pitch in 79.8f..80.5f
    }

    private fun findSilentBridgeTarget(yaw: Float): Pair<MovingObjectPosition, Float>? {
        val player = mc.thePlayer ?: return null
        val world = mc.theWorld ?: return null
        var lastPitch = Float.NaN
        var best: Pair<MovingObjectPosition, Float>? = null
        var i = 72f
        while (i < 90f) {
            val pitch = Rotation(yaw, i).fixedSensitivity().pitch
            if (pitch != lastPitch) {
                val eyes = player.eyes
                val look = getVectorForRotation(yaw, pitch)
                val reach = 4.5
                val end = eyes.addVector(look.xCoord * reach, look.yCoord * reach, look.zCoord * reach)
                val hit = world.rayTraceBlocks(eyes, end, false, false, true)
                if (hit != null
                    && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    && hit.sideHit !in EnumSet.of(EnumFacing.DOWN, EnumFacing.UP)
                    && hit.blockPos.y < player.posY
                ) {
                    best = hit to pitch
                }
            }
            lastPitch = pitch
            i += 0.05f
        }
        return best
    }

    private fun findBridgeHotbarSlot(): Int {
        val player = mc.thePlayer ?: return -1
        for (i in 0..8) {
            val stack = player.inventory.getStackInSlot(i) ?: continue
            val item = stack.item as? ItemBlock ?: continue
            if (isBridgeBlock(item)) return i
        }
        return -1
    }

    private fun isBridgeBlock(item: ItemBlock): Boolean {
        val block = item.block
        if (block in InventoryUtils.BLOCK_BLACKLIST) return false
        if (block == Blocks.air) return false
        return block.isFullCube
    }
}