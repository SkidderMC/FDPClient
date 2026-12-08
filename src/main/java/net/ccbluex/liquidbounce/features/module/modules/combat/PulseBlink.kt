/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.Scaffold
import net.ccbluex.liquidbounce.utils.client.BlinkUtils
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawEntityBox
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.network.play.client.C02PacketUseEntity
import net.minecraft.network.play.client.C03PacketPlayer
import net.minecraft.network.play.client.C07PacketPlayerDigging
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement
import net.minecraft.network.play.client.C09PacketHeldItemChange
import net.minecraft.network.play.client.C0DPacketCloseWindow
import net.minecraft.network.play.client.C0EPacketClickWindow
import net.minecraft.network.play.server.S07PacketRespawn
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.network.play.server.S27PacketExplosion
import java.awt.Color

/**
 * Pulse-style blink that holds packets for randomized move-tick windows,
 * then flushes on a break window or selected combat / action conditions.
 */
object PulseBlink : Module("PulseBlink", Category.COMBAT, Category.SubCategory.COMBAT_RAGE, gameDetecting = false) {

    private val packetDirection by choices("PacketDirection", arrayOf("OnlyOutgoing", "OnlyIncoming", "Both"), "OnlyOutgoing")
        .describe("Which packet directions are delayed while pulsing.")

    private val lagTicks by intRange("LagTicks", 5..6, 1..50)
        .describe("How many move packets to hold during a lag pulse.")
    private val lagBreakTicks by intRange("LagBreakTicks", 0..0, 0..20)
        .describe("How many move packets to wait between lag pulses.")

    private val combatMode by choices("CombatMode", arrayOf("Default", "DefaultCombat", "CombatOnly"), "DefaultCombat") {
        packetDirection == "OnlyOutgoing"
    }.describe("When to flush early while fighting nearby players.")

    private val flushOnAttack by boolean("FlushOnAttack", true)
        .describe("Flush held packets when you attack an entity.")
    private val flushOnVelocity by boolean("FlushOnVelocity", true)
        .describe("Flush when you receive velocity.")
    private val flushOnExplosion by boolean("FlushOnExplosion", true)
        .describe("Flush when an explosion applies motion.")
    private val flushOnTeleport by boolean("FlushOnTeleport", true)
        .describe("Flush when the server teleports you.")
    private val flushOnWorldChange by boolean("FlushOnWorldChange", true)
        .describe("Flush on respawn or world change packets.")
    private val flushOnInventory by boolean("FlushOnInventory", true)
        .describe("Flush on inventory click or close packets.")
    private val flushOnBreak by boolean("FlushOnBreak", false)
        .describe("Flush when digging blocks.")
    private val flushOnPlace by boolean("FlushOnPlace", false)
        .describe("Flush when placing blocks.")
    private val flushOnSlotSwitch by boolean("FlushOnSlotSwitch", false)
        .describe("Flush when switching hotbar slots.")
    private val flushOnUseItem by boolean("FlushOnUseItem", false)
        .describe("Flush while using an item.")
    private val flushOnGui by boolean("FlushOnGui", false)
        .describe("Flush while a GUI is open.")
    private val flushOnStill by boolean("FlushOnStill", true)
        .describe("Pause pulsing while standing still.")
    private val flushOnScaffold by boolean("FlushOnScaffold", true)
        .describe("Pause pulsing while scaffold is active.")

    private val fakePlayer by boolean("FakePlayer", true)
        .describe("Spawn a fake player at the last flushed position.")
    private val renderBox by boolean("RenderBox", true).subjective()
        .describe("Draw a box around your held-back position trail start.")
    private val boxColor by color("BoxColor", Color(0, 255, 0, 120)) { renderBox }.subjective()
        .describe("Color of the pulse position box.")

    private val timingGroup = Configurable("Timing")
    private val flushGroup = Configurable("Flush")
    private val renderGroup = Configurable("Render")

    private var movePacketCounter = 0
    private var delayingPackets = false
    private var activeLagTicks = 0
    private var activeLagBreakTicks = 0

    init {
        moveValues(timingGroup, "PacketDirection", "LagTicks", "LagBreakTicks", "CombatMode")
        moveValues(
            flushGroup,
            "FlushOnAttack", "FlushOnVelocity", "FlushOnExplosion", "FlushOnTeleport", "FlushOnWorldChange",
            "FlushOnInventory", "FlushOnBreak", "FlushOnPlace", "FlushOnSlotSwitch", "FlushOnUseItem",
            "FlushOnGui", "FlushOnStill", "FlushOnScaffold",
        )
        moveValues(renderGroup, "FakePlayer", "RenderBox", "BoxColor")
        addValues(listOf(timingGroup, flushGroup, renderGroup))
    }

    override fun onEnable() {
        rerollLagDurations()
        delayingPackets = false
    }

    override fun onDisable() {
        BlinkUtils.unblink()
        delayingPackets = false
        movePacketCounter = 0
    }

    override val tag
        get() = if (delayingPackets) "${BlinkUtils.packets.size + BlinkUtils.packetsReceived.size}" else "Idle"

    val onPacket = handler<PacketEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        if (player.isDead) return@handler

        val packet = event.packet

        if (packet is C03PacketPlayer && event.eventType == EventState.SEND) {
            movePacketCounter++
        }

        if (shouldFlushOnAttack(packet)) {
            flushAndReset()
            return@handler
        }

        if (flushOnInventory && (packet is C0EPacketClickWindow || packet is C0DPacketCloseWindow)) {
            flushAndReset()
            return@handler
        }

        if (flushOnBreak && packet is C07PacketPlayerDigging) {
            flushAndReset()
            return@handler
        }

        if (flushOnSlotSwitch && packet is C09PacketHeldItemChange) {
            flushAndReset()
            return@handler
        }

        if (flushOnPlace && packet is C08PacketPlayerBlockPlacement) {
            val placement = packet
            if (placement.placedBlockDirection != 255) {
                flushAndReset()
                return@handler
            }
        }

        if (flushOnVelocity && packet is S12PacketEntityVelocity && packet.entityID == player.entityId) {
            flushAndReset()
            return@handler
        }

        if (shouldFlushOnExplosion(packet)) {
            flushAndReset()
            return@handler
        }

        if (flushOnTeleport && packet is S08PacketPlayerPosLook) {
            flushAndReset()
            return@handler
        }

        if (flushOnWorldChange && packet is S07PacketRespawn) {
            flushAndReset()
            return@handler
        }

        if (!delayingPackets) return@handler

        when (packetDirection) {
            "OnlyOutgoing" -> BlinkUtils.blink(packet, event, sent = true, receive = false)
            "OnlyIncoming" -> BlinkUtils.blink(packet, event, sent = false, receive = true)
            else -> BlinkUtils.blink(packet, event)
        }
    }

    val onMotion = handler<MotionEvent> { event ->
        if (event.eventState != EventState.POST) return@handler

        val player = mc.thePlayer ?: return@handler
        if (player.isDead || player.ticksExisted <= 10) {
            BlinkUtils.unblink()
            delayingPackets = false
            return@handler
        }

        if (flushOnUseItem && player.isUsingItem) {
            flushAndReset()
            return@handler
        }

        if (flushOnGui && mc.currentScreen != null) {
            flushAndReset()
            return@handler
        }

        if (flushOnScaffold && Scaffold.handleEvents()) {
            delayingPackets = false
            movePacketCounter = 0
            return@handler
        }

        if (flushOnStill && !player.isMoving) {
            delayingPackets = false
            movePacketCounter = 0
            return@handler
        }

        when (packetDirection) {
            "OnlyOutgoing" -> BlinkUtils.syncSent()
            "OnlyIncoming" -> BlinkUtils.syncReceived()
        }

        if (packetDirection == "OnlyOutgoing" && shouldFlushForCombat()) {
            flushAndReset()
            return@handler
        }

        if (delayingPackets) {
            if (movePacketCounter >= activeLagTicks) {
                flushAndReset(reAddFake = true)
            }
        } else if (movePacketCounter >= activeLagBreakTicks) {
            delayingPackets = true
            rerollLagDurations()
            if (fakePlayer) BlinkUtils.addFakePlayer()
        }
    }

    val onRender3D = handler<Render3DEvent> {
        if (!renderBox || !delayingPackets) return@handler
        val player = mc.thePlayer ?: return@handler
        drawEntityBox(player, boxColor, true)
    }

    private fun shouldFlushForCombat(): Boolean {
        if (combatMode == "Default" || !delayingPackets) return false

        val player = mc.thePlayer ?: return false
        val auraTarget = KillAura.target

        if (combatMode == "DefaultCombat") {
            if (auraTarget != null && player.getDistanceToEntityBox(auraTarget) > 3.0) {
                return true
            }
            return mc.theWorld.playerEntities.any { other ->
                other is EntityPlayer &&
                    other != player &&
                    !other.isDead &&
                    player.getDistanceToEntity(other) < 6.1f
            }
        }

        // CombatOnly: flush unless aura already has a close target.
        return auraTarget == null || player.getDistanceToEntityBox(auraTarget) > 3.0
    }

    private fun shouldFlushOnAttack(packet: Any): Boolean {
        if (!flushOnAttack || !delayingPackets) return false
        return packet is C02PacketUseEntity && packet.action == C02PacketUseEntity.Action.ATTACK
    }

    private fun shouldFlushOnExplosion(packet: Any): Boolean {
        if (!flushOnExplosion || packet !is S27PacketExplosion) return false
        return packet.field_149152_f != 0f || packet.field_149153_g != 0f || packet.field_149159_h != 0f
    }

    private fun flushAndReset(reAddFake: Boolean = false) {
        BlinkUtils.unblink()
        delayingPackets = false
        rerollLagDurations()
        if (reAddFake && fakePlayer) {
            BlinkUtils.addFakePlayer()
        }
    }

    private fun rerollLagDurations() {
        activeLagTicks = lagTicks.random()
        activeLagBreakTicks = lagBreakTicks.random()
        movePacketCounter = 0
    }
}
