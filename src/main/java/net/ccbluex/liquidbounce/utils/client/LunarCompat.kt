/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft.
 * https://github.com/SkidderMC/FDPClient/
 * Lunar compatibility by opZywl
 * Reference: https://lucas-lima.xyz
 */
package net.ccbluex.liquidbounce.utils.client

import net.ccbluex.liquidbounce.ui.client.gui.GuiMainMenu
import net.ccbluex.liquidbounce.ui.client.gui.multiplayer.GuiServerSelect
import net.minecraft.client.gui.GuiMultiplayer
import net.minecraft.client.gui.GuiScreen

object LunarCompat {

    @JvmStatic
    val isLunar: Boolean
        get() = java.lang.Boolean.getBoolean("fdpclient.lunar.early") || java.lang.Boolean.getBoolean("fdpclient.lunar.late")

    @JvmStatic
    fun mainMenu(): GuiScreen? = if (isLunar) null else GuiMainMenu()

    @JvmStatic
    fun serverList(): GuiScreen = if (isLunar) GuiMultiplayer(null) else GuiServerSelect(GuiMainMenu())
}
