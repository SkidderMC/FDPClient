/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.Render3DEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.EntityLookup
import net.ccbluex.liquidbounce.utils.extensions.fixedSensitivityPitch
import net.ccbluex.liquidbounce.utils.extensions.fixedSensitivityYaw
import net.ccbluex.liquidbounce.utils.extensions.getDistanceToEntityBox
import net.ccbluex.liquidbounce.utils.extensions.isBlock
import net.ccbluex.liquidbounce.utils.extensions.isLookingOn
import net.minecraft.item.ItemBlock
import net.minecraft.client.settings.KeyBinding
import net.minecraft.item.EnumAction
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.Entity
import net.minecraft.entity.player.EntityPlayer
import net.ccbluex.liquidbounce.utils.timing.ClickDensitySpikeBank
import net.ccbluex.liquidbounce.utils.timing.ClickPattern
import net.ccbluex.liquidbounce.utils.timing.ClickPatterns
import net.ccbluex.liquidbounce.utils.timing.PatternCursor
import net.ccbluex.liquidbounce.utils.timing.RecordedClicks
import net.ccbluex.liquidbounce.utils.timing.Clicker
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextBoolean
import net.ccbluex.liquidbounce.utils.kotlin.RandomUtils.nextFloat

/**
 * AutoClicker module - Automatically clicks for you
 *
 * Automatically clicks the left or right mouse button when holding it down.
 * Features randomization (Jitter) and smart clicking logic.
 *
 * Revised by @itsakc-me
 */
object AutoClicker : Module("AutoClicker", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT) {

    private val simulateDoubleClicking by boolean("SimulateDoubleClicking", false)
        .describe("Occasionally fire a quick double click to mimic real clicking.")
    private val cps by intRange("CPS", 5..8, 1..50)
        .describe("Random clicks-per-second range to click within.")

    private val hurtTime by int("HurtTime", 10, 0..10) { left }
        .describe("Only attack when the target's hurt-time is at or below this.")

    private val right by boolean("Right", true)
        .describe("Auto click the right mouse button (use/block).")
    private val left by boolean("Left", true)
        .describe("Auto click the left mouse button (attack).")
    private val jitter by boolean("Jitter", false)
        .describe("Add small random timing jitter between clicks.")
    private val clickPatternName by choices("ClickPattern", ClickPatterns.names + "Recorded", "Stabilized")
        .describe("Shape of the click-timing distribution.")
    private val recordedProfile by text("RecordedProfile", "latest") { clickPatternName == "Recorded" }
        .describe("JSON profile from ClickRecorder. Uses Stabilized if missing.")
    private val leftPattern = PatternCursor()
    private val rightPattern = PatternCursor()
    private val clickPattern get() = ClickPatterns.byName(clickPatternName)
    private val densitySpikes by boolean("DensitySpikes", false) { clickPatternName == "Density" }
        .describe("Weighted spike timing for Density clicks.")
    private val pressedSpikeGroup = Configurable("PressedSpikes")
    private val unpressedSpikeGroup = Configurable("UnpressedSpikes")
    private val densitySpikeBank by lazy {
        ClickDensitySpikeBank(
            pressedSpikeGroup,
            unpressedSpikeGroup,
            { densitySpikes },
        )
    }

    private val requiresNoInput by boolean("RequiresNoInput", false) { left }
        .describe("Only click when you are not manually clicking.")
    private val maxAngleDifference by float("MaxAngleDifference", 30f, 10f..180f) { left && requiresNoInput }
        .describe("Max angle to the target for the click to register.")
    private val range by float("Range", 3f, 0.1f..5f) { left && requiresNoInput }
        .describe("Max reach distance to the target.")

    private val onlyBlocks by boolean("OnlyBlocks", true) { right }
        .describe("Right click only when holding a placeable block.")

    private val delayStart by int("DelayStart", 0, 0..2000, suffix = "ms")
        .describe("Delay before clicking starts after holding the button.")
    private val onlyBlock by boolean("OnlyBlock", false) { left }
        .describe("Left click only while blocking with a sword.")
    private val onItemUse by boolean("OnItemUse", true)
        .describe("Keep clicking while using/eating an item.")
    private val delayPostStopUse by int("DelayPostStopUse", 0, 0..2000, suffix = "ms") { !onItemUse }
        .describe("Delay before resuming clicks after item use stops.")

    private val clickGroup = Configurable("Click")
    private val jitterGroup = Configurable("Jitter")
    private val leftInputGroup = Configurable("LeftInput")
    private val rightClickGroup = Configurable("RightClick")
    private val timingGroup = Configurable("Timing")

    init {
        moveValues(clickGroup,
            "SimulateDoubleClicking", "CPS", "HurtTime", "Right", "Left")
        moveValues(jitterGroup, "Jitter", "ClickPattern", "RecordedProfile", "DensitySpikes")
        addValues(listOf(pressedSpikeGroup, unpressedSpikeGroup))
        moveValues(leftInputGroup,
            "RequiresNoInput", "MaxAngleDifference", "Range", "OnlyBlock")
        moveValues(rightClickGroup, "OnlyBlocks")
        moveValues(timingGroup,
            "DelayStart", "OnItemUse", "DelayPostStopUse")

        addValues(listOf(
            clickGroup, jitterGroup, leftInputGroup, rightClickGroup, timingGroup,
        ))
    }
    private val leftClicker = Clicker()
    private val rightClicker = Clicker()

    private var rightDelay = generateNewClickTime(rightClicker)
    private var rightLastSwing = 0L
    private var leftDelay = generateNewClickTime(leftClicker)
    private var leftLastSwing = 0L

    private var rightHeldSince = 0L
    private var leftHeldSince = 0L
    private var lastUsingItem = 0L

    private var lastBlocking = 0L

    val canClick
        get() = mc.thePlayer?.capabilities?.isCreativeMode == true || mc.objectMouseOver?.typeOfHit?.isBlock != true

    private var shouldJitter = false

    private var target: EntityLivingBase? = null

    override fun onEnable() {
        leftDelay = generateNewClickTime(leftClicker)
        rightDelay = generateNewClickTime(rightClicker)
    }

    override fun onDisable() {
        leftPattern.next(null)
        rightPattern.next(null)
        rightLastSwing = 0L
        leftLastSwing = 0L
        rightHeldSince = 0L
        leftHeldSince = 0L
        lastUsingItem = 0L
        lastBlocking = 0L
        leftClicker.reset()
        rightClicker.reset()
        target = null
    }

    val onAttack = handler<AttackEvent> { event ->
        if (!left) return@handler
        target = event.targetEntity as EntityLivingBase
    }

    val onRender3D = handler<Render3DEvent> {
        mc.thePlayer?.let { thePlayer ->
            val time = System.currentTimeMillis()
            val doubleClick = if (simulateDoubleClicking && nextBoolean() && nextBoolean()) 1 else 0

            rightHeldSince = if (mc.gameSettings.keyBindUseItem.isKeyDown) {
                if (rightHeldSince == 0L) time else rightHeldSince
            } else 0L

            leftHeldSince = if (mc.gameSettings.keyBindAttack.isKeyDown) {
                if (leftHeldSince == 0L) time else leftHeldSince
            } else 0L

            if (thePlayer.isUsingItem) lastUsingItem = time

            if (right && mc.gameSettings.keyBindUseItem.isKeyDown && time - rightLastSwing >= rightDelay
                && (!onlyBlocks || thePlayer.heldItem?.item is ItemBlock)
                && heldLongEnough(rightHeldSince, time) && canClickWhileUsing(thePlayer, time)) {
                handleRightClick(time, doubleClick)
            }

            if (requiresNoInput && left && canClick && time - leftLastSwing >= leftDelay
                && (!onlyBlock || mc.objectMouseOver.typeOfHit.isBlock)
                && heldLongEnough(leftHeldSince, time) && canClickWhileUsing(thePlayer, time)) {
                val nearbyEntity = getNearestEntityInRange() ?: return@handler
                if (!thePlayer.isLookingOn(nearbyEntity, maxAngleDifference.toDouble())) return@handler

                handleLeftClick(time, doubleClick)
            } else if (left && mc.gameSettings.keyBindAttack.isKeyDown && !mc.gameSettings.keyBindUseItem.isKeyDown && canClick && time - leftLastSwing >= leftDelay
                && (!onlyBlock || mc.objectMouseOver.typeOfHit.isBlock)
                && heldLongEnough(leftHeldSince, time) && canClickWhileUsing(thePlayer, time)) {
                handleLeftClick(time, doubleClick)
            }
        }
    }

    private fun heldLongEnough(heldSince: Long, time: Long) =
        delayStart <= 0 || (heldSince != 0L && time - heldSince >= delayStart)

    private fun canClickWhileUsing(thePlayer: EntityLivingBase, time: Long): Boolean {
        if (onItemUse) return true
        if ((thePlayer as? EntityPlayer)?.isUsingItem == true) return false
        return delayPostStopUse <= 0 || time - lastUsingItem >= delayPostStopUse
    }

    val onUpdate = handler<UpdateEvent> {
        mc.thePlayer?.let { thePlayer ->

            shouldJitter = !mc.objectMouseOver.typeOfHit.isBlock &&
                    (thePlayer.isSwingInProgress || mc.gameSettings.keyBindAttack.pressTime != 0)

            if (jitter && ((left && canClick && shouldJitter)
                        || (right && !thePlayer.isUsingItem && mc.gameSettings.keyBindUseItem.isKeyDown
                        && ((onlyBlocks && thePlayer.heldItem.item is ItemBlock) || !onlyBlocks)))
            ) {

                if (nextBoolean()) thePlayer.fixedSensitivityYaw += nextFloat(-1F, 1F)
                if (nextBoolean()) thePlayer.fixedSensitivityPitch += nextFloat(-1F, 1F)
            }
        }
    }

    private val entities by EntityLookup<EntityLivingBase> {
        isSelected(it, true) && mc.thePlayer.getDistanceToEntityBox(it) <= range
    }

    private fun getNearestEntityInRange(): Entity? {
        val player = mc.thePlayer ?: return null

        return entities.minByOrNull { player.getDistanceToEntityBox(it) }
    }

    fun canItemBlock() = mc.thePlayer.heldItem?.itemUseAction in arrayOf(EnumAction.BLOCK)

    private fun handleLeftClick(time: Long, doubleClick: Int) {
        if (SmartClicking.isSuppressingClicks()) return
        if (target != null && target!!.hurtTime > hurtTime) return

        val perfectExtra = PerfectHit.extraClicksForFrame(
            manualAttackHeld = false,
            autoclickerLeftHeld = true,
        )

        repeat(1 + doubleClick + perfectExtra) {
            KeyBinding.onTick(mc.gameSettings.keyBindAttack.keyCode)
        }

        SmartClicking.noteEntityAttack()
        leftLastSwing = time
        leftDelay = generateNewClickTime(leftClicker)
    }

    private fun handleRightClick(time: Long, doubleClick: Int) {
        repeat(1 + doubleClick) {
            KeyBinding.onTick(mc.gameSettings.keyBindUseItem.keyCode)
        }

        rightLastSwing = time
        rightDelay = generateNewClickTime(rightClicker)
    }

    fun generateNewClickTime(clicker: Clicker = leftClicker): Int {
        val cursor = if (clicker === leftClicker) leftPattern else rightPattern
        val recorded = if (clickPatternName == "Recorded") RecordedClicks.manager?.find(recordedProfile) else null
        cursor.next(recorded)?.let { return it }
        val shaped = clicker.nextDelay(clickPattern, cps.first, cps.last)

        var jittered = if (jitter) (shaped + RandomUtils.nextInt(-8, 9)) else shaped

        if (densitySpikes) {
            val (totalMs, _) = densitySpikeBank.sampleTotalAndPressedDelay()
            if (totalMs > 0) {
                jittered = totalMs.coerceAtLeast(1)
            }
        }

        val blocking = mc.thePlayer?.let { it.isUsingItem && canItemBlock() } == true
        val slowed = if (blocking) (jittered * RandomUtils.nextDouble(1.1, 1.4)).toInt() else jittered

        return slowed.coerceAtLeast(1)
    }
}
