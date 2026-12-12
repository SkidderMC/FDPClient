/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.FDPClient.hud
import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.utils.client.BlinkUtils
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.movement.Flight
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPackets
import net.ccbluex.liquidbounce.utils.client.AnticheatModeAdvisor
import net.ccbluex.liquidbounce.utils.client.ModeRisk
import net.ccbluex.liquidbounce.utils.client.ServerObserver
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Notification
import net.ccbluex.liquidbounce.ui.client.hud.element.elements.Type
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MovingObjectPosition
import net.minecraft.network.play.client.C03PacketPlayer
import kotlin.random.Random
import net.minecraft.network.play.client.C03PacketPlayer.C04PacketPlayerPosition
import net.minecraft.network.play.client.C03PacketPlayer.C06PacketPlayerPosLook
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.network.play.server.S01PacketJoinGame
import net.minecraft.network.play.server.S06PacketUpdateHealth
import net.minecraft.network.play.server.S07PacketRespawn
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.network.play.server.S27PacketExplosion
import net.minecraft.potion.Potion

private val CRITICAL_MODES = arrayOf(
    "Packet", "NCPPacket", "BlocksMC", "BlocksMC2", "NoGround", "Hop", "MiniJump", "TPHop",
    "Jump", "LowJump", "CustomMotion", "Visual", "IntaveLowHop", "Lag", "PacketEdit", "CustomPacket"
)

object Criticals : Module("Criticals", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val antiCheatValue = choices(
        "AntiCheat", arrayOf("Auto", "All", "NCP", "AAC", "Grim", "Vulcan", "Watchdog", "Verus", "Matrix", "Intave", "Spartan", "Polar"), "Auto"
    ).onChanged { refreshModeChoices(force = true) }
        .describe("Filter critical modes by a detected or explicitly selected anti-cheat family.")
    private val antiCheat by antiCheatValue

    private val modeValue = choices("Mode", CRITICAL_MODES.copyOf(), "Packet")
        .describe("Critical-hit mode with compatibility guidance for the selected anti-cheat.")
        .apply { onChanged { if (state) warnAboutMode(it) } }
    val mode by modeValue

    val delay by int("Delay", 0, 0..500)
        .describe("Minimum delay between critical hits.")
    private val hurtTime by int("HurtTime", 10, 0..10)
        .describe("Only crit when target hurt-time is at or below this.")
    private val onlyWhileSprinting by boolean("OnlyWhileSprinting", false)
        .describe("Restrict critical hits to sprint attacks for a more legit profile.")
    private val whenSprinting by choices("WhenSprinting", arrayOf("None", "OnAttack"), "None")
        .describe("Stop sprinting on attack so server-side criticals register even while sprinting.")
    private val autoSwitchSafest by boolean("AutoSwitchSafest", true)
        .describe("When a mode is likely detected, fall back to the safest mode for the profile.")
    private val customMotionY by float("Custom-Y", 0.2f, 0.01f..0.42f) { mode == "CustomMotion" }
        .describe("Upward motion used by the custom crit mode.")
    private val lagDuration by int("LagDuration", 200, 0..400) { mode == "Lag" }
        .describe("Maximum time outgoing packets are held, in order, while genuinely falling in Lag mode.")
    private val lagAutoJump by boolean("Lag-AutoJump", true) { mode == "Lag" }
        .describe("Jump on a grounded hit so the next hit lands while really falling.")
    private val packetEditGround by boolean("PacketEdit-Ground", false) { mode == "PacketEdit" }
        .describe("Mark movement packets as off-ground in PacketEdit mode.")
    private val packetEditYMin by float("PacketEdit-YMin", 0.000001f, 0f..1f) { mode == "PacketEdit" }
        .describe("Minimum Y offset for PacketEdit spoof packets.")
    private val packetEditYMax by float("PacketEdit-YMax", 0.00002f, 0f..1f) { mode == "PacketEdit" }
        .describe("Maximum Y offset for PacketEdit spoof packets.")
    private val customPacketInterval by int("CustomPacket-Interval", 3, 0..10) { mode == "CustomPacket" }
        .describe("Attacks to skip between CustomPacket criticals.")
    private val customPacketC06 by boolean("CustomPacket-C06", false) { mode == "CustomPacket" }
        .describe("Send look packets instead of position packets.")
    private val customPacketY1 by float("CustomPacket-Y1", 0.0625f, 0f..1f) { mode == "CustomPacket" }
    private val customPacketY2 by float("CustomPacket-Y2", 0.001f, 0f..1f) { mode == "CustomPacket" }
    private val customPacketY3 by float("CustomPacket-Y3", 0.001f, 0f..1f) { mode == "CustomPacket" }
    private val customPacketY4 by float("CustomPacket-Y4", 0.001f, 0f..1f) { mode == "CustomPacket" }
    private var customPacketAttacks = -1

    val msTimer = MSTimer()
    private val lagTimer = MSTimer()
    @Volatile
    private var laggingPackets = false
    private var lagArmed = false
    private var packetEditPending = false
    private var lastProfileFingerprint = ""
    private var lastModeWarning = ""

    override fun onEnable() {
        lastModeWarning = ""
        refreshModeChoices(force = true)
        warnAboutMode(mode)
        stopLag()
        packetEditPending = false
        if (mode == "NoGround")
            mc.thePlayer?.tryJump()
    }

    override fun onDisable() {
        stopLag()
        packetEditPending = false
    }

    val onTick = handler<GameTickEvent>(always = true) {
        val player = mc.thePlayer ?: return@handler

        if (laggingPackets) {
            if (!canHoldLag(player) || lagTimer.hasTimePassed(lagDuration)) {
                stopLag()
            }
        } else if (player.onGround) {
            lagArmed = true
        } else if (lagArmed && !BlinkUtils.isBlinking && canHoldLag(player)) {
            lagTimer.reset()
            laggingPackets = true
        }
    }

    val onLagPacket = handler<PacketEvent>(always = true, priority = -1) { event ->
        if (!laggingPackets) {
            return@handler
        }

        val packet = event.packet

        if (event.eventType == EventState.SEND) {
            synchronized(BlinkUtils.packets) {
                if (laggingPackets) {
                    BlinkUtils.blink(packet, event, sent = true, receive = false)
                }
            }
            return@handler
        }

        val breaksLag = when (packet) {
            is S08PacketPlayerPosLook, is S07PacketRespawn, is S01PacketJoinGame, is S27PacketExplosion -> true
            is S12PacketEntityVelocity -> packet.entityID == mc.thePlayer?.entityId
            is S06PacketUpdateHealth -> packet.health <= 0f
            else -> false
        }

        if (event.eventType == EventState.RECEIVE && breaksLag) {
            mc.addScheduledTask { stopLag() }
        }
    }

    val onWorld = handler<WorldEvent>(always = true) {
        stopLag()
    }

    val onLagAttack = handler<AttackEvent>(always = true, priority = 1) {
        if (laggingPackets) {
            stopLag()
        }
    }

    val onAttack = handler<AttackEvent> { event ->
        refreshModeChoices()
        if (event.targetEntity is EntityLivingBase) {
            val thePlayer = mc.thePlayer ?: return@handler
            val entity = event.targetEntity

            if (mode == "IntaveLowHop") {
                if (thePlayer.onGround && !thePlayer.isBurning) {
                    if (thePlayer.hurtTime != 10) {
                        if (thePlayer.hurtTime != 9) {
                            thePlayer.motionY = 0.085
                        }
                    }
                }
                return@handler
            }

            if (mode == "PacketEdit") {
                packetEditPending = true
                return@handler
            }

            if (mode == "Lag") {
                if (lagAutoJump && canCrit(thePlayer, entity)) {
                    thePlayer.tryJump()
                    msTimer.reset()
                }
                return@handler
            }

            if (!canCrit(thePlayer, entity))
                return@handler

            if (whenSprinting == "OnAttack" && thePlayer.isSprinting) {
                sendPackets(C0BPacketEntityAction(thePlayer, C0BPacketEntityAction.Action.STOP_SPRINTING))
                thePlayer.isSprinting = false
            }

            val (x, y, z) = thePlayer

            when (mode.lowercase()) {
                "custompacket" -> {
                    customPacketAttacks++
                    if (customPacketAttacks >= customPacketInterval) {
                        customPacketAttacks = -1
                        listOf(customPacketY1, customPacketY2, customPacketY3, customPacketY4).forEach { offset ->
                            if (customPacketC06) {
                                sendPackets(
                                    C06PacketPlayerPosLook(x, y + offset, z, thePlayer.rotationYaw, thePlayer.rotationPitch, false)
                                )
                            } else {
                                sendPackets(C04PacketPlayerPosition(x, y + offset, z, false))
                            }
                        }
                        thePlayer.onCriticalHit(entity)
                    }
                }

                "packet" -> {
                    sendPackets(
                        C04PacketPlayerPosition(x, y + 0.0625, z, true),
                        C04PacketPlayerPosition(x, y, z, false)
                    )
                    thePlayer.onCriticalHit(entity)
                }

                "ncppacket" -> {
                    sendPackets(
                        C04PacketPlayerPosition(x, y + 0.11, z, false),
                        C04PacketPlayerPosition(x, y + 0.1100013579, z, false),
                        C04PacketPlayerPosition(x, y + 0.0000013579, z, false)
                    )
                    mc.thePlayer.onCriticalHit(entity)
                }

                "blocksmc" -> {
                    sendPackets(
                        C04PacketPlayerPosition(x, y + 0.001091981, z, true),
                        C04PacketPlayerPosition(x, y, z, false)
                    )
                }

                "blocksmc2" -> {
                    if (thePlayer.ticksExisted % 4 == 0) {
                        sendPackets(
                            C04PacketPlayerPosition(x, y + 0.0011, z, true),
                            C04PacketPlayerPosition(x, y, z, false)
                        )
                    }
                }

                "hop" -> {
                    thePlayer.motionY = 0.1
                    thePlayer.fallDistance = 0.1f
                    thePlayer.onGround = false
                }

                "minijump" -> {
                    sendPackets(
                        C04PacketPlayerPosition(x, y + 0.0625, z, false),
                        C04PacketPlayerPosition(x, y, z, true)
                    )
                    thePlayer.motionY = 0.06
                    thePlayer.fallDistance = 0.06f
                    thePlayer.onGround = false
                    thePlayer.onCriticalHit(entity)
                }

                "tphop" -> {
                    sendPackets(
                        C04PacketPlayerPosition(x, y + 0.02, z, false),
                        C04PacketPlayerPosition(x, y + 0.01, z, false)
                    )
                    thePlayer.setPosition(x, y + 0.01, z)
                }

                "jump" -> thePlayer.motionY = 0.42
                "lowjump" -> thePlayer.motionY = 0.3425
                "custommotion" -> thePlayer.motionY = customMotionY.toDouble()
                "visual" -> thePlayer.onCriticalHit(entity)
            }

            msTimer.reset()
        }
    }

    val onPacket = handler<PacketEvent> { event ->
        val packet = event.packet

        if (packet is C03PacketPlayer) {
            if (mode == "NoGround") {
                packet.onGround = false
            }

            if (mode == "PacketEdit" && packetEditPending && mc.thePlayer?.onGround == true) {
                if (packetEditGround) {
                    packet.onGround = false
                }
                val minY = packetEditYMin.toDouble().coerceAtMost(packetEditYMax.toDouble())
                val maxY = packetEditYMax.toDouble().coerceAtLeast(packetEditYMin.toDouble())
                packet.y += Random.nextDouble(minY, maxY)
                packetEditPending = false
            }
        }
    }

    override val tag
        get() = mode

    private fun canCrit(thePlayer: net.minecraft.client.entity.EntityPlayerSP, entity: EntityLivingBase): Boolean {
        if (!thePlayer.onGround || thePlayer.isOnLadder || thePlayer.isInWeb || thePlayer.isInLiquid ||
            thePlayer.ridingEntity != null || entity.hurtTime > hurtTime ||
            Flight.handleEvents() || !msTimer.hasTimePassed(delay) ||
            (onlyWhileSprinting && !thePlayer.isSprinting)
        ) {
            return false
        }
        return true
    }

    private fun canCrit(thePlayer: net.minecraft.client.entity.EntityPlayerSP): Boolean {
        return !thePlayer.isOnLadder && !thePlayer.isInWeb && !thePlayer.isInLiquid && thePlayer.ridingEntity == null &&
            !thePlayer.isPotionActive(Potion.blindness) && thePlayer.health > 0f && !Flight.handleEvents()
    }

    private fun canHoldLag(player: net.minecraft.client.entity.EntityPlayerSP): Boolean =
        handleEvents() && mode == "Lag" && !player.onGround && player.fallDistance > 0f && player.motionY < 0.0 &&
            canCrit(player) && !FakeLag.isLagging && !mc.isSingleplayer && mc.currentServerData != null &&
            !(KillAura.handleEvents() && KillAura.blinkAutoBlock) &&
            (KillAura.handleEvents() && KillAura.target != null || raycastLivingTarget() != null)

    private fun raycastLivingTarget(): EntityLivingBase? {
        val mouseOver = mc.objectMouseOver ?: return null
        if (mouseOver.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) {
            return null
        }
        return mouseOver.entityHit as? EntityLivingBase
    }

    private fun stopLag() {
        synchronized(BlinkUtils.packets) {
            if (laggingPackets) {
                laggingPackets = false
                BlinkUtils.unblink()
            }
        }
        lagArmed = false
    }

    private fun refreshModeChoices(force: Boolean = false) {
        val observed = ServerObserver.guessAnticheat()?.takeUnless { it.equals("Unknown", true) }
        val fingerprint = "$antiCheat|${observed.orEmpty()}"
        if (!force && fingerprint == lastProfileFingerprint) return
        lastProfileFingerprint = fingerprint

        val available = AnticheatModeAdvisor.filteredModes("Criticals", antiCheat, observed, CRITICAL_MODES)
        modeValue.updateValues(available)

        val safest = safestAvailable(available, observed)
        val currentlyRisky = autoSwitchSafest && safest != null &&
            AnticheatModeAdvisor.isRiskyMode("Criticals", mode, antiCheat, observed)

        if (available.none { it.equals(mode, true) } || currentlyRisky) {
            val previous = mode
            modeValue.set(safest ?: available.first())
            if (state && !previous.equals(mode, true)) {
                hud.addNotification(Notification("Criticals compatibility",
                    "$previous unavailable here; switched to $mode.", Type.WARNING, 4500))
            }
        } else if (state) {
            warnAboutMode(mode)
        }
    }

    private fun safestAvailable(available: Array<String>, observed: String?): String? {
        val recommended = AnticheatModeAdvisor.recommendedModes("Criticals", antiCheat, observed)
        return recommended.firstOrNull { rec -> available.any { it.equals(rec, true) } }
            ?.let { rec -> available.first { it.equals(rec, true) } }
    }

    private fun warnAboutMode(selectedMode: String) {
        val observed = ServerObserver.guessAnticheat()?.takeUnless { it.equals("Unknown", true) }
        if (antiCheat.equals("Auto", true) && observed == null) return
        val advice = AnticheatModeAdvisor.assess("Criticals", selectedMode, antiCheat, observed)
        if (advice.risk == ModeRisk.RECOMMENDED) return

        val warningKey = "${advice.profile}|$selectedMode|${advice.risk}"
        if (warningKey == lastModeWarning) return
        lastModeWarning = warningKey
        val message = when (advice.risk) {
            ModeRisk.EXPERIMENTAL -> "$selectedMode is experimental on ${advice.profile.displayName}; server correction is possible."
            ModeRisk.LIKELY_DETECTED -> "Probable detection: $selectedMode on ${advice.profile.displayName}. Prefer ${advice.recommendedMode}."
            ModeRisk.RECOMMENDED -> return
        }
        hud.addNotification(Notification("Criticals compatibility", message, Type.WARNING, 4500))
    }
}
