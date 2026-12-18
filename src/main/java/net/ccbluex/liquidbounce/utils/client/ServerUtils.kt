/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.client

import kotlinx.coroutines.launch
import net.ccbluex.liquidbounce.utils.kotlin.SharedScopes
import net.ccbluex.liquidbounce.utils.timing.MSTimer
import net.minecraft.client.gui.GuiMultiplayer
import net.minecraft.client.multiplayer.GuiConnecting
import net.minecraft.client.multiplayer.ServerAddress
import net.minecraft.client.multiplayer.ServerData
import net.minecraft.client.network.NetHandlerLoginClient
import net.minecraft.network.EnumConnectionState
import net.minecraft.network.NetworkManager
import net.minecraft.network.handshake.client.C00Handshake
import net.minecraft.network.login.client.C00PacketLoginStart
import net.minecraftforge.fml.relauncher.Side
import net.minecraftforge.fml.relauncher.SideOnly
import net.ccbluex.liquidbounce.ui.client.gui.multiplayer.ViaForgeBridge
import java.net.InetAddress

@SideOnly(Side.CLIENT)
object ServerUtils : MinecraftInstance {
    var serverData: ServerData? = null
    private val sessionTimer: MSTimer = MSTimer()

    @JvmOverloads
    fun connectToLastServer(noGLContext: Boolean = false) {
        val server = serverData ?: return

        if (noGLContext) {
            SharedScopes.IO.launch {
                // Code ported from GuiConnecting.connect
                // Used in AutoAccount's ReconnectDelay.
                // You cannot do this in the normal way because of required OpenGL context in current thread.
                // When you delay a call, it gets run in a new TimerThread.

                val serverAddress = ServerAddress.fromString(server.serverIP)
                mc.theWorld = null
                mc.setServerData(server)

                val inetAddress = InetAddress.getByName(serverAddress.ip)
                ViaForgeBridge.discover()?.track(inetAddress, server)
                val networkManager = NetworkManager.createNetworkManagerAndConnect(
                    inetAddress,
                    serverAddress.port,
                    mc.gameSettings.isUsingNativeTransport
                )
                networkManager.netHandler = NetHandlerLoginClient(networkManager, mc, LunarCompat.mainMenu())

                networkManager.sendPacket(
                    C00Handshake(47, serverAddress.ip, serverAddress.port, EnumConnectionState.LOGIN, true)
                )

                networkManager.sendPacket(
                    C00PacketLoginStart(mc.session.profile)
                )
            }
        } else mc.displayGuiScreen(GuiConnecting(LunarCompat.serverList(), mc, server))
    }

    /**
     * Hides sensitive information from LiquidProxy addresses.
     */
    fun hideSensitiveInformation(address: String): String {
        return if (address.contains(".liquidbounce.net")) {
            "<redacted>.liquidbounce.net"
        } else if (address.contains(".liquidproxy.net")) {
            "<redacted>.liquidproxy.net"
        } else {
            address.split(":")[0]
        }
    }

    val remoteIp: String
        get() {
            var serverIp = "Singleplayer"

            // This can throw NPE during LB startup, if an element has server ip in it
            if (mc.theWorld?.isRemote == true) {
                val serverData = mc.currentServerData
                if (serverData != null) serverIp = serverData.serverIP
            }

            return serverIp
        }

    fun formatSessionTime(): String {
        if (System.currentTimeMillis() - sessionTimer.time < 0L) sessionTimer.reset()

        val realTime =
            (System.currentTimeMillis() - sessionTimer.time).toInt() / 1000
        val hours = realTime / 3600
        val seconds = (realTime % 3600) % 60
        val minutes = (realTime % 3600) / 60

        return hours.toString() + "h " + minutes + "m " + seconds + "s"
    }
}