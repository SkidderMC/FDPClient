/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.minecraft.client.model.*
import net.minecraft.entity.EntityLivingBase
import net.minecraft.entity.player.EntityPlayer
import org.lwjgl.opengl.GL11.*
import java.awt.Color

/** Draw in the living model's coordinate system, preserving the actual pose of every limb. */
object SkeletonESP : Module("SkeletonESP", Category.VISUAL, Category.SubCategory.RENDER_OVERLAY, gameDetecting = false) {
    private val playersOnly by boolean("PlayersOnly", true).describe("Restrict the pose overlay to players.")
    private val width by float("LineWidth", 1.5f, 1f..4f).describe("Width of each drawn joint.")
    private val tint by color("BoneColor", Color(153, 245, 233, 220)).describe("Skeleton line color.")

    fun draw(entity: EntityLivingBase, model: ModelBase) {
        if (!handleEvents() || entity.isInvisible) return
        if (model.isChild || entity === mc.thePlayer) return
        if (playersOnly && entity !is EntityPlayer) return
        if (model !is ModelBiped && model !is ModelVillager && model !is ModelIronGolem) return
        glPushAttrib(GL_ENABLE_BIT or GL_COLOR_BUFFER_BIT or GL_CURRENT_BIT or GL_LINE_BIT or GL_DEPTH_BUFFER_BIT)
        try {
            glDisable(GL_TEXTURE_2D)
            glDisable(GL_LIGHTING)
            glDisable(GL_DEPTH_TEST)
            glDepthMask(false)
            glEnable(GL_BLEND)
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
            glLineWidth(width)
            glColor4f(tint.red / 255f, tint.green / 255f, tint.blue / 255f, tint.alpha / 255f)
            drawPose(model)
        } finally {
            glPopAttrib()
        }
    }

    private fun drawPose(model: ModelBase) {
        when (model) {
            is ModelBiped -> {
                val long = model is ModelEnderman
                limb(model.bipedHead, -7f)
                limb(model.bipedLeftArm, if (long) 28f else 10f)
                limb(model.bipedRightArm, if (long) 28f else 10f)
                limb(model.bipedLeftLeg, if (long) 30f else 12f)
                limb(model.bipedRightLeg, if (long) 30f else 12f)
                torso(model.bipedHead, model.bipedLeftArm, model.bipedRightArm, model.bipedLeftLeg, model.bipedRightLeg)
            }
            is ModelVillager -> {
                limb(model.villagerHead, -9f)
                limb(model.leftVillagerLeg, 12f)
                limb(model.rightVillagerLeg, 12f)
                limb(model.villagerArms, 7f)
                torso(model.villagerHead, model.villagerArms, model.villagerArms, model.leftVillagerLeg, model.rightVillagerLeg)
            }
            is ModelIronGolem -> {
                limb(model.ironGolemHead, -9f)
                limb(model.ironGolemLeftArm, 26f)
                limb(model.ironGolemRightArm, 26f)
                limb(model.ironGolemLeftLeg, 16f)
                limb(model.ironGolemRightLeg, 16f)
                torso(model.ironGolemHead, model.ironGolemLeftArm, model.ironGolemRightArm, model.ironGolemLeftLeg, model.ironGolemRightLeg)
            }
        }
    }

    private fun torso(head: ModelRenderer, a: ModelRenderer, b: ModelRenderer, c: ModelRenderer, d: ModelRenderer) {
        fun joint(part: ModelRenderer) = glVertex3f(part.rotationPointX / 16, part.rotationPointY / 16, part.rotationPointZ / 16)
        glBegin(GL_LINES)
        joint(a)
        joint(b)
        joint(c)
        joint(d)
        joint(head)
        glVertex3f((c.rotationPointX + d.rotationPointX) / 32, (c.rotationPointY + d.rotationPointY) / 32,
            (c.rotationPointZ + d.rotationPointZ) / 32)
        glEnd()
    }

    private fun limb(part: ModelRenderer, length: Float) {
        if (part.isHidden || !part.showModel) return
        glPushMatrix()
        try {
            part.postRender(1f / 16)
            glBegin(GL_LINES)
            glVertex3f(0f, 0f, 0f)
            glVertex3f(0f, length / 16, 0f)
            glEnd()
        } finally {
            glPopMatrix()
        }
    }
}
