/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.other

import net.ccbluex.liquidbounce.config.Configurable
import net.ccbluex.liquidbounce.event.GameTickEvent
import net.ccbluex.liquidbounce.event.PacketEvent
import net.ccbluex.liquidbounce.event.WorldEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.network.play.server.S08PacketPlayerPosLook
import net.minecraft.network.play.server.S19PacketEntityStatus
import kotlin.random.Random

/**
 * Client-side gameplay fixes and mixin-facing toggles for delay / terrain quirks.
 */
object GameFixes : Module("GameFixes", Category.OTHER, Category.SubCategory.MISCELLANEOUS, gameDetecting = false) {

    private val mouseDelayFix by boolean("MouseDelayFix", true)
        .describe("Clear the left-click cooldown each tick.")

    val hitDelayFixMode by choices(
        "HitDelayFixMode",
        arrayOf("None", "Default", "WithoutDoubleClick", "OnlyAtTarget", "OnlyAtTargetLite"),
        "Default",
    ).describe("How left-click hit delay is adjusted for combat.")

    private val hitDelayChance by int("HitDelayChance", 100, 0..100) { hitDelayFixMode == "OnlyAtTarget" }
        .describe("Chance to apply the OnlyAtTarget hit-delay fix.")

    val alwaysFixUrgentHits by boolean("AlwaysFixUrgentHits", true) { hitDelayFixMode == "OnlyAtTarget" }
        .describe("Always clear delay on urgent target hits.")

    val placeWhileBreak by boolean("PlaceWhileBreak", true)
        .describe("Allow placing while still breaking a block.")

    private val memoryFix by boolean("MemoryFix", false)
        .describe("Run a garbage collection when heap usage is high on world load.")

    private val noReducedDebugInformation by boolean("NoReducedDebugInformation", true)
        .describe("Block server packets that force reduced debug info.")

    val intave by boolean("Intave", false)
        .describe("Enable Intave-oriented client fix hooks.")

    val intaveBlocking by boolean("IntaveBlocking", false)
        .describe("Apply Intave blocking fixes shortly after teleports.")

    private val combatGroup = Configurable("Combat")
    private val miscGroup = Configurable("Misc")

    val lastTeleportTimer = MSTimer()

    init {
        moveValues(combatGroup, "MouseDelayFix", "HitDelayFixMode", "HitDelayChance", "AlwaysFixUrgentHits", "PlaceWhileBreak")
        moveValues(miscGroup, "MemoryFix", "NoReducedDebugInformation", "Intave", "IntaveBlocking")
        addValues(listOf(combatGroup, miscGroup))
        lastTeleportTimer.reset()
    }

    val onTick = handler<GameTickEvent> {
        if (mouseDelayFix) {
            mc.leftClickCounter = 0
        }
    }

    val onPacket = handler<PacketEvent> { event ->
        val packet = event.packet

        if (packet is S08PacketPlayerPosLook) {
            lastTeleportTimer.reset()
        }

        if (!noReducedDebugInformation) return@handler
        val player = mc.thePlayer ?: return@handler
        if (packet is S19PacketEntityStatus && packet.entityId == player.entityId) {
            when (packet.opCode.toInt()) {
                22, 23 -> event.cancelEvent()
            }
        }
    }

    val onWorld = handler<WorldEvent> {
        if (!memoryFix) return@handler
        val runtime = Runtime.getRuntime()
        val usedPercent = (runtime.totalMemory() - runtime.freeMemory()) * 100L / runtime.maxMemory()
        if (usedPercent > 50L) {
            System.gc()
        }
    }

    fun isIntaveFixEnabled() = handleEvents() && intave

    fun isMouseDelayFixEnabled() = handleEvents() && mouseDelayFix

    fun isPlaceWhileBreakEnabled() = handleEvents() && placeWhileBreak

    fun isNoReducedDebugInfoEnabled() = handleEvents() && noReducedDebugInformation

    fun shouldApplyIntaveBlockingFix(): Boolean {
        if (!handleEvents() || !intaveBlocking) return false
        return !lastTeleportTimer.hasTimePassed(500)
    }

    fun shouldApplyHitDelayFix(urgent: Boolean): Boolean {
        if (!handleEvents() || hitDelayFixMode == "None") return false
        if (hitDelayFixMode != "OnlyAtTarget") return true
        if (urgent && alwaysFixUrgentHits) return true
        if (hitDelayChance >= 100) return true
        return Random.nextDouble() * 100.0 < hitDelayChance
    }
}
