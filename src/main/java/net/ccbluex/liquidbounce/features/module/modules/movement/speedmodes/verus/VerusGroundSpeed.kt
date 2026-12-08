/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.verus

import net.ccbluex.liquidbounce.features.module.modules.movement.Speed
import net.ccbluex.liquidbounce.features.module.modules.movement.speedmodes.SpeedMode
import net.ccbluex.liquidbounce.utils.extensions.isInLiquid
import net.ccbluex.liquidbounce.utils.extensions.isMoving
import net.ccbluex.liquidbounce.utils.extensions.tryJump
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

/**
 * Alternate Verus ground hop with optional hurt-time damage boost.
 * Kept separate from VerusHop so both variants remain selectable.
 */
object VerusGroundSpeed : SpeedMode("VerusGroundSpeed") {

    override fun onUpdate() {
        val player = mc.thePlayer ?: return
        if (player.isInLiquid || player.isInWeb || player.isOnLadder) return

        val boost = Speed.verusGroundDamageBoost &&
            player.hurtTime != 0 &&
            player.fallDistance < 3f

        val target = if (boost) Speed.verusGroundBoostSpeed else 0.292f
        strafe(target)

        if (player.isMoving && player.onGround) {
            player.tryJump()
        } else {
            player.jumpMovementFactor = 0.1f
        }
    }
}
