/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextInt
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.enchantment.EnchantmentHelper
import net.minecraft.entity.EntityLivingBase
import net.minecraft.network.play.server.S12PacketEntityVelocity
import net.minecraft.network.play.server.S27PacketExplosion
import net.minecraft.util.MovingObjectPosition
import kotlin.math.min

object SmartClicking : Module("SmartClicking", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val smartHurtTimeStart by intRange("SmartHurtTimeStart", 2..3, 0..10)
    private val smartHurtTimeEnd by intRange("SmartHurtTimeEnd", 9..10, 0..10)
    private val maxDuration by intRange("MaxDuration", 10..10, 0..10)
    private val chance by int("Chance", 100, 0..100)
    private val smartHurtTime by boolean("SmartHurttime", false)
    private val reduceClickingInAir by boolean("ReduceClickingInAir", false)
    private val fakeAttacks by boolean("FakeAttacks", false)
    private val ratioBypass by boolean("RatioBypass", false) { !fakeAttacks }
    private val ratioStrength by float("RatioStrength", 1f, 0f..1f) { ratioBypass && !fakeAttacks }

    private val generalGroup = Configurable("General")
    private val hurtTimeGroup = Configurable("HurtTime")
    private val bypassGroup = Configurable("Bypass")

    init {
        moveValues(generalGroup, "Chance", "ReduceClickingInAir", "FakeAttacks")
        moveValues(hurtTimeGroup, "SmartHurttime", "SmartHurtTimeStart", "SmartHurtTimeEnd", "MaxDuration")
        moveValues(bypassGroup, "RatioBypass", "RatioStrength")
        addValues(listOf(generalGroup, hurtTimeGroup, bypassGroup))
    }

    private var shouldSuppress = false
    private var wasSuppressing = false
    private var bypassMaxDuration = false
    private var currentTarget: EntityLivingBase? = null
    private val targetTimeout = MSTimer()
    private var ticksWithoutClick = 0
    private var chancePassed = true
    private var lastEntityAttack = 0L
    private var smartHurtArmed = false
    private var smartHurtTrigger = 0L
    private var lastAttackedHurtResistant = 0
    private val ratioWindow = DoubleArray(40)
    private var ratioIndex = 0
    private var lastKnockback = 0L

    override fun onEnable() {
        shouldSuppress = false
        currentTarget = null
        ticksWithoutClick = 0
        ratioIndex = 0
        ratioWindow.fill(0.0)
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        val hover = mc.objectMouseOver

        currentTarget?.let {
            if (targetTimeout.hasTimePassed(1500L)) currentTarget = null
        }

        wasSuppressing = shouldSuppress
        shouldSuppress = false
        bypassMaxDuration = false

        val hintedTarget = if (hover?.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            hover.entityHit as? EntityLivingBase
        } else null

        val active = KillAura.target?.takeIf { KillAura.handleEvents() } ?: hintedTarget
        if (active != null) {
            currentTarget = active
            targetTimeout.reset()
        }

        if (currentTarget?.hurtTime == 10) {
            chancePassed = nextInt(0, 100) < chance
            if (chancePassed) {
                smartHurtTimeStart.random()
                smartHurtTimeEnd.random()
            }
        }

        val entityTarget = currentTarget
        if (hover == null) return@handler

        val lookingEntity = hover.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY ||
            reduceClickingInAir

        if (shouldSkipSuppress(hover, entityTarget, lookingEntity, chancePassed)) {
            bypassMaxDuration = false
            return@handler
        }

        var suppressWindow = entityTarget!!.hurtTime in (smartHurtTimeStart.first + 1)..smartHurtTimeEnd.last
        val sprintOk = shouldReduceSprintKnockback(entityTarget)

        if (smartHurtTime) {
            if (System.currentTimeMillis() - lastEntityAttack > 600 && lastAttackedHurtResistant > 4) {
                smartHurtArmed = true
            }
            if (shouldExtendSmartHurtWindow(suppressWindow, entityTarget, sprintOk)) {
                suppressWindow = true
            }
        }

        if (suppressWindow && sprintOk) {
            shouldSuppress = true
        }
    }

    val onPacket = handler<PacketEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        when (val packet = event.packet) {
            is S27PacketExplosion -> {
                if (kotlin.math.abs(packet.field_149152_f) > 0f || kotlin.math.abs(packet.field_149159_h) > 0f) {
                    lastKnockback = System.currentTimeMillis()
                }
            }
            is S12PacketEntityVelocity -> {
                if (packet.entityID == player.entityId &&
                    (kotlin.math.abs(packet.motionX) > 0 || kotlin.math.abs(packet.motionZ) > 0)
                ) {
                    lastKnockback = System.currentTimeMillis()
                }
            }
        }
    }

    @JvmStatic
    fun isSuppressingClicks(): Boolean = handleEvents() && shouldSuppress

    @JvmStatic
    fun handleClickGate(): Boolean {
        if (!handleEvents()) return false

        val manualHeld = mc.gameSettings.keyBindAttack.isKeyDown
        ticksWithoutClick = if (manualHeld || wasSuppressing) 0 else ticksWithoutClick + 1

        if (!isSuppressingClicks()) {
            recordRatio(1.0)
            if (ratioBypass && !fakeAttacks) {
                val mean = ratioWindow.average()
                if (Math.random() > mean) return true
            }
            return false
        }

        if (!manualHeld && wasSuppressing && shouldExpireSuppress()) {
            maxDuration.random()
            return false
        }

        if (fakeAttacks && manualHeld) {
            mc.objectMouseOver?.typeOfHit = MovingObjectPosition.MovingObjectType.MISS
        }

        recordRatio(1.0 - ratioStrength.coerceIn(0f, 1f).toDouble())
        return true
    }

    @JvmStatic
    fun noteEntityAttack() {
        lastEntityAttack = System.currentTimeMillis()
        val hover = mc.objectMouseOver ?: return
        if (hover.typeOfHit == MovingObjectPosition.MovingObjectType.ENTITY) {
            lastAttackedHurtResistant = hover.entityHit.hurtResistantTime
            if (smartHurtArmed) {
                smartHurtTrigger = System.currentTimeMillis()
                smartHurtArmed = false
            }
        }
    }

    private fun recordRatio(value: Double) {
        ratioWindow[ratioIndex % ratioWindow.size] = value
        ratioIndex++
    }

    private fun shouldSkipSuppress(
        hover: MovingObjectPosition,
        entityTarget: EntityLivingBase?,
        lookingEntity: Boolean,
        chancePassed: Boolean,
    ): Boolean {
        if (!lookingEntity) return true
        if (hover.entityHit !is EntityLivingBase) return true
        if (entityTarget == null) return true
        if (!chancePassed) return true
        return false
    }

    private fun shouldExtendSmartHurtWindow(
        suppressWindow: Boolean,
        entityTarget: EntityLivingBase,
        sprintOk: Boolean,
    ): Boolean {
        if (suppressWindow) return false
        if (entityTarget.hurtTime <= 0) return false
        if (!sprintOk) return false
        if (smartHurtArmed) return false
        return System.currentTimeMillis() - smartHurtTrigger < 500
    }

    private fun shouldExpireSuppress(): Boolean {
        if (maxDuration.last >= 10) return false
        return ticksWithoutClick >= maxDuration.random()
    }

    private fun shouldReduceSprintKnockback(target: EntityLivingBase): Boolean {
        val hasKbEnchant = EnchantmentHelper.getKnockbackModifier(mc.thePlayer) > 0
        if (hasKbEnchant) return true
        return target.hurtTime > min(3, smartHurtTimeStart.last)
    }
}
