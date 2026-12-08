/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.combat

import net.ccbluex.liquidbounce.event.AttackEvent
import net.ccbluex.liquidbounce.event.GameLoopEvent
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.combat.utils.MurderWeaponSlotUtil
import net.ccbluex.liquidbounce.utils.client.PacketUtils.sendPacket
import net.minecraft.network.play.client.C09PacketHeldItemChange
import kotlin.math.abs

object SilentMurder : Module("SilentMurder", Category.COMBAT, Category.SubCategory.COMBAT_LEGIT, gameDetecting = false) {

    private val tickDelay by int("TickDelay", 10, 0..20)
        .describe("Minimum ticks between silent weapon switches.")
    private val timer by boolean("Timer", false)
        .describe("Hold the weapon for one tick before switching back.")
    private val bypassBalanceChecks by boolean("BypassBalanceChecks", true) { timer }
        .describe("Compensate timer balance after a boosted tick.")

    private var lastAttackTick = 0
    private var previousHotbarSlot = -1
    private var pendingBalanceSkip = false
    private var usedTimerBoost = false

    override fun onDisable() {
        previousHotbarSlot = -1
        pendingBalanceSkip = false
        usedTimerBoost = false
    }

    val onTick = handler<GameTickEvent> {
        val player = mc.thePlayer ?: return@handler
        if (previousHotbarSlot == -1 || !timer) {
            return@handler
        }

        sendPacket(C09PacketHeldItemChange(previousHotbarSlot))
        previousHotbarSlot = -1
        if (usedTimerBoost) {
            if (bypassBalanceChecks) {
                pendingBalanceSkip = true
            }
            usedTimerBoost = false
        }
    }

    val onAttack = handler<AttackEvent> {
        previousHotbarSlot = -1
        val player = mc.thePlayer ?: return@handler
        val weaponSlot = MurderWeaponSlotUtil.findMurderWeaponSlot()
        if (weaponSlot == -1) {
            return@handler
        }
        if (weaponSlot == player.inventory.currentItem) {
            return@handler
        }
        if (lastAttackTick > player.ticksExisted) {
            return@handler
        }
        if (abs(player.ticksExisted - lastAttackTick) <= tickDelay) {
            return@handler
        }

        lastAttackTick = player.ticksExisted
        previousHotbarSlot = player.inventory.currentItem
        sendPacket(C09PacketHeldItemChange(weaponSlot))
        if (timer) {
            mc.timer.timerSpeed = 2f
            usedTimerBoost = true
            return@handler
        }

        sendPacket(C09PacketHeldItemChange(previousHotbarSlot))
        previousHotbarSlot = -1
    }

    val onGameLoop = handler<GameLoopEvent> {
        if (usedTimerBoost && mc.timer.timerSpeed > 1f) {
            mc.timer.timerSpeed = 1f
        }
        if (!pendingBalanceSkip) {
            return@handler
        }
        pendingBalanceSkip = false
    }
}
