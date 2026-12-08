/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave

import net.ccbluex.liquidbounce.features.module.modules.movement.NoWeb
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.NoWebMode
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.speed
import net.ccbluex.liquidbounce.utils.timing.MSTimer

// Ported for FDPClient (community port)
object Intave1477 : NoWebMode("Intave1477") {
    private var wasInWeb = false
    private val webTimer = MSTimer()

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        val inWeb = player.isInWeb

        if (!inWeb) {
            webTimer.reset()
            if (wasInWeb) {
                player.speedInAir = 0.02f
            }
            wasInWeb = false
            return
        }

        if (player.isMoving && player.ticksExisted % 4 != 0 && webTimer.hasTimePassed(250L)) {
            if (player.hurtTime > 0) {
                if (!NoWeb.intave1477StopOnHit) {
                    speed = 0.2f
                    player.speedInAir = 0.02f
                }
            } else {
                speed = 0.3f
                player.speedInAir = 0.08f
            }
        }

        wasInWeb = inWeb
    }
}