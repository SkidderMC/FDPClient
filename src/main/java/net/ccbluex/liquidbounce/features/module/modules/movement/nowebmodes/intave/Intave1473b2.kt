/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave

import net.ccbluex.liquidbounce.features.module.modules.movement.NoWeb
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving

object Intave1473b2 : NoWebMode("Intave1473b2") {
    private var wasInWeb = false

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        val inWeb = player.isInWeb
        if (!inWeb) {
            wasInWeb = false
            return
        }
        if (player.isMoving && player.ticksExisted % 4 != 0 && wasInWeb) {
            if (player.hurtTime > 0) {
                if (!NoWeb.intave1473b2StopOnHit) {
                    player.speedInAir = 0.02f
                    net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed = 0.2f
                }
            } else {
                player.speedInAir = 0.08f
                net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed = 0.3f
            }
        }
        wasInWeb = inWeb
    }
}
