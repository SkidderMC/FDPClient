/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft.
 * https://github.com/SkidderMC/FDPClient/
 * Lunar compatibility by opZywl
 * Reference: https://lucas-lima.xyz
 */
package net.ccbluex.liquidbounce.injection.lunar;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL14;

import java.nio.IntBuffer;

public final class LunarGlState {
    private static final IntBuffer COLOR_MASK = BufferUtils.createIntBuffer(16);
    private static int attribBase = -1;
    private static int modelviewBase = -1;
    private static int projectionBase = -1;

    private LunarGlState() { }

    public static void repairFrame() {
        if (GL11.glGetInteger(GL11.GL_LIST_INDEX) != 0) GL11.glEndList();
        attribBase = trimAttribs(attribBase);
        int matrixMode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        modelviewBase = trimMatrices(GL11.GL_MODELVIEW, GL11.GL_MODELVIEW_STACK_DEPTH, modelviewBase);
        projectionBase = trimMatrices(GL11.GL_PROJECTION, GL11.GL_PROJECTION_STACK_DEPTH, projectionBase);
        GL11.glMatrixMode(matrixMode);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glDisable(GL11.GL_STENCIL_TEST);
        syncTextureCache();
        syncCapabilityCache();
        syncFunctionCache();
    }

    private static int trimAttribs(int base) {
        int depth = GL11.glGetInteger(GL11.GL_ATTRIB_STACK_DEPTH);
        if (base < 0) return depth;
        for (int level = depth; level > base; level--) GL11.glPopAttrib();
        return base;
    }

    private static int trimMatrices(int mode, int depthQuery, int base) {
        int depth = GL11.glGetInteger(depthQuery);
        if (base < 0) return depth;
        if (depth > base) {
            GL11.glMatrixMode(mode);
            for (int level = depth; level > base; level--) GL11.glPopMatrix();
        }
        return base;
    }

    private static void syncTextureCache() {
        GlStateManager.setActiveTexture(OpenGlHelper.lightmapTexUnit);
        GlStateManager.setActiveTexture(OpenGlHelper.defaultTexUnit);
        if (GL11.glIsEnabled(GL11.GL_TEXTURE_2D)) GlStateManager.enableTexture2D();
        else GlStateManager.disableTexture2D();
        GlStateManager.bindTexture(GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D));
    }

    private static void syncCapabilityCache() {
        if (GL11.glIsEnabled(GL11.GL_DEPTH_TEST)) GlStateManager.enableDepth();
        else GlStateManager.disableDepth();
        if (GL11.glIsEnabled(GL11.GL_BLEND)) GlStateManager.enableBlend();
        else GlStateManager.disableBlend();
        if (GL11.glIsEnabled(GL11.GL_ALPHA_TEST)) GlStateManager.enableAlpha();
        else GlStateManager.disableAlpha();
        if (GL11.glIsEnabled(GL11.GL_CULL_FACE)) GlStateManager.enableCull();
        else GlStateManager.disableCull();
        if (GL11.glIsEnabled(GL11.GL_LIGHTING)) GlStateManager.enableLighting();
        else GlStateManager.disableLighting();
        if (GL11.glIsEnabled(GL11.GL_FOG)) GlStateManager.enableFog();
        else GlStateManager.disableFog();
        if (GL11.glIsEnabled(GL11.GL_COLOR_MATERIAL)) GlStateManager.enableColorMaterial();
        else GlStateManager.disableColorMaterial();
        if (GL11.glIsEnabled(GL12.GL_RESCALE_NORMAL)) GlStateManager.enableRescaleNormal();
        else GlStateManager.disableRescaleNormal();
        if (GL11.glIsEnabled(GL11.GL_NORMALIZE)) GlStateManager.enableNormalize();
        else GlStateManager.disableNormalize();
        if (GL11.glIsEnabled(GL11.GL_POLYGON_OFFSET_FILL)) GlStateManager.enablePolygonOffset();
        else GlStateManager.disablePolygonOffset();
        if (GL11.glIsEnabled(GL11.GL_COLOR_LOGIC_OP)) GlStateManager.enableColorLogic();
        else GlStateManager.disableColorLogic();
    }

    private static void syncFunctionCache() {
        GlStateManager.depthMask(GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK));
        GlStateManager.depthFunc(GL11.glGetInteger(GL11.GL_DEPTH_FUNC));
        GlStateManager.alphaFunc(GL11.glGetInteger(GL11.GL_ALPHA_TEST_FUNC), GL11.glGetFloat(GL11.GL_ALPHA_TEST_REF));
        GlStateManager.tryBlendFuncSeparate(GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB), GL11.glGetInteger(GL14.GL_BLEND_DST_RGB),
            GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA), GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA));
        GlStateManager.shadeModel(GL11.glGetInteger(GL11.GL_SHADE_MODEL));
        GlStateManager.cullFace(GL11.glGetInteger(GL11.GL_CULL_FACE_MODE));
        COLOR_MASK.clear();
        GL11.glGetInteger(GL11.GL_COLOR_WRITEMASK, COLOR_MASK);
        GlStateManager.colorMask(COLOR_MASK.get(0) != 0, COLOR_MASK.get(1) != 0, COLOR_MASK.get(2) != 0, COLOR_MASK.get(3) != 0);
        GlStateManager.resetColor();
    }
}
