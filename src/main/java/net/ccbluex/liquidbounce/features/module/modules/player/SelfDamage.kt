/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.EventState
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.PlayerTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper
import net.minecraft.network.play.client.C03PacketPlayer

object SelfDamage : Module("SelfDamage", Category.PLAYER, Category.SubCategory.PLAYER_COUNTER) {

    private val mode by choices("Mode", SelfDamageHelper.selfDamageModes.filter { it != "None" }.toTypedArray(), "Motion")
        .describe("How to apply self-damage.")
    private val setPositionYAdd by float("YAdd", 3.1f, -4f..4f) { mode == "SetPosition" }
    private val motion by float("Motion", 5f, 0f..10f) { mode == "Motion" }
    private val loops by int("Loops", 51, 1..100) { mode == "Custom" }
    private val yAddInLoopFirst by float("YAddInLoopFirst", 0.02f, 0f..1f) { mode == "Custom" }
    private val secondPacket by boolean("SecondPacket", true) { mode == "Custom" }
    private val yAddInLoopSecond by float("YAddInLoopSecond", 0.02f, 0f..1f) { mode == "Custom" && secondPacket }
    private val finishPacket by boolean("FinishPacket", true) { mode == "Custom" }
    private val yAddFinish by float("YAddFinish", 0f, 0f..1f) { mode == "Custom" && finishPacket }
    private val onlyOnGround by boolean("OnlyOnGround", false) { mode != "3Jump" }
    private val repeat by boolean("Repeat", false) { mode != "3Jump" }
    private val repeatTicks by int("RepeatTicks", 140, 0..200) { repeat && mode != "3Jump" }

    private var ticksSinceDamage = 0
    private var damageTriggered = false
    private var jumpCount = 0

    init {
        group("General", "Mode", "OnlyOnGround", "Repeat", "RepeatTicks")
        group("Motion", "Motion")
        group("SetPosition", "YAdd")
        group(
            "Custom",
            "Loops", "YAddInLoopFirst", "SecondPacket", "YAddInLoopSecond", "FinishPacket", "YAddFinish",
        )
    }

  override fun onEnable() {
        damageTriggered = false
        ticksSinceDamage = 0
        jumpCount = 0
    }

  override val tag
        get() = mode

    val onUpdate = handler<PlayerTickEvent> { event ->
        if (event.state != EventState.POST) return@handler
        val player = mc.thePlayer ?: return@handler

        if (!damageTriggered || mode == "3Jump") {
            if (onlyOnGround && !player.onGround && mode != "3Jump") return@handler
            applyDamage(player)
            damageTriggered = true
        }

        if (mode == "3Jump" || !repeat) return@handler
        if (ticksSinceDamage > repeatTicks) {
            ticksSinceDamage = 0
            applyDamage(player)
        }
        ticksSinceDamage++
    }

    val onPacket = handler<PacketEvent> { event ->
        if (event.eventType != EventState.SEND || mode != "3Jump" || jumpCount >= 4) return@handler
        val packet = event.packet
        if (packet is C03PacketPlayer) {
            SelfDamageHelper.spoofThreeJumpOutgoing(packet, jumpCount)
        }
    }

    private fun applyDamage(player: net.minecraft.client.entity.EntityPlayerSP) {
        if (mode == "3Jump") {
            jumpCount = SelfDamageHelper.handleThreeJump(player, jumpCount)
            return
        }

        SelfDamageHelper.apply(
            player,
            SelfDamageHelper.Options(
                mode = mode,
                motion = motion.toDouble(),
                loops = loops,
                yAddInLoopFirst = yAddInLoopFirst.toDouble(),
                secondPacket = secondPacket,
                yAddInLoopSecond = yAddInLoopSecond.toDouble(),
                finishPacket = finishPacket,
                yAddFinish = yAddFinish.toDouble(),
                setPositionYAdd = setPositionYAdd.toDouble(),
            ),
        )
    }
}