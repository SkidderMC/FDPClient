










/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
// Ported for FDPClient (community port)
package net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.other

import net.ccbluex.liquidbounce.event.MotionEvent
import net.ccbluex.liquidbounce.features.module.modules.movement.flymodes.FlyMode
import net.ccbluex.liquidbounce.utils.movement.MovementUtils.strafe

object BedwarsPractice : FlyMode("BedwarsPractice") {
    override fun onMotion(event: MotionEvent) {
        mc.thePlayer.motionY = 0.0
        strafe(0.3f)
    }
}