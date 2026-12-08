/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.KeyStateEvent
import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.utils.CombatTargetUtil
import net.ccbluex.liquidbounce.features.module.modules.combat.utils.KnockbackTrajectoryUtil
import net.ccbluex.liquidbounce.features.module.modules.player.Reach
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.ccbluex.liquidbounce.utils.client.chat
import net.ccbluex.liquidbounce.utils.entity.PositionExtrapolation
import net.ccbluex.liquidbounce.utils.extensions.eyes
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToBox
import net.ccbluex.liquidbounce.utils.extensions.getNearestPointBB
import net.ccbluex.liquidbounce.utils.extensions.hitBox
import net.ccbluex.liquidbounce.utils.extensions.random
import net.ccbluex.liquidbounce.utils.input.safeKeyName
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationPriority
import net.ccbluex.liquidbounce.utils.rotation.RotationSettings
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.cancelTargetRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.serverRotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.setTargetRotation
import net.ccbluex.liquidbounce.utils.rotation.RaycastUtils
import net.ccbluex.liquidbounce.utils.render.RenderUtils
import net.ccbluex.liquidbounce.utils.simulation.SimulatedPlayer
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.ScaledResolution
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.play.client.C09PacketHeldItemChange
import net.minecraft.util.MathHelper
import net.minecraft.util.Vec3
import org.lwjgl.input.Keyboard
import java.awt.Color
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

object KBDisplacement : Module("KBDisplacement", Category.COMBAT, Category.SubCategory.COMBAT_RAGE) {

    private val mode by choices("Mode", arrayOf("Constant", "Dynamic"), "Constant")
    private val constantYawOffset by floatRange("YawOffset", 80f..100f, -180f..180f) { mode == "Constant" }
    private val minFallDownDistance by int("MinFallDownDistance", 20, 0..100) { mode == "Dynamic" }
    private val candidates by int("Candidates", 16, 4..36) { mode == "Dynamic" }
    private val dynamicFallback by choices("FallbackMode", arrayOf("Constant", "None"), "Constant") { mode == "Dynamic" }

    private val pitchOffset by floatRange("PitchOffset", -5f..5f, -90f..90f)
    private val forceAttack by boolean("ForceAttack", true)
    private val onlyAtKillAuraTarget by boolean("OnlyAtKillAuraTarget", false)
    private val maxHurtTime by int("MaxHurtTime", 0, 0..4)

    private val hudGroup = Configurable("HUD")
    private val showCompass by boolean("ShowCompass", true)
    private val posX by float("PosX", 50f, 0f..100f) { showCompass }
    private val posY by float("PosY", 50f, 0f..100f) { showCompass }
    private val hudSelectedColor by color("HudSelectedColor", Color(125, 211, 252, 220)) { showCompass }
    private val debug by boolean("Debug", false)

    private val hotkeySettings = (1..6).map { index ->
        Configurable("Hotkey$index").also { group ->
            group.keybind("Key", Keyboard.KEY_NONE)
            group.floatRange("Degree", 80f..100f, -180f..180f)
        }
    }

    private val rotationOptions = RotationSettings(this)
        .withoutKeepRotation()
        .withRequestPriority(RotationPriority.HIGH)
        .apply { immediate = true }

    private var displacementBinding: Pair<Int, Float>? = null
    private var displacing = false
    private var pendingForceAttack = false
    private var savedRotation: Rotation? = null
    private val raycastTimer = MSTimer()

    init {
        moveValues(hudGroup, "ShowCompass", "PosX", "PosY", "HudSelectedColor")
        addValues(listOf(hudGroup) + hotkeySettings)
    }

    override fun onDisable() {
        displacementBinding = null
        displacing = false
        pendingForceAttack = false
        savedRotation = null
        cancelTargetRotation(this, immediate = true)
    }

    val onKey = handler<KeyStateEvent> { event ->
        if (!event.pressed || mc.theWorld == null || mc.thePlayer == null) {
            return@handler
        }

        val pressed = hotkeySettings.withIndex().firstNotNullOfOrNull { (index, group) ->
            val keyValue = group.values.filterIsInstance<net.ccbluex.liquidbounce.config.KeyBindValue>().firstOrNull()
                ?: return@firstNotNullOfOrNull null
            if (event.key != keyValue.get()) {
                return@firstNotNullOfOrNull null
            }
            val degreeValue = group.values.filterIsInstance<net.ccbluex.liquidbounce.config.FloatRangeValue>().firstOrNull()
                ?: return@firstNotNullOfOrNull null
            index to degreeValue.random
        } ?: return@handler

        val (index, degree) = pressed
        val current = displacementBinding
        displacementBinding = if (current != null && current.first == index && current.second == degree) {
            null
        } else {
            index to degree
        }
    }

    val onTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (!displacing) {
            if (!player.isSprinting) {
                return@handler
            }

            val target = findTargetEntity() ?: return@handler
            if (target.hurtTime > maxHurtTime) {
                return@handler
            }

            val predictedPosition = PositionExtrapolation.getBestForEntity(target).getPositionInTicks(1.0)
            val displacementYaw = resolveDisplacementYaw(target, predictedPosition) ?: return@handler
            val eyes = predictPlayerEyes(displacementYaw)
            val predictedBox = target.hitBox.offset(
                predictedPosition.xCoord - target.posX,
                predictedPosition.yCoord - target.posY,
                predictedPosition.zCoord - target.posZ,
            )
            if (eyes.distanceTo(getNearestPointBB(eyes, predictedBox)) > getEffectiveAttackRange()) {
                return@handler
            }

            savedRotation = serverRotation
            val pitch = (serverRotation.pitch + pitchOffset.random()).coerceIn(-90f, 90f)
            setTargetRotation(Rotation(displacementYaw, pitch).fixedSensitivity(), rotationOptions, ticks = 1)
            displacing = true
            displacementBinding = null
            if (debug) {
                val delta = KnockbackTrajectoryUtil.calculateKnockbackAngleDelta(predictedPosition, displacementYaw)
                chat("Displaced knockback by: $delta")
            }
            return@handler
        }

        savedRotation?.let { setTargetRotation(it.fixedSensitivity(), rotationOptions, ticks = 1) }
        displacing = false
    }

    val onAttack = handler<AttackEvent> {
        if (displacing) {
            pendingForceAttack = true
        }
    }

    val onRender2D = handler<Render2DEvent> {
        if (!showCompass) {
            return@handler
        }

        val scaled = ScaledResolution(mc)
        val centerX = (32.0 + (scaled.scaledWidth - 64) * posX / 100.0).roundToInt()
        val centerY = (32.0 + (scaled.scaledHeight - 64) * posY / 100.0).roundToInt()
        var drewCircle = false

        val visibleHotkeys = hotkeySettings.mapIndexedNotNull { index, group ->
            val keyValue = group.values.filterIsInstance<net.ccbluex.liquidbounce.config.KeyBindValue>().firstOrNull()
                ?: return@mapIndexedNotNull null
            val keyCode = keyValue.get()
            if (keyCode <= 0) {
                return@mapIndexedNotNull null
            }
            val degreeValue = group.values.filterIsInstance<net.ccbluex.liquidbounce.config.FloatRangeValue>().firstOrNull()
                ?: return@mapIndexedNotNull null
            Triple(index, keyCode, (degreeValue.get().start + degreeValue.get().endInclusive) / 2f)
        }

        for ((index, keyCode, lastDegree) in visibleHotkeys) {
            val radians = Math.toRadians(lastDegree.toDouble())
            val markerX = centerX + (64.0 * sin(radians)).roundToInt()
            val markerY = centerY - (64.0 * cos(radians)).roundToInt()
            val selected = displacementBinding?.first == index

            if (!drewCircle) {
                RenderUtils.drawRoundedRect(
                    (centerX - 64).toFloat(),
                    (centerY - 64).toFloat(),
                    (centerX + 64).toFloat(),
                    (centerY + 64).toFloat(),
                    64f,
                    Color(20, 23, 28, 235).rgb,
                )
                drewCircle = true
            }

            val border = if (selected) hudSelectedColor.rgb else Color(48, 48, 48, 255).rgb
            RenderUtils.drawRoundedRect(
                (markerX - 18).toFloat(),
                (markerY - 18).toFloat(),
                (markerX + 18).toFloat(),
                (markerY + 18).toFloat(),
                6f,
                Color(20, 23, 28, 235).rgb,
            )
            RenderUtils.drawRoundedRect(
                (markerX - 20).toFloat(),
                (markerY - 20).toFloat(),
                (markerX + 20).toFloat(),
                (markerY + 20).toFloat(),
                6f,
                border,
            )

            var label = safeKeyName(keyCode)?.uppercase() ?: "?"
            if (label.length > 5) {
                label = label.substring(0, 5)
            }
            val width = mc.fontRendererObj.getStringWidth(label)
            mc.fontRendererObj.drawString(label, markerX - width / 2f, markerY - 3f, 0xFFF3F3F3.toInt(), false)
        }
    }

    val onPostTick = handler<GameTickEvent>(priority = -1) {
        if (!pendingForceAttack) {
            return@handler
        }

        pendingForceAttack = false
        if (!forceAttack) {
            return@handler
        }

        val player = mc.thePlayer ?: return@handler
        if (net.minecraft.client.settings.GameSettings.isKeyDown(mc.gameSettings.keyBindAttack)) {
            return@handler
        }

        val hovered = mc.objectMouseOver?.entityHit as? EntityLivingBase ?: return@handler
        if (player.getDistanceToBox(hovered.hitBox) > getEffectiveAttackRange()) {
            return@handler
        }
        mc.playerController.attackEntity(player, hovered)
        player.swingItem()
    }

    private fun resolveDisplacementYaw(entity: EntityLivingBase, predicted: Vec3): Float? {
        displacementBinding?.let { (_, degree) ->
            return MathHelper.wrapAngleTo180_float(serverRotation.yaw + degree)
        }

        return when (mode) {
            "Constant" -> MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw + constantYawOffset.random())
            "Dynamic" -> computeDynamicYaw(entity, predicted)
            else -> null
        }
    }

    private fun computeDynamicYaw(entity: EntityLivingBase, predicted: Vec3): Float? {
        val sampleCount = candidates
        val minFall = minFallDownDistance
        val step = 360f / sampleCount
        var bestYaw = 0f
        var bestDrop = Double.NEGATIVE_INFINITY

        repeat(sampleCount) { index ->
            val candidateYaw = index * step
            val result = KnockbackTrajectoryUtil.simulateKnockback(entity, predicted, candidateYaw, minFall)
            if (!result.fallsOffEdge) {
                return@repeat
            }
            if (result.dropScore <= bestDrop) {
                return@repeat
            }
            bestDrop = result.dropScore
            bestYaw = candidateYaw
        }

        if (bestDrop <= 0.0) {
            return when (dynamicFallback) {
                "Constant" -> MathHelper.wrapAngleTo180_float(mc.thePlayer.rotationYaw + constantYawOffset.random())
                else -> null
            }
        }
        return MathHelper.wrapAngleTo180_float(bestYaw)
    }

    private fun findTargetEntity(): EntityLivingBase? {
        if (onlyAtKillAuraTarget) {
            return CombatTargetUtil.getActiveTarget()
        }
        if (!raycastTimer.hasTimePassed(250)) {
            return null
        }

        val rotation = serverRotation
        val lookedAt = RaycastUtils.raycastEntity(
            range = getEffectiveAttackRange(),
            yaw = rotation.yaw,
            pitch = rotation.pitch,
        ) { it is EntityLivingBase } as? EntityLivingBase

        return CombatTargetUtil.getActiveTargetOrDefault(lookedAt)
    }

    private fun predictPlayerEyes(yaw: Float): Vec3 {
        val sim = SimulatedPlayer.fromClientPlayer(RotationUtils.modifiedInput).also {
            it.rotationYaw = yaw
        }
        sim.tick()
        return sim.pos.addVector(0.0, mc.thePlayer.eyeHeight.toDouble(), 0.0)
    }

    private fun getEffectiveAttackRange(): Double {
        val player = mc.thePlayer
        if (KillAura.handleEvents() && KillAura.target != null) {
            return Reach.combatReach.toDouble().coerceAtLeast(3.0)
        }
        if (Reach.handleEvents()) {
            return Reach.combatReach.toDouble()
        }
        return if (player != null && mc.playerController.isInCreativeMode) 4.5 else 3.0
    }

    override val tag
        get() = mode
}
