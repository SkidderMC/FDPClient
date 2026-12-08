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
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.minecraft.entity.projectile.EntityArrow
import net.minecraft.util.Vec3
import kotlin.math.abs
import kotlin.math.sign

object ArrowDodger : Module("ArrowDodger", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS) {

    private val dodge by boolean("Dodge", true)
    private val arrowHitboxExpand by float("ArrowHitboxExpand", 0.2f, 0f..2f)
    private val inInventory by boolean("InInventory", false)

    private var dodgeForward = 0f
    private var dodgeStrafe = 0f

    val onMovementInput = handler<MovementInputEvent> { event ->
        if (!dodge || dodgeForward == 0f && dodgeStrafe == 0f) return@handler
        event.originalInput.moveForward = dodgeForward
        event.originalInput.moveStrafe = dodgeStrafe
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null && !inInventory) {
            dodgeForward = 0f
            dodgeStrafe = 0f
            return@handler
        }

        val threat = mc.theWorld.loadedEntityList
            .asSequence()
            .mapNotNull { threatFromArrow(it, player) }
            .maxByOrNull { it.danger }

        if (threat != null && threat.danger > 6.0 && dodge) {
            dodgeForward = threat.forward
            dodgeStrafe = threat.strafe
        } else {
            dodgeForward = 0f
            dodgeStrafe = 0f
        }
    }

    private data class ArrowThreat(val danger: Double, val forward: Float, val strafe: Float)

    private fun threatFromArrow(entity: Entity, player: EntityPlayer): ArrowThreat? {
        val arrow = entity as? EntityArrow ?: return null
        if (arrow.ticksExisted < 1) return null
        if (player.getDistanceToEntity(arrow) > 10f) return null

        val motion = Vec3(arrow.motionX, arrow.motionY, arrow.motionZ)
        if (motion.lengthVector() < 0.01) return null

        val expand = arrowHitboxExpand.coerceAtLeast(0.1f).toDouble()
        val future = player.positionVector.addVector(
            -motion.xCoord * 4.0 * expand,
            -motion.yCoord * 4.0 * expand,
            -motion.zCoord * 4.0 * expand,
        )
        val danger = 10.0 - abs(future.xCoord - player.posX) - abs(future.zCoord - player.posZ)
        return ArrowThreat(
            danger = danger,
            forward = sign(arrow.motionZ).toFloat(),
            strafe = sign(-arrow.motionX).toFloat(),
        )
    }
}