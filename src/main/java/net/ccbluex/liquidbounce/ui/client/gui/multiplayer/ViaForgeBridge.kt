package net.ccbluex.liquidbounce.ui.client.gui.multiplayer

import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.minecraft.client.gui.GuiScreen
import net.minecraft.client.multiplayer.ServerData
import java.lang.reflect.Proxy
import java.net.InetAddress

/** ViaForge owns the Netty handlers, handshake and servers.dat extension. Keep it optional on Forge and Lunar. */
internal class ViaForgeBridge private constructor(private val manager: Any) {
    private val selector = Class.forName("de.florianmichael.viaforge.gui.GuiProtocolSelector")
    private val callback = Class.forName(selector.name + "\$FinishedCallback")
    private val server = Class.forName("de.florianmichael.viaforge.common.gui.ExtendedServerData")
    private val getVersion = server.getMethod("viaForge\$getVersion")
    private val setVersion = server.getMethod("viaForge\$setVersion", getVersion.returnType)
    private val trackVersion = Class.forName("de.florianmichael.viaforge.common.platform.VersionTracker")
        .getMethod("storeServerProtocolVersion", InetAddress::class.java, getVersion.returnType)
    private val target = manager.javaClass.getMethod("getTargetVersion")
    private val getName = getVersion.returnType.getMethod("getName")
    private val protocolId = getVersion.returnType.getMethod("getOriginalVersion")
    private val versionType = getVersion.returnType.getMethod("getVersionType")
    private val releaseType = versionType.invoke(manager.javaClass.getMethod("getNativeVersion").invoke(manager))
    private val globalSelector = selector.getConstructor(GuiScreen::class.java)
    private val serverSelector = selector.getConstructor(GuiScreen::class.java, Boolean::class.javaPrimitiveType, callback)

    init {
        check(server.isAssignableFrom(ServerData::class.java)) { "Missing ViaForge ServerData mixin" }
    }

    // Reading an entry must not call VersionTracker. It stores one value per IP and changes
    // ViaForge's global target until that channel closes, which races concurrent list pings.
    fun statusProtocol(data: ServerData): Int? {
        val version = read(data) ?: target.invoke(manager)
        if (versionType.invoke(version) != releaseType) return null
        return (protocolId.invoke(version) as Int).takeIf { it >= 4 }
    }

    // Older protocols and background reconnects still need ViaForge's translation pipeline.
    fun track(address: InetAddress, data: ServerData) {
        trackVersion.invoke(null, address, read(data) ?: target.invoke(manager))
    }

    fun globalName() = name(target.invoke(manager))
    fun name(version: Any?) = version?.let { getName.invoke(it) as String } ?: "Default"
    fun read(data: ServerData): Any? = getVersion.invoke(data)
    fun write(data: ServerData, version: Any?) {
        setVersion.invoke(data, version)
    }

    fun global(parent: GuiScreen) = globalSelector.newInstance(parent) as GuiScreen

    fun select(parent: GuiScreen, onSelect: (Any?) -> Unit): GuiScreen {
        val listener = Proxy.newProxyInstance(callback.classLoader, arrayOf(callback)) { proxy, method, args ->
            when (method.name) {
                "finished" -> { onSelect(args[0]); null }
                "toString" -> "FDP ViaForge protocol selector"
                "equals" -> proxy === args[0]
                "hashCode" -> System.identityHashCode(proxy)
                else -> error("Unsupported ViaForge callback: $method")
            }
        }
        return serverSelector.newInstance(parent, true, listener) as GuiScreen
    }

    companion object {
        fun discover(): ViaForgeBridge? = try {
            Class.forName("de.florianmichael.viaforge.common.ViaForgeCommon")
                .getMethod("getManager").invoke(null)?.let(::ViaForgeBridge)
        } catch (_: ClassNotFoundException) {
            null
        } catch (e: ReflectiveOperationException) {
            LOGGER.warn("Unsupported ViaForge API", e)
            null
        } catch (e: IllegalStateException) {
            LOGGER.warn("ViaForge is not active", e)
            null
        } catch (e: LinkageError) {
            LOGGER.warn("ViaForge dependencies are unavailable", e)
            null
        }
    }
}
