@file:Suppress(
    "CyclomaticComplexMethod",
    "ComplexCondition",
    "LoopWithTooManyJumpStatements",
    "TooManyFunctions",
)

/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.block.material
import net.ccbluex.liquidbounce.utils.extensions.toDegreesF
import net.ccbluex.liquidbounce.utils.extensions.toRadians
import net.ccbluex.liquidbounce.utils.inventory.SilentHotbar
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationPriority
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.block.material.Material
import net.minecraft.item.ItemEnderPearl
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.util.BlockPos
import net.minecraft.util.EnumFacing
import net.minecraft.util.MathHelper
import net.minecraft.util.MovingObjectPosition
import net.minecraft.util.Vec3
import org.lwjgl.input.Keyboard
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Throws an ender pearl toward recently safe ground when falling into the void
 * or when a configured key is pressed.
 */
object AutoEnderPearl : Module("AutoEnderPearl", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val pearlOnKeyPressed by boolean("PearlOnKeyPressed", true)
        .describe("Require a key press before searching for a throw.")
    private val throwKey by keybind("ThrowKey", Keyboard.KEY_NONE) { pearlOnKeyPressed }
        .describe("Key that arms a pearl throw.")

    private val autoDisable by boolean("AutoDisable", true) { !pearlOnKeyPressed }
        .describe("Disable the module after a successful throw.")
    private val autoAirStuck by boolean("AutoAirStuck", true)
        .describe("Enable AirStuck after throwing until a teleport arrives.")
    private val unstuckIfPearlMissed by boolean("UnstuckIfPearlMissed", true) { autoAirStuck }
        .describe("Disable AirStuck if no pearl teleport arrives in time.")
    private val onlyIfFallingIntoVoid by boolean("OnlyIfFallingIntoVoid", true)
        .describe("Only throw while falling into the void.")
    private val minFallDistance by float("MinFallDistance", 3f, 0f..10f) { onlyIfFallingIntoVoid }
        .describe("Minimum fall distance before void rescue activates.")
    private val avoidLandingNearPlayers by boolean("AvoidLandingNearPlayers", true)
        .describe("Skip safe platforms with nearby players.")
    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)
        .describe("Switch to the pearl slot silently.")

    private val triggerGroup = Configurable("Trigger")
    private val safetyGroup = Configurable("Safety")

    private val rotationOptions = RotationSettings(this)
        .withoutKeepRotation()
        .withRequestPriority(RotationPriority.HIGH)

    private val recentSafePositions = ArrayDeque<BlockPos>(101)
    private val keyPressTimer = MSTimer()
    private val throwTimer = MSTimer()

    private var pearlHotbarSlot = -1
    private var readyToThrow = false
    private var pearlThrown = false
    private var receivedTeleportPacket = false
    private var pendingAirStuck = false
    private var lastSearchTimeMs = 0L

    private const val MOTION_FACTOR = 1.5
    private const val GRAVITY = 0.03
    private const val AIR_SLOWDOWN = 0.99
    private const val WATER_SLOWDOWN = 0.6

    init {
        moveValues(triggerGroup, "PearlOnKeyPressed", "ThrowKey", "AutoDisable", "AutoAirStuck", "UnstuckIfPearlMissed")
        moveValues(safetyGroup, "OnlyIfFallingIntoVoid", "MinFallDistance", "AvoidLandingNearPlayers", "SilentSlotSwitching")
        addValues(listOf(triggerGroup, safetyGroup))
    }

    override fun onEnable() {
        resetThrowState()
        recentSafePositions.clear()
    }

    override fun onDisable() {
        if (autoAirStuck && AirStuck.handleEvents()) {
            AirStuck.state = false
        }
        SilentHotbar.resetSlot(this)
        recentSafePositions.clear()
        resetThrowState()
    }

    val onKey = handler<KeyStateEvent> { event ->
        if (!pearlOnKeyPressed || !event.pressed) return@handler
        if (event.key != throwKey) return@handler
        val player = mc.thePlayer ?: return@handler
        if (onlyIfFallingIntoVoid && player.onGround) return@handler
        keyPressTimer.reset()
    }

    val onPacket = handler<PacketEvent> { event ->
        if (event.packet !is S08PacketPlayerPosLook || !autoAirStuck) return@handler
        if (shouldAutoDisable()) {
            state = false
        }
        AirStuck.state = false
        receivedTeleportPacket = true
    }

    val onWorld = handler<WorldEvent> {
        recentSafePositions.clear()
        SilentHotbar.resetSlot(this)
        resetThrowState()
    }

    val onTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.theWorld == null) return@handler

        recordSafeGroundPosition()

        if (pendingAirStuck) {
            pendingAirStuck = false
            if (autoAirStuck) {
                AirStuck.state = true
            }
        }

        if (autoAirStuck && unstuckIfPearlMissed && throwTimer.hasTimePassed(12_000) && !hasPearlInInventory()) {
            AirStuck.state = false
        }

        if (pearlThrown) {
            if (!player.onGround || !receivedTeleportPacket) return@handler
            resetThrowState()
            SilentHotbar.resetSlot(this)
            return@handler
        }

        if (!shouldThrowPearl()) {
            if (shouldAutoDisable()) {
                state = false
            }
            return@handler
        }

        if (pearlOnKeyPressed && keyPressTimer.hasTimePassed(2_000)) {
            pearlHotbarSlot = -1
            return@handler
        }

        pearlHotbarSlot = findPearlHotbarSlot()
        if (pearlHotbarSlot < 0) return@handler

        if (System.currentTimeMillis() - lastSearchTimeMs < 1_000L && !readyToThrow) {
            return@handler
        }

        if (!readyToThrow) {
            val aim = findThrowRotation() ?: run {
                lastSearchTimeMs = System.currentTimeMillis()
                return@handler
            }
            setTargetRotation(aim.fixedSensitivity(), options = rotationOptions)
            lastSearchTimeMs = System.currentTimeMillis()
            readyToThrow = true
            return@handler
        }

        SilentHotbar.selectSlotSilently(
            this,
            pearlHotbarSlot,
            ticksUntilReset = 5,
            immediate = true,
            render = !silentSlotSwitching,
        )

        val pearlStack = player.inventory.getStackInSlot(SilentHotbar.currentSlot)
        if (pearlStack?.item !is ItemEnderPearl) {
            return@handler
        }

        mc.rightClickMouse()
        throwTimer.reset()
        pearlThrown = true
        readyToThrow = false
        pearlHotbarSlot = -1

        if (autoAirStuck) {
            pendingAirStuck = true
        } else if (shouldAutoDisable()) {
            state = false
        }
    }

    private fun findThrowRotation(): Rotation? {
        val player = mc.thePlayer ?: return null
        for (pos in recentSafePositions.reversed()) {
            if (!isSafeLandingPlatform(pos.x, pos.y, pos.z)) continue
            if (avoidLandingNearPlayers && hasNearbyPlayers(pos)) continue

            val targetX = pos.x + 0.5
            val targetZ = pos.z + 0.5
            val yaw = MathHelper.wrapAngleTo180_float(
                (atan2(targetZ - player.posZ, targetX - player.posX).toDegreesF() - 90f)
            )

            for (pitch in -90..89) {
                val landing = simulatePearlLanding(yaw, pitch.toFloat()) ?: continue
                if (landing.sideHit == EnumFacing.UP &&
                    isSafeLandingPlatform(landing.blockPos.x, landing.blockPos.y, landing.blockPos.z)
                ) {
                    return Rotation(yaw, pitch.toFloat())
                }
            }
        }

        for (yawOffset in -180 until 180 step 4) {
            for (pitch in -90..89 step 2) {
                val yaw = MathHelper.wrapAngleTo180_float(player.rotationYaw + yawOffset)
                val landing = simulatePearlLanding(yaw, pitch.toFloat()) ?: continue
                if (landing.sideHit == EnumFacing.UP &&
                    isSafeLandingPlatform(landing.blockPos.x, landing.blockPos.y, landing.blockPos.z)
                ) {
                    return Rotation(yaw, pitch.toFloat())
                }
            }
        }

        return null
    }

    private fun simulatePearlLanding(yaw: Float, pitch: Float): MovingObjectPosition? {
        val player = mc.thePlayer ?: return null
        val world = mc.theWorld ?: return null

        val yawRad = yaw.toRadians().toDouble()
        val pitchRad = pitch.toRadians().toDouble()

        var posX = player.posX - cos(yawRad) * 0.16
        var posY = player.entityBoundingBox.minY + player.eyeHeight - 0.10000000149011612
        var posZ = player.posZ - sin(yawRad) * 0.16

        var motionX = -sin(yawRad) * cos(pitchRad) * 0.4
        var motionY = -sin(pitchRad) * 0.4
        var motionZ = cos(yawRad) * cos(pitchRad) * 0.4

        val distance = sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ)
        if (distance == 0.0) return null

        motionX = motionX / distance * MOTION_FACTOR
        motionY = motionY / distance * MOTION_FACTOR
        motionZ = motionZ / distance * MOTION_FACTOR

        repeat(200) {
            val before = Vec3(posX, posY, posZ)
            val after = Vec3(posX + motionX, posY + motionY, posZ + motionZ)
            val hit = world.rayTraceBlocks(before, after, false, true, false)
            if (hit != null) return hit

            posX += motionX
            posY += motionY
            posZ += motionZ

            if (BlockPos(posX, posY, posZ).material === Material.water) {
                motionX *= WATER_SLOWDOWN
                motionY *= WATER_SLOWDOWN
                motionZ *= WATER_SLOWDOWN
            } else {
                motionX *= AIR_SLOWDOWN
                motionY *= AIR_SLOWDOWN
                motionZ *= AIR_SLOWDOWN
            }
            motionY -= GRAVITY

            if (posY < 0.0) return null
        }

        return null
    }

    private fun shouldThrowPearl(): Boolean {
        val player = mc.thePlayer ?: return false
        val world = mc.theWorld ?: return false

        if (!onlyIfFallingIntoVoid) {
            return !pearlOnKeyPressed || !keyPressTimer.hasTimePassed(2_000)
        }

        if (player.onGround || player.fallDistance < minFallDistance) return false

        val hit = world.rayTraceBlocks(
            Vec3(player.posX, player.posY, player.posZ),
            Vec3(player.posX, minOf(0.0, player.posY - 50.0), player.posZ),
            true,
            true,
            false,
        )
        if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            pearlHotbarSlot = -1
            return false
        }

        return !pearlOnKeyPressed || !keyPressTimer.hasTimePassed(2_000)
    }

    private fun recordSafeGroundPosition() {
        val player = mc.thePlayer ?: return
        if (!player.onGround) return

        while (recentSafePositions.size > 100) {
            recentSafePositions.removeFirst()
        }

        val pos = BlockPos(player.posX, player.posY - 0.5, player.posZ)
        if (recentSafePositions.contains(pos)) return
        if (isSafeLandingPlatform(pos.x, pos.y, pos.z)) {
            recentSafePositions.addLast(pos)
        }
    }

    private fun isSafeLandingPlatform(x: Int, y: Int, z: Int): Boolean {
        val world = mc.theWorld ?: return false
        for (dx in -1..1) {
            for (dz in -1..1) {
                if (!world.getBlockState(BlockPos(x + dx, y, z + dz)).block.isFullBlock) {
                    return false
                }
            }
        }
        return true
    }

    private fun hasNearbyPlayers(pos: BlockPos): Boolean {
        val world = mc.theWorld ?: return false
        val player = mc.thePlayer ?: return false
        return world.playerEntities.any { other ->
            other !== player &&
                other.getDistance(pos.x + 0.5, pos.y + 0.5, pos.z + 0.5) < 10.0
        }
    }

    private fun findPearlHotbarSlot(): Int {
        val player = mc.thePlayer ?: return -1
        for (slot in 0..8) {
            val stack = player.inventory.getStackInSlot(slot) ?: continue
            if (stack.item is ItemEnderPearl) return slot
        }
        return -1
    }

    private fun hasPearlInInventory(): Boolean {
        val player = mc.thePlayer ?: return false
        for (slot in 0 until player.inventory.mainInventory.size) {
            val stack = player.inventory.mainInventory[slot] ?: continue
            if (stack.item is ItemEnderPearl) return true
        }
        return false
    }

    private fun shouldAutoDisable() = autoDisable && !pearlOnKeyPressed

    private fun resetThrowState() {
        readyToThrow = false
        pearlThrown = false
        pendingAirStuck = false
        receivedTeleportPacket = false
        pearlHotbarSlot = -1
    }
}
