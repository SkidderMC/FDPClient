/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.MovementInputEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.player.scaffolds.Scaffold
import net.ccbluex.liquidbounce.utils.extensions.isMoving

object HeadHitter : Module("HeadHitter", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val onlyWhileMoving by boolean("OnlyWhileMoving", true)
    private val onlyWhileJumping by boolean("OnlyWhileJumping", true)
    private val notWhileSneaking by boolean("NotWhileSneaking", true)
    private val notWhileScaffold by boolean("NotWhileScaffold", false)
    private val inInventory by boolean("InInventory", false)

    private fun shouldHeadHit(): Boolean {
        val player = mc.thePlayer ?: return false
        if (mc.currentScreen != null && !inInventory) return false
        if (notWhileScaffold && Scaffold.handleEvents()) return false
        if (notWhileSneaking && (player.isSneaking || mc.gameSettings.keyBindSneak.isKeyDown)) return false
        if (onlyWhileJumping && !mc.gameSettings.keyBindJump.isKeyDown) return false
        if (onlyWhileMoving && !player.isMoving) return false

        val ceilingY = kotlin.math.floor(player.posY) + 2.0
        return mc.theWorld?.getBlockState(net.minecraft.util.BlockPos(player.posX, ceilingY, player.posZ))?.block?.isFullBlock == true
    }

    val onMovementInput = handler<MovementInputEvent> { event ->
        if (shouldHeadHit() && !event.originalInput.jump) {
            event.originalInput.jump = true
        }
    }

    val onUpdate = handler<UpdateEvent> {
        if (shouldHeadHit()) {
            mc.thePlayer?.jumpTicks = 0
        }
    }
}