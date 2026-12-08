/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.player

import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.block.BlockAir
import net.minecraft.client.gui.ScaledResolution
import net.minecraft.client.renderer.GlStateManager
import net.minecraft.init.Blocks
import net.minecraft.init.Items
import net.minecraft.item.Item
import net.minecraft.util.BlockPos
import net.minecraft.util.MovingObjectPosition
import java.awt.Color
import kotlin.math.abs

object MlgHelper : Module("MlgHelper", Category.PLAYER, Category.SubCategory.PLAYER_ASSIST) {

    private val minDistance by intRange("MinDistance", 10..100, 1..256)
        .describe("Horizontal and vertical distance window to evaluate MLG jumps.")
    private val textColor by color("Color", Color.WHITE)
    private val posX by float("PosX", 50f, 0f..100f)
    private val posY by float("PosY", 0f, 0f..100f)
    private val scale by float("Scale", 1f, 0.5f..4f)

    private val walkHeights = setOf(
        16, 19, 22, 24, 27, 29, 34, 36, 38, 40, 42, 49, 51, 53, 55, 58, 60, 62, 65, 67, 69, 72,
        74, 77, 79, 82, 85, 87, 90, 93, 95, 98, 101, 104, 106, 109, 112, 115, 118, 119, 121, 127,
        130, 133, 135, 136,
    )
    private val jumpHeights = setOf(
        17, 18, 20, 23, 28, 30, 31, 35, 37, 39, 41, 43, 45, 50, 52, 54, 56, 59, 61, 63, 66, 68,
        71, 73, 76, 78, 81, 83, 86, 89, 91, 94, 97, 100, 103, 105, 107, 108, 111, 114, 117, 122,
        125, 128,
    )
    private val bothHeights = setOf(10, 11, 13, 14, 15, 22, 26, 33, 47)

    val onRender2D = handler<Render2DEvent> { _ ->
        if (mc.thePlayer == null || mc.theWorld == null) return@handler
        val outcome = evaluate() ?: return@handler

        val sr = ScaledResolution(mc)
        val text = outcome.label
        GlStateManager.pushMatrix()
        GlStateManager.scale(scale, scale, 1f)
        val drawX = (sr.scaledWidth / scale * posX / 100f - mc.fontRendererObj.getStringWidth(text) / 2f).toInt()
        val drawY = (sr.scaledHeight / scale * posY / 100f).toInt()
        mc.fontRendererObj.drawString(text, drawX, drawY, textColor.rgb)
        GlStateManager.popMatrix()
    }

    private fun evaluate(): JumpOutcome? {
        val player = mc.thePlayer ?: return null
        if (player.prevPosY != player.posY) return null
        if (!holdingMlgItem()) return null

        val hit = player.rayTrace(256.0, mc.timer.renderPartialTicks) ?: return null
        val range = minDistance
        if (!isWithinHorizontalRange(hit, range.last)) return null
        if (worldIsAirAbove(hit.blockPos)) return null

        val fallHeight = player.position.getY() - hit.blockPos.y - 1
        if (fallHeight <= range.first) return null
        return classify(fallHeight)
    }

    private fun holdingMlgItem(): Boolean {
        val stack = mc.thePlayer?.heldItem ?: return false
        val ladder = Item.getItemFromBlock(Blocks.ladder)
        return stack.item == Items.water_bucket || stack.item == ladder
    }

    private fun isWithinHorizontalRange(hit: MovingObjectPosition, max: Int): Boolean {
        val playerPos = mc.thePlayer?.position ?: return false
        val dx = abs(hit.blockPos.x - playerPos.x)
        val dz = abs(hit.blockPos.z - playerPos.z)
        return dx <= max && dz <= max
    }

    private fun worldIsAirAbove(pos: BlockPos): Boolean {
        val state = mc.theWorld?.getBlockState(pos.up()) ?: return false
        return state.block is BlockAir
    }

    private fun classify(height: Int): JumpOutcome = when {
        walkHeights.contains(height) -> JumpOutcome.WALK
        jumpHeights.contains(height) -> JumpOutcome.JUMP
        bothHeights.contains(height) -> JumpOutcome.BOTH
        else -> JumpOutcome.IMPOSSIBLE
    }

    private enum class JumpOutcome(val label: String) {
        IMPOSSIBLE("Impossible"),
        WALK("Walk"),
        JUMP("Jump"),
        BOTH("Both"),
    }
}