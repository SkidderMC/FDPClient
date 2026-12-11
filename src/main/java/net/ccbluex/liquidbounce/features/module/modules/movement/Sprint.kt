/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.SuperKnockback
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.Scaffold
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.setSprintSafely
import net.ccbluex.liquidbounce.utils.inventory.InventoryUtils.serverOpenInventory
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.activeSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.currentRotation
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.potion.Potion
import net.minecraft.util.MovementInput
import kotlin.math.abs

object Sprint : Module("Sprint", Category.MOVEMENT, Category.SubCategory.MOVEMENT_MAIN, gameDetecting = false) {
    val mode by choices("Mode", arrayOf("Legit", "Vanilla"), "Vanilla")
        .describe("How aggressively to keep sprinting.")

    val onlyOnSprintPress by boolean("OnlyOnSprintPress", false)
        .describe("Only auto-sprint while the sprint key is held.")
    private val alwaysCorrect by boolean("AlwaysCorrectSprint", false)
        .describe("Always correct the sprint state every tick.")

    val allDirections by boolean("AllDirections", true) { mode == "Vanilla" }
        .describe("Allow sprinting in any direction.")
    val jumpDirections by boolean("JumpDirections", false) { mode == "Vanilla" && allDirections }
        .describe("Keep omni-directional sprint while jumping.")

    private val allDirectionsLimitSpeed by float("AllDirectionsLimitSpeed", 1f, 0.75f..1f)
    { mode == "Vanilla" && allDirections }
        .describe("Cap on speed when sprinting in any direction.")
    private val allDirectionsLimitSpeedGround by boolean("AllDirectionsLimitSpeedOnlyGround", true)
    { mode == "Vanilla" && allDirections }
        .describe("Only apply the speed cap while on the ground.")

    private val blindness by boolean("Blindness", true) { mode == "Vanilla" }
        .describe("Stop sprinting while blinded.")
    private val usingItem by boolean("UsingItem", false) { mode == "Vanilla" }
        .describe("Stop sprinting while using an item.")
    private val inventory by boolean("Inventory", false) { mode == "Vanilla" }
        .describe("Stop sprinting while the inventory is open.")
    private val food by boolean("Food", true) { mode == "Vanilla" }
        .describe("Stop sprinting when out of hunger.")

    private val checkServerSide by boolean("CheckServerSide", false) { mode == "Vanilla" }
        .describe("Use server-side rotation to decide sprint.")
    private val checkServerSideGround by boolean("CheckServerSideOnlyGround", false)
    { mode == "Vanilla" && checkServerSide }
        .describe("Only use the server-side check while on the ground.")
    private val noPackets by boolean("NoPackets", false) { mode == "Vanilla" }
        .describe("Do not send sprint start/stop packets.")

    private val anticheatSprint by boolean("AntiCheatSprint", true)
        .describe("Stop sprinting when a silent rotation points more than ~45 degrees off your movement; modern anticheats reject sprinting off the yaw sent to the server.")
    val packetsEnabled: Boolean
        get() = !handleEvents() || mode == "Legit" || !noPackets

    private var isSprinting = false

    private val generalGroup = Configurable("General")
    private val directionsGroup = Configurable("Directions")
    private val conditionsGroup = Configurable("Conditions")
    private val serverSideGroup = Configurable("ServerSide")

    init {
        moveValues(generalGroup, "Mode", "OnlyOnSprintPress", "AlwaysCorrectSprint", "NoPackets", "AntiCheatSprint")
        moveValues(directionsGroup,
            "AllDirections", "JumpDirections", "AllDirectionsLimitSpeed", "AllDirectionsLimitSpeedOnlyGround")
        moveValues(conditionsGroup, "Blindness", "UsingItem", "Inventory", "Food")
        moveValues(serverSideGroup, "CheckServerSide", "CheckServerSideOnlyGround")

        addValues(listOf(generalGroup, directionsGroup, conditionsGroup, serverSideGroup))
    }
    override val tag
        get() = mode

    private fun applySprintState(player: EntityPlayerSP, state: Boolean) {
        player setSprintSafely state
        isSprinting = player.isSprinting
    }

    fun correctSprintState(movementInput: MovementInput, isUsingItem: Boolean) {
        val player = mc.thePlayer ?: return
        val scaffoldActive = Scaffold.handleEvents()
        val scaffoldControlsSprint = scaffoldActive && Scaffold.sprint
        val scaffoldModeSprint = scaffoldActive && Scaffold.scaffoldMode == "Sprint" && player.onGround && player.isMoving
        val suppressSprint = scaffoldActive && Scaffold.consumeSprintSuppression()

        if (SuperKnockback.breakSprint()) {
            applySprintState(player, false)
            return
        }

        if (scaffoldActive) {
            val scaffoldCanSprint = Scaffold.canSprint && (Scaffold.sprint || scaffoldModeSprint)
            if (!scaffoldCanSprint) {
                applySprintState(player, false)
                return
            }

            if (Scaffold.eagle == "Normal" && player.isMoving && player.onGround && Scaffold.eagleSneaking && Scaffold.eagleSprint) {
                applySprintState(player, !suppressSprint && !shouldStopSprinting(movementInput, isUsingItem, true))
                return
            }

            val ignoreDirectionCheck = (scaffoldControlsSprint || scaffoldModeSprint) && mode == "Vanilla"
            val newState = !suppressSprint && !shouldStopSprinting(movementInput, isUsingItem, ignoreDirectionCheck)
            applySprintState(player, newState)

            if (player.isSprinting && mode != "Legit") {
                if (!allDirectionsLimitSpeedGround || player.onGround) {
                    player.motionX *= allDirectionsLimitSpeed
                    player.motionZ *= allDirectionsLimitSpeed
                }
            }
            return
        }

        if (!handleEvents()) return
        if (onlyOnSprintPress && !player.isSprinting && !mc.gameSettings.keyBindSprint.isKeyDown) {
            if (!SuperKnockback.startSprint() && !isSprinting) {
                applySprintState(player, false)
                return
            }
        }

        if (handleEvents() || alwaysCorrect) {
            applySprintState(player, !shouldStopSprinting(movementInput, isUsingItem))

            if (player.isSprinting && allDirections && mode != "Legit") {
                if (!allDirectionsLimitSpeedGround || player.onGround) {
                    player.motionX *= allDirectionsLimitSpeed
                    player.motionZ *= allDirectionsLimitSpeed
                }
            }
        }
    }


    private fun shouldStopSprinting(movementInput: MovementInput, isUsingItem: Boolean, ignoreDirectionCheck: Boolean = false): Boolean {
        val player = mc.thePlayer ?: return false

        val isLegitModeActive = mode == "Legit"

        val strictRotation = activeSettings?.let {
            it.modernMovementCorrection == "Strict"
        } == true

        val modifiedForward = if (currentRotation != null && strictRotation) {
            player.movementInput.moveForward
        } else {
            movementInput.moveForward
        }

        if (!movementInput.isMoving) {
            return true
        }

        // A ladder never benefits from sprint: horizontal motion is clamped to 0.15, and the sprinting
        // attribute would otherwise flip Player.jumpMovementFactor between ticks.
        if (player.isCollidedHorizontally || player.isOnLadder) {
            return true
        }

        if ((blindness || isLegitModeActive) && player.isPotionActive(Potion.blindness) && !player.isSprinting) {
            return true
        }

        if ((food || isLegitModeActive) && !(player.foodStats.foodLevel > 6f || player.capabilities.allowFlying)) {
            return true
        }

        if ((usingItem || isLegitModeActive) && !NoSlow.handleEvents() && isUsingItem) {
            return true
        }

        if ((inventory || isLegitModeActive) && serverOpenInventory) {
            return true
        }

        // GrimAC's prediction only accepts sprint whose movement resolves to forward = 1 in the
        // frame of the yaw we send. When a silent server-side rotation points more than ~45 degrees
        // off our real movement, the server-frame forward drops below 1, so keeping sprint desyncs
        // every tick. Drop sprint here regardless of AllDirections or scaffold-controlled sprint.
        val silentRotationRejectsSprint = currentRotation != null &&
            activeSettings?.applyServerSide == true && modifiedForward < 0.8f
        if (anticheatSprint && silentRotationRejectsSprint) {
            return true
        }

        if (ignoreDirectionCheck) {
            return false
        }

        if (isLegitModeActive) {
            return modifiedForward < 0.8
        }

        if (allDirections) {
            return false
        }

        val threshold = if ((!usingItem || NoSlow.handleEvents()) && isUsingItem) 0.2 else 0.8
        val playerForwardInput = player.movementInput.moveForward

        if (!checkServerSide) {
            return if (currentRotation != null) {
                abs(playerForwardInput) < threshold || playerForwardInput < 0 && modifiedForward < threshold
            } else {
                playerForwardInput < threshold
            }
        }

        if (checkServerSideGround && !player.onGround) {
            return currentRotation == null && modifiedForward < threshold
        }

        return modifiedForward < threshold
    }

    val onPacket = handler<PacketEvent> { event ->
        if (mode == "Legit") {
            return@handler
        }

        val packet = event.packet
        if (packet !is C0BPacketEntityAction || !noPackets || event.isCancelled) {
            return@handler
        }
        if (packet.action == C0BPacketEntityAction.Action.STOP_SPRINTING || packet.action == C0BPacketEntityAction.Action.START_SPRINTING) {
            event.cancelEvent()
        }
    }
}
