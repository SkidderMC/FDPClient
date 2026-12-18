package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import org.lwjgl.opengl.GL11

/** Draw help over a clipped panel without changing its clipping for subsequent content. */
internal inline fun drawTooltipOverlay(draw: () -> Unit) {
    val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
    val stencil = GL11.glIsEnabled(GL11.GL_STENCIL_TEST)
    if (scissor) GL11.glDisable(GL11.GL_SCISSOR_TEST)
    if (stencil) GL11.glDisable(GL11.GL_STENCIL_TEST)
    try {
        draw()
    } finally {
        if (stencil) GL11.glEnable(GL11.GL_STENCIL_TEST)
        if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST)
    }
}
