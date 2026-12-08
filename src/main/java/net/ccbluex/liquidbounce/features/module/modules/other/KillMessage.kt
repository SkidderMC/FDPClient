/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.event.EntityKilledEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.client.AntiBot.isBot
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.render.ColorUtils.stripColor
import net.minecraft.entity.player.EntityPlayer

object KillMessage : Module("KillMessage", Category.OTHER, Category.SubCategory.MISCELLANEOUS, subjective = true) {

    private val message by text("Message", "ez %s")
        .describe("Chat message sent on kill. %s is replaced with the target name.")
    private val playersOnly by boolean("PlayersOnly", true)
        .describe("Only send kill messages for player kills.")
    private val ignoreBots by boolean("IgnoreBots", true) { playersOnly }
        .describe("Skip kills on detected bots.")

    val onKill = handler<EntityKilledEvent> { event ->
        val target = event.targetEntity
        if (playersOnly && target !is EntityPlayer) {
            return@handler
        }
        if (ignoreBots && isBot(target)) {
            return@handler
        }
        if (!isSelected(target, true)) {
            return@handler
        }

        val name = stripColor(target.name)
        val formatted = message.replace("%s", name)
        mc.thePlayer?.sendChatMessage(formatted)
    }
}