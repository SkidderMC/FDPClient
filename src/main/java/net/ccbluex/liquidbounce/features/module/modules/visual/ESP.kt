/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.event.Render2DEvent
import net.ccbluex.liquidbounce.event.Render3DEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.features.module.modules.client.AntiBot.isBot
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.colorFromDisplayName
import net.ccbluex.liquidbounce.utils.attack.EntityUtils.isSelected
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.client.EntityLookup
import net.ccbluex.liquidbounce.utils.extensions.*
import net.ccbluex.liquidbounce.utils.render.ColorSettingsInteger
import net.ccbluex.liquidbounce.utils.render.ColorUtils
import net.ccbluex.liquidbounce.utils.render.RenderUtils.draw2D
import net.ccbluex.liquidbounce.utils.render.RenderUtils.drawEntityBox
import net.ccbluex.liquidbounce.utils.render.WorldToScreen
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils.isEntityHeightVisible
import net.minecraft.client.renderer.GlStateManager.enableTexture2D
import net.minecraft.entity.Entity
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.opengl.GL11.*
import java.awt.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

object ESP : Module("ESP", Category.VISUAL, Category.SubCategory.RENDER_OVERLAY) {

    /**
     * Single source of truth for the configured mode names and for the render pass that draws
     * each mode. The world pass runs from [onRender3D], the glow pass from [onRender2D], and the
     * remaining modes are applied by the living-entity renderer.
     */
    enum class EspMode(val option: String) {
        BOX("Box"),
        OTHER_BOX("OtherBox"),
        WIREFRAME("WireFrame"),
        TWO_D("2D"),
        REAL_2D("Real2D"),
        GAUSSIAN("Gaussian"),
        OUTLINE("Outline"),
        GLOW("Glow");

        val isWorldPass: Boolean
            get() = when (this) {
                BOX, OTHER_BOX, TWO_D, REAL_2D -> true
                WIREFRAME, OUTLINE, GAUSSIAN, GLOW -> false
            }

        val isScreenPass: Boolean
            get() = this == GLOW

        companion object {
            fun from(option: String): EspMode =
                EspMode.entries.firstOrNull { it.option == option } ?: BOX
        }
    }

    private val projectedPoint = FloatArray(3)

    val mode by choices(
        "Mode",
        EspMode.entries.map { it.option }.toTypedArray(),
        EspMode.BOX.option
    )
        .describe("Rendering style for highlighted entities.")

    val modeKind: EspMode
        get() = EspMode.from(mode)

    val outlineWidth by float("Outline-Width", 3f, 0.5f..5f) { modeKind == EspMode.OUTLINE }
        .describe("Line width of the outline mode.")

    val wireframeWidth by float("WireFrame-Width", 2f, 0.5f..5f) { modeKind == EspMode.WIREFRAME }
        .describe("Line width of the wireframe mode.")

    private val glowSettings = GlowRenderSettings(isSupported = { modeKind.isScreenPass }).also { addValues(it.values) }

    private val espColor = ColorSettingsInteger(this, "ESPColor").with(255, 255, 255)

    private val friendColor by color("Friend Color", Color.BLUE)
        .describe("Color used for friends.")
    private val invisibleColor by color("Invisible Color", Color(255, 255, 255))
        .describe("Color used for invisible entities.")
    private val colorMode by choices("ColorMode", arrayOf("Static", "Health", "Distance"), "Static")
        .describe("How the entity color is chosen when no friend/team override applies.")

    private val renderFilters = RenderFilterSettings(50, 1..200).also { addValues(it.values) }

    private val colorTeam by boolean("TeamColor", false)
        .describe("Color entities by their team color.")
    private val bot by boolean("Bots", true)
        .describe("Also render detected bots.")

    var renderNameTags = true

    private val entities by EntityLookup<EntityLivingBase>().filter { shouldRender(it) }

    val onRender3D = handler<Render3DEvent> {
        if (entities.isEmpty())
            return@handler

        val renderMode = modeKind
        if (!renderMode.isWorldPass)
            return@handler

        val projection = WorldToScreen.capture()
        val real2d = renderMode == EspMode.REAL_2D

        if (real2d) {
            glPushAttrib(GL_ENABLE_BIT)
            glEnable(GL_BLEND)
            glDisable(GL_TEXTURE_2D)
            glDisable(GL_DEPTH_TEST)
            glMatrixMode(GL_PROJECTION)
            glPushMatrix()
            glLoadIdentity()
            glOrtho(0.0, mc.displayWidth.toDouble(), mc.displayHeight.toDouble(), 0.0, -1.0, 1.0)
            glMatrixMode(GL_MODELVIEW)
            glPushMatrix()
            glLoadIdentity()
            glDisable(GL_DEPTH_TEST)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            enableTexture2D()
            glDepthMask(true)
            glLineWidth(1f)
        }

        for (entity in entities) {
            val color = getColor(entity)

            val pos = entity.interpolatedPosition(entity.lastTickPos) - mc.renderManager.renderPos

            when (renderMode) {
                EspMode.BOX, EspMode.OTHER_BOX -> drawEntityBox(entity, color, renderMode != EspMode.OTHER_BOX)

                EspMode.TWO_D -> {
                    draw2D(entity, pos.xCoord, pos.yCoord, pos.zCoord, color.rgb, Color.BLACK.rgb)
                }

                EspMode.REAL_2D -> {
                    val bb = entity.hitBox.offset(-entity.currPos + pos)
                    var minX = Float.MAX_VALUE
                    var minY = Float.MAX_VALUE
                    var maxX = -1f
                    var maxY = -1f
                    for (corner in 0 until 8) {
                        val x = if (corner and 1 == 0) bb.minX else bb.maxX
                        val y = if (corner and 2 == 0) bb.minY else bb.maxY
                        val z = if (corner and 4 == 0) bb.minZ else bb.maxZ
                        if (!projection.project(x.toFloat(), y.toFloat(), z.toFloat(), projectedPoint)) continue
                        minX = min(projectedPoint[0], minX)
                        minY = min(projectedPoint[1], minY)
                        maxX = max(projectedPoint[0], maxX)
                        maxY = max(projectedPoint[1], maxY)
                    }
                    // Draw only when at least one corner projected (minX<=maxX rules out the all-failed
                    // sentinels) and the box actually overlaps the screen rect [0,w] x [0,h].
                    val hasProjectedBounds = minX <= maxX && minY <= maxY
                    val overlapsHorizontally = maxX >= 0f && minX <= mc.displayWidth
                    val overlapsVertically = maxY >= 0f && minY <= mc.displayHeight
                    if (hasProjectedBounds && overlapsHorizontally && overlapsVertically) {
                        glColor4f(color.red / 255f, color.green / 255f, color.blue / 255f, 1f)
                        glBegin(GL_LINE_LOOP)
                        glVertex2f(minX, minY)
                        glVertex2f(minX, maxY)
                        glVertex2f(maxX, maxY)
                        glVertex2f(maxX, minY)
                        glEnd()
                    }
                }

                EspMode.WIREFRAME, EspMode.OUTLINE, EspMode.GAUSSIAN, EspMode.GLOW -> Unit
            }
        }

        if (real2d) {
            glColor4f(1f, 1f, 1f, 1f)
            glEnable(GL_DEPTH_TEST)
            glMatrixMode(GL_PROJECTION)
            glPopMatrix()
            glMatrixMode(GL_MODELVIEW)
            glPopMatrix()
            glPopAttrib()
        }
    }

    val onRender2D = handler<Render2DEvent> { event ->
        if (mc.theWorld == null || !modeKind.isScreenPass || entities.isEmpty())
            return@handler

        renderNameTags = false

        try {
            entities.groupBy(::getColor).forEach { (color, entities) ->
                renderGlow(event.partialTicks, color, glowSettings) {
                    for (entity in entities) {
                        mc.renderManager.renderEntitySimple(entity, event.partialTicks)
                    }
                }
            }
        } catch (ex: Exception) {
            LOGGER.error("An error occurred while rendering all entities for shader esp", ex)
        }

        renderNameTags = true
    }

    override val tag
        get() = mode

    fun getColor(entity: Entity? = null): Color {
        if (entity != null && entity is EntityLivingBase) {
            if (entity.hurtTime > 0)
                return Color.RED

            if (entity.isInvisible)
                return invisibleColor

            if (entity is EntityPlayer && entity.isClientFriend())
                return friendColor

            if (colorTeam) {
                entity.colorFromDisplayName()?.let {
                    return it
                }
            }

            when (colorMode) {
                "Health" -> return ColorUtils.getHealthColor(entity.health, entity.maxHealth)
                "Distance" -> {
                    val distance = mc.thePlayer?.getDistanceToEntity(entity) ?: 0f
                    return Color(Color.HSBtoRGB((distance / 40f).coerceIn(0f, 0.66f), 1f, 1f))
                }
            }
        }

        return espColor.color()
    }

    fun shouldRender(entity: EntityLivingBase): Boolean {
        val player = mc.thePlayer ?: return false

        return (renderFilters.withinDistance(player.getDistanceSqToEntity(entity))
                && (renderFilters.thruBlocks || isEntityHeightVisible(entity))
                && (!renderFilters.onLook || player.isLookingOn(entity, renderFilters.maxAngleDifference.toDouble()))
                && isSelected(entity, false)
                && (bot || !isBot(entity)))
    }

}
