/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import net.ccbluex.liquidbounce.event.BlockBBEvent
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.modeNames
import net.ccbluex.liquidbounce.features.module.modules.selectedMode
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.aac.AAC
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.aac.LAAC
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.grim.OldGrim
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.Intave1473
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.Intave1473b2
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.Intave1477
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.Intave2
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.Intave3
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.IntaveNew
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.intave.IntaveOld
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.polar.Polar
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.other.None
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.other.Rewi
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.other.Solid
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.grim.NewGrim
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.vulcan.Vulcan
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.verus.Verus
import net.ccbluex.liquidbounce.features.module.modules.movement.nowebmodes.matrix.Matrix

object NoWeb : Module("NoWeb", Category.MOVEMENT, Category.SubCategory.MOVEMENT_MAIN) {

    private val noWebModes = arrayOf(
        // Vanilla
        None,
        Solid,

        // AAC
        AAC, LAAC,

        // Intave
        IntaveOld,
        IntaveNew,
        Intave2,
        Intave3,
        Intave1473,
        Intave1473b2,
        Intave1477,

        // Polar
        Polar,

        // Grim
        OldGrim,
        NewGrim,

        // Vulcan
        Vulcan,

        // Verus
        Verus,

        // Matrix
        Matrix,

        // Other
        Rewi,
    )

    val mode by choices(
        "Mode", noWebModes.modeNames(), "None"
    )
        .describe("Anticheat-specific bypass used to ignore cobwebs.")

    val intave1473StopOnHit by boolean("Intave1473-StopOnHit", false) { mode == "Intave1473" }
        .describe("Stop boosting in Intave1473 while taking damage.")
    val intave1473b2StopOnHit by boolean("Intave1473b2-StopOnHit", false) { mode == "Intave1473b2" }
        .describe("Stop boosting in Intave1473b2 while taking damage.")
    val intave1477StopOnHit by boolean("Intave1477-StopOnHit", false) { mode == "Intave1477" }
        .describe("Stop boosting in Intave1477 while taking damage.")
    val intave3FullSpeed by boolean("Intave3-FullSpeed", true) { mode == "Intave3" }
        .describe("Keep full horizontal motion while sneaking in Intave3.")

    val onUpdate = handler<UpdateEvent> {
        modeModule.onUpdate()
    }

    val onBlockBB = handler<BlockBBEvent> { event ->
        if (modeModule === Solid) {
            Solid.onBB(event)
        }
    }

    override val tag
        get() = mode

    private val modeModule
        get() = noWebModes.selectedMode(mode)
}
