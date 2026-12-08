/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.RotationUpdateEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.toDegreesF
import net.ccbluex.liquidbounce.utils.extensions.toRadians
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.item.EntityEnderPearl
import net.minecraft.init.Items
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object CombatPearl : Module("CombatPearl", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val minDistance by float("MinDistance", 10f, 0f..20f)
    private val minHealth by float("MinHealth", 4f, 0f..20f)
    private val silentSlotSwitching by boolean("SilentSlotSwitching", true)

    private val rotationOptions = RotationSettings(this).withoutKeepRotation()

    private var lastAttackedTarget: EntityLivingBase? = null
    private var throwRotation: Rotation? = null
    private var aimTicks = 0
    private var pearlHotbarSlot = -1
    private var trackedEnemyPearl: EntityEnderPearl? = null
    private var savedHotbarSlot = -1

    val onWorld = handler<WorldEvent> {
        lastAttackedTarget = null
        resetPearlState()
    }

  override fun onEnable() {
        resetPearlState()
    }

  override fun onDisable() {
        restoreHotbar()
        lastAttackedTarget = null
        resetPearlState()
    }

    val onAttack = handler<AttackEvent> { event ->
        val target = event.targetEntity
        if (target is EntityLivingBase) {
            lastAttackedTarget = target
        }
    }

    val onGameTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        pearlHotbarSlot = findPearlHotbarSlot()
        if (pearlHotbarSlot < 0) {
            resetPearlState()
            return@handler
        }

        if (mc.currentScreen != null) return@handler
        if (player.health < minHealth) return@handler

        val rotation = throwRotation
        if (rotation != null) {
            aimTicks++
            if (aimTicks > 2) {
                throwPearl()
            }
            return@handler
        }

        val attacked = lastAttackedTarget ?: return@handler
        if (trackedEnemyPearl == null) {
            trackedEnemyPearl = findEnemyThrownPearl(attacked)
        }

        val enemyPearl = trackedEnemyPearl ?: return@handler
        if (enemyPearl.ticksExisted == 0 && player.getDistanceToEntityBox(enemyPearl) <
            attacked.getDistanceToEntityBox(enemyPearl)
        ) {
            resetPearlState()
            return@handler
        }

        if (enemyPearl.ticksExisted != 3) return@handler

        val landing = predictPearlLanding(enemyPearl) ?: run {
            resetPearlState()
            return@handler
        }

        if (player.getDistance(landing.xCoord, landing.yCoord, landing.zCoord) < minDistance) {
            resetPearlState()
            return@handler
        }

        throwRotation = calculateInterceptRotation(landing) ?: run {
            resetPearlState()
            return@handler
        }
        aimTicks = 0
    }

    val onRotationUpdate = handler<RotationUpdateEvent> {
        val rotation = throwRotation ?: return@handler
        setTargetRotation(rotation.fixedSensitivity(), rotationOptions)
    }

    private fun throwPearl() {
        val player = mc.thePlayer ?: return
        if (silentSlotSwitching && pearlHotbarSlot in 0..8) {
            savedHotbarSlot = player.inventory.currentItem
            player.inventory.currentItem = pearlHotbarSlot
        }
        mc.playerController.sendUseItem(player, mc.theWorld, player.heldItem)
        restoreHotbar()
        resetPearlState()
    }

    private fun restoreHotbar() {
        val player = mc.thePlayer ?: return
        if (savedHotbarSlot in 0..8) {
            player.inventory.currentItem = savedHotbarSlot
            savedHotbarSlot = -1
        }
    }

    private fun resetPearlState() {
        throwRotation = null
        aimTicks = 0
        trackedEnemyPearl = null
    }

    private fun findPearlHotbarSlot(): Int {
        val inventory = mc.thePlayer?.inventory ?: return -1
        return (0..8).firstOrNull { inventory.getStackInSlot(it)?.item == Items.ender_pearl } ?: -1
    }

    private fun findEnemyThrownPearl(attacked: EntityLivingBase): EntityEnderPearl? {
        val world = mc.theWorld ?: return null
        return world.loadedEntityList
            .asSequence()
            .filterIsInstance<EntityEnderPearl>()
            .filter { it.ticksExisted == 0 }
            .minByOrNull { attacked.getDistanceToEntityBox(it) }
    }

    private fun predictPearlLanding(pearl: EntityEnderPearl): Vec3? {
        var posX = pearl.posX
        var posY = pearl.posY
        var posZ = pearl.posZ
        var motionX = pearl.motionX
        var motionY = pearl.motionY
        var motionZ = pearl.motionZ

        repeat(300) {
            val before = Vec3(posX, posY, posZ)
            val after = Vec3(posX + motionX, posY + motionY, posZ + motionZ)
            val trace = mc.theWorld.rayTraceBlocks(before, after, false, true, false)
            if (trace != null) {
                return trace.hitVec
            }

            posX += motionX
            posY += motionY
            posZ += motionZ
            motionX *= 0.99
            motionY *= 0.99
            motionZ *= 0.99
            motionY -= 0.03
        }
        return null
    }

    private fun calculateInterceptRotation(landing: Vec3): Rotation? {
        val player = mc.thePlayer ?: return null
        var bestYaw = 0f
        var bestPitch = 0f
        var found = false

        val baseYaw = MathHelper.wrapAngleTo180_float(
            atan2(landing.zCoord - player.posZ, landing.xCoord - player.posX).toDegreesF() - 90f,
        )

        var pitchOffset = 0f
        while (pitchOffset <= 60f) {
            for (direction in intArrayOf(-1, 1)) {
                val testPitch = (player.rotationPitch - pitchOffset * direction).coerceIn(-90f, 90f)
                if (simulatePearlReaches(player, baseYaw, testPitch, landing)) {
                    bestYaw = baseYaw
                    bestPitch = testPitch
                    found = true
                    break
                }
            }
            if (found) break
            pitchOffset += 0.2f
        }

        if (!found) return null
        return Rotation(bestYaw, bestPitch)
    }

    private fun simulatePearlReaches(player: net.minecraft.client.entity.EntityPlayerSP, yaw: Float, pitch: Float, landing: Vec3): Boolean {
        val yawRadians = yaw.toRadians().toDouble()
        val pitchRadians = pitch.toRadians().toDouble()

        var posX = player.posX - cos(yawRadians) * 0.16
        var posY = player.entityBoundingBox.minY + player.eyeHeight - 0.1
        var posZ = player.posZ - sin(yawRadians) * 0.16

        var motionX = -sin(yawRadians) * cos(pitchRadians) * 0.4
        var motionY = -sin(pitchRadians) * 0.4
        var motionZ = cos(yawRadians) * cos(pitchRadians) * 0.4
        val speed = sqrt(motionX * motionX + motionY * motionY + motionZ * motionZ)
        if (speed == 0.0) return false

        motionX = motionX / speed * 1.5
        motionY = motionY / speed * 1.5
        motionZ = motionZ / speed * 1.5

        repeat(200) {
            val before = Vec3(posX, posY, posZ)
            val after = Vec3(posX + motionX, posY + motionY, posZ + motionZ)

            if (before.squareDistanceTo(landing) <= 2.25 || after.squareDistanceTo(landing) <= 2.25) {
                return true
            }

            val trace = mc.theWorld.rayTraceBlocks(before, after, false, true, false)
            if (trace != null) return false

            posX += motionX
            posY += motionY
            posZ += motionZ
            motionX *= 0.99
            motionY *= 0.99
            motionZ *= 0.99
            motionY -= 0.03
            if (posY <= 0.0) return false
        }
        return false
    }
}