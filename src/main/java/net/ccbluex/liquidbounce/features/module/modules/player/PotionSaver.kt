/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.minecraft.potion.PotionEffect

object PotionSaver : Module(
    "PotionSaver",
    Category.PLAYER,
    Category.SubCategory.PLAYER_COUNTER,
    legacyNames = arrayOf("Saver"),
) {

    private val minMoveSpeed by float("MinMoveSpeed", 0.03f, 0f..1f)

    private val savedDurations = mutableMapOf<Int, Int>()

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val effects = player.activePotionEffects ?: return@handler
        val still = !player.isMoving || kotlin.math.hypot(player.motionX, player.motionZ) < minMoveSpeed

        for (effect in effects) {
            val id = effect.potionID
            val current = effect.duration
            val saved = savedDurations[id]

            if (still) {
                if (saved == null || saved < current) {
                    savedDurations[id] = current
                } else if (saved > current) {
                    player.addPotionEffect(
                        PotionEffect(id, saved, effect.amplifier, effect.isAmbient, effect.isShowParticles),
                    )
                }
            } else {
                savedDurations[id] = current
            }
        }
    }

    override fun onDisable() {
        savedDurations.clear()
    }
}