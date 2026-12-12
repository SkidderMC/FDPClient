/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat.utils

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.extensions.stopXZ
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.network.play.client.C0BPacketEntityAction
import net.minecraft.network.play.client.C0BPacketEntityAction.Action.START_SPRINTING
import net.minecraft.network.play.client.C0BPacketEntityAction.Action.STOP_SPRINTING

internal enum class HumanizedResetMode(
    val modeName: String,
    val defaultEnabled: Boolean,
    val apply: (player: EntityPlayerSP, doubleReset: Boolean) -> Boolean,
) {
    STap("STap", false, { player, _ ->
        player.isSprinting = false
        false
    }),
    LegitSneak("LegitSneak", false, { _, _ -> false }),
    Legit("Legit", true, { player, _ ->
        player.isSprinting = false
        false
    }),
    LegitFast("LegitFast", false, { player, _ ->
        sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
        if (player.isSprinting) {
            sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
        }
        false
    }),
    Fast("Fast", false, { player, _ ->
        player.isSprinting = false
        player.stopXZ()
        false
    }),
    LessPacket("LessPacket", false, { player, _ ->
        if (player.isSprinting) {
            player.isSprinting = false
        }
        sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
        player.serverSprintState = true
        true
    }),
    Packet("Packet", false, { player, _ ->
        sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
        sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
        player.serverSprintState = true
        true
    }),
    DoublePacket("DoublePacket", false, { player, _ ->
        sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
        sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
        sendPacket(C0BPacketEntityAction(player, STOP_SPRINTING))
        sendPacket(C0BPacketEntityAction(player, START_SPRINTING))
        player.serverSprintState = true
        true
    }),
    One("One", false, { player, _ ->
        player.serverSprintState = false
        false
    }),
}

internal class HumanizedResetModes : Configurable("ModeSettings") {

    private val toggles = HumanizedResetMode.entries.associateWith { mode ->
        val group = Configurable("${mode.modeName}Settings")
        addValue(group)
        group.boolean("Enabled", mode.defaultEnabled) to group.int("${mode.modeName}Chance", 100, 0..100, "%")
    }

    fun pick(): HumanizedResetMode {
        val enabled = toggles.filterValues { it.first.get() }
        if (enabled.isEmpty()) {
            return HumanizedResetMode.Legit
        }
        val total = enabled.values.sumOf { it.second.get() }
        if (total <= 0) {
            return enabled.keys.first()
        }
        var roll = nextInt(0, total)
        for ((mode, settings) in enabled) {
            val chance = settings.second.get()
            if (roll < chance) {
                return mode
            }
            roll -= chance
        }
        return enabled.keys.last()
    }
}
