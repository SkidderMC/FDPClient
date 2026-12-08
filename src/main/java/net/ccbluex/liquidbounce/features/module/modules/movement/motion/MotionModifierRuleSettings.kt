/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
@file:Suppress("CyclomaticComplexMethod")

package net.ccbluex.liquidbounce.features.module.modules.movement.motion

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.config.Value
import net.ccbluex.liquidbounce.utils.movement.SelfDamageHelper

class MotionModifierRuleSettings internal constructor(
    @Suppress("UnusedPrivateProperty") owner: Configurable,
    private val prefix: String,
    parent: Configurable,
    private val profile: Profile,
    private val enableSpeedInAir: Boolean = false,
    private val lifecycleDefaultEdit: Boolean = false,
) {

    enum class Profile {
        SELF_DAMAGE_START,
        TICK_COUNTER,
        MOTION_Y_AXIS,
        TICK_RULE,
        LIFECYCLE,
    }

    var selfDamageMode: Value<String>? = null
    var onlyOnGround: Value<Boolean>? = null
    var blockMovementInput: Value<Boolean>? = null
    var setPositionYAdd: Value<Float>? = null
    var motion: Value<Float>? = null
    var loops: Value<Int>? = null
    var yAddInLoopFirst: Value<Float>? = null
    var secondPacket: Value<Boolean>? = null
    var yAddInLoopSecond: Value<Float>? = null
    var finishPacket: Value<Boolean>? = null
    var yAddFinish: Value<Float>? = null

    var resetTicksAt: Value<ClosedFloatingPointRange<Float>>? = null
    var resetAtOppositeState: Value<Boolean>? = null

    var editTick: Value<Boolean>? = null
    var notWhileKB: Value<Boolean>? = null
    var onlyInWater: Value<Boolean>? = null
    var onlyInWeb: Value<Boolean>? = null
    var onlyAtLadder: Value<Boolean>? = null
    var jump: Value<Boolean>? = null
    var spoofGround: Value<Boolean>? = null
    var editStaticY: Value<Boolean>? = null
    var staticY: Value<ClosedFloatingPointRange<Float>>? = null
    var editStaticXZ: Value<Boolean>? = null
    var staticXZ: Value<ClosedFloatingPointRange<Float>>? = null
    var editAddY: Value<Boolean>? = null
    var addY: Value<ClosedFloatingPointRange<Float>>? = null
    var editAddXZ: Value<Boolean>? = null
    var addXZ: Value<ClosedFloatingPointRange<Float>>? = null
    var editMultiplyY: Value<Boolean>? = null
    var multiplyY: Value<ClosedFloatingPointRange<Float>>? = null
    var editMultiplyXZ: Value<Boolean>? = null
    var multiplyXZ: Value<ClosedFloatingPointRange<Float>>? = null
    var editSpeedInAir: Value<Boolean>? = null
    var speedInAir: Value<ClosedFloatingPointRange<Float>>? = null
    var editTimerSpeed: Value<Boolean>? = null
    var timerSpeed: Value<ClosedFloatingPointRange<Float>>? = null
    var strafePercentage: Value<Float>? = null

    init {
        val group = Configurable(prefix.trimEnd('_'))
        parent.addValue(group)

        when (profile) {
            Profile.SELF_DAMAGE_START -> registerSelfDamageStart(group)
            Profile.TICK_COUNTER -> registerTickCounter(group)
            Profile.MOTION_Y_AXIS -> registerMotionYAxis(group)
            Profile.TICK_RULE -> registerTickRule(group)
            Profile.LIFECYCLE -> registerLifecycle(group)
        }
    }

    private fun registerSelfDamageStart(group: Configurable) {
        selfDamageMode = group.choices(
            "${prefix}SelfDamageMode", SelfDamageHelper.selfDamageModes, "None"
        )
        onlyOnGround = group.boolean("${prefix}OnlyOnGround", false) {
            val mode = selfDamageMode!!.get()
            mode != "3Jump" && mode != "None"
        }
        blockMovementInput = group.boolean("${prefix}BlockMovementInput", true) {
            selfDamageMode!!.get() == "3Jump"
        }
        setPositionYAdd = group.float("${prefix}YAdd", 3.1f, -4f..4f) {
            selfDamageMode!!.get() == "SetPosition"
        }
        motion = group.float("${prefix}Motion", 5f, 0f..10f) { selfDamageMode!!.get() == "Motion" }
        loops = group.int("${prefix}Loops", 51, 1..100) { selfDamageMode!!.get() == "Custom" }
        yAddInLoopFirst = group.float("${prefix}YAddInLoopFirst", 0.02f, 0f..1f) { selfDamageMode!!.get() == "Custom" }
        secondPacket = group.boolean("${prefix}SecondPacket", true) { selfDamageMode!!.get() == "Custom" }
        yAddInLoopSecond = group.float("${prefix}YAddInLoopSecond", 0.02f, 0f..1f) {
            selfDamageMode!!.get() == "Custom" && secondPacket!!.get()
        }
        finishPacket = group.boolean("${prefix}FinishPacket", true) { selfDamageMode!!.get() == "Custom" }
        yAddFinish = group.float("${prefix}YAddFinish", 0f, 0f..1f) {
            selfDamageMode!!.get() == "Custom" && finishPacket!!.get()
        }
    }

    private fun registerTickCounter(group: Configurable) {
        resetTicksAt = group.floatRange("${prefix}ResetTicksAt", 0f..59f, 0f..59f)
        resetAtOppositeState = group.boolean("${prefix}ResetAtOppositeState", true)
    }

    private fun registerMotionYAxis(group: Configurable) {
        registerTickRule(group, includeSelfDamage = false, withSpeedInAir = enableSpeedInAir)
    }

    private fun registerLifecycle(group: Configurable) {
        registerTickRule(group, includeSelfDamage = true, withSpeedInAir = true, defaultEditTick = lifecycleDefaultEdit)
    }

    private fun registerTickRule(
        group: Configurable,
        includeSelfDamage: Boolean = true,
        withSpeedInAir: Boolean = false,
        defaultEditTick: Boolean = false,
    ) {
        editTick = group.boolean("${prefix}EditTick", defaultEditTick)
        notWhileKB = group.boolean("${prefix}NotWhileKB", false) { editTick!!.get() }
        onlyInWater = group.boolean("${prefix}OnlyInWater", false) { editTick!!.get() }
        onlyInWeb = group.boolean("${prefix}OnlyInWeb", false) { editTick!!.get() }
        onlyAtLadder = group.boolean("${prefix}OnlyAtLadder", false) { editTick!!.get() }
        jump = group.boolean("${prefix}Jump", false) { editTick!!.get() }
        spoofGround = group.boolean("${prefix}SpoofGround", false) { editTick!!.get() }
        editStaticY = group.boolean("${prefix}EditStaticY", false) { editTick!!.get() }
        staticY = group.floatRange("${prefix}StaticY", 0.42f..0.42f, 0f..1f) { editTick!!.get() && editStaticY!!.get() }
        editStaticXZ = group.boolean("${prefix}EditStaticXZ", false) { editTick!!.get() }
        staticXZ = group.floatRange("${prefix}StaticXZ", 0.2f..0.2f, 0f..1f) { editTick!!.get() && editStaticXZ!!.get() }
        editAddY = group.boolean("${prefix}EditAddY", false) { editTick!!.get() }
        addY = group.floatRange("${prefix}AddY", 0.02f..0.02f, -1f..1f) { editTick!!.get() && editAddY!!.get() }
        editAddXZ = group.boolean("${prefix}EditAddXZ", false) { editTick!!.get() }
        addXZ = group.floatRange("${prefix}AddXZ", 0.02f..0.02f, -1f..1f) { editTick!!.get() && editAddXZ!!.get() }
        editMultiplyY = group.boolean("${prefix}EditMultiplyY", false) { editTick!!.get() }
        multiplyY = group.floatRange("${prefix}MultiplyY", 1.1f..1.1f, 0f..2f) { editTick!!.get() && editMultiplyY!!.get() }
        editMultiplyXZ = group.boolean("${prefix}EditMultiplyXZ", false) { editTick!!.get() }
        multiplyXZ = group.floatRange("${prefix}MultiplyXZ", 1.1f..1.1f, 0f..2f) { editTick!!.get() && editMultiplyXZ!!.get() }
        if (withSpeedInAir) {
            editSpeedInAir = group.boolean("${prefix}EditSpeedInAir", false) { editTick!!.get() }
            speedInAir = group.floatRange("${prefix}SpeedInAir", 0.02f..0.02f, 0f..1f) { editTick!!.get() && editSpeedInAir!!.get() }
        }
        editTimerSpeed = group.boolean("${prefix}EditTimerSpeed", false) { editTick!!.get() }
        timerSpeed = group.floatRange("${prefix}TimerSpeed", 1f..1f, 0.1f..4f) { editTick!!.get() && editTimerSpeed!!.get() }
        strafePercentage = group.float("${prefix}StrafePercentage", 0f, 0f..100f) { editTick!!.get() }
        if (includeSelfDamage) {
            selfDamageMode = group.choices(
                "${prefix}SelfDamageMode",
                SelfDamageHelper.selfDamageModes.filter { it != "3Jump" }.toTypedArray(),
                "None",
            ) { editTick!!.get() }
            setPositionYAdd = group.float("${prefix}YAdd", 3.1f, -4f..4f) {
                editTick!!.get() && selfDamageMode!!.get() == "SetPosition"
            }
            motion = group.float("${prefix}Motion", 5f, 0f..10f) {
                editTick!!.get() && selfDamageMode!!.get() == "Motion"
            }
            loops = group.int("${prefix}Loops", 51, 1..100) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom"
            }
            yAddInLoopFirst = group.float("${prefix}YAddInLoopFirst", 0.02f, 0f..1f) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom"
            }
            secondPacket = group.boolean("${prefix}SecondPacket", true) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom"
            }
            yAddInLoopSecond = group.float("${prefix}YAddInLoopSecond", 0.02f, 0f..1f) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom" && secondPacket!!.get()
            }
            finishPacket = group.boolean("${prefix}FinishPacket", true) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom"
            }
            yAddFinish = group.float("${prefix}YAddFinish", 0f, 0f..1f) {
                editTick!!.get() && selfDamageMode!!.get() == "Custom" && finishPacket!!.get()
            }
        }
    }

    fun editTickEnabled(): Boolean = editTick?.get() == true

    fun selfDamageModeValue(): String = selfDamageMode?.get() ?: "None"
}
