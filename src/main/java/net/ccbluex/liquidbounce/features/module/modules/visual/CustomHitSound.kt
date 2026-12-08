/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.client.asResourceLocation
import net.ccbluex.liquidbounce.utils.client.playSound
import net.minecraft.entity.EntityLivingBase

object CustomHitSound : Module(
    "CustomHitSound",
    Category.VISUAL,
    Category.SubCategory.RENDER_OVERLAY,
    gameDetecting = false,
) {

    private val sound by choices(
        "Sound",
        arrayOf("Orb", "Pop", "Click", "Bow", "Anvil", "Pling"),
        "Orb",
    ).describe("Vanilla sound played when you land a hit.")

    private val pitch by float("Pitch", 1f, 0.5f..2f)
        .describe("Hit sound pitch.")

    private var lastPlayAt = 0L

    private val soundPath: String
        get() = when (sound.lowercase()) {
            "pop" -> "random.pop"
            "click" -> "random.click"
            "bow" -> "random.bow"
            "anvil" -> "random.anvil_land"
            "pling" -> "note.pling"
            else -> "random.orb"
        }

    val onAttack = handler<AttackEvent> { event ->
        if (event.targetEntity !is EntityLivingBase) {
            return@handler
        }

        val now = System.currentTimeMillis()
        if (now - lastPlayAt < 40L) {
            return@handler
        }
        lastPlayAt = now

        mc.playSound(soundPath.asResourceLocation(), pitch)
    }
}