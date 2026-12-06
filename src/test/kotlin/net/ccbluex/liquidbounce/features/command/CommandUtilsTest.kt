/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.command

import net.ccbluex.liquidbounce.features.command.CommandUtils.doubleArg
import net.ccbluex.liquidbounce.features.command.CommandUtils.intArg
import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.minecraft.client.Minecraft
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.client.gui.GuiScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import sun.misc.Unsafe

class CommandUtilsTest {

    @Test
    fun `integer argument accepts inclusive boundaries`() {
        val args = arrayOf("-5", "5")
        assertEquals(-5, args.intArg(0, -5, 5))
        assertEquals(5, args.intArg(1, -5, 5))
    }

    @Test
    fun `integer argument rejects missing invalid and overflowing values`() {
        assertNull(arrayOf("x").intArg(0))
        assertNull(arrayOf("2147483648").intArg(0))
        assertNull(emptyArray<String>().intArg(0))
    }

    @Test
    fun `double argument accepts finite values in range`() {
        assertEquals(1.25, arrayOf("1.25").doubleArg(0, 1.0, 2.0)!!, 0.0)
    }

    @Test
    fun `double argument rejects non finite values`() {
        assertNull(arrayOf("NaN").doubleArg(0))
        assertNull(arrayOf("Infinity").doubleArg(0))
        assertNull(arrayOf("-Infinity").doubleArg(0))
    }

    @Test
    fun `double argument rejects values outside range`() {
        assertNull(arrayOf("0.99").doubleArg(0, 1.0, 2.0))
        assertNull(arrayOf("2.01").doubleArg(0, 1.0, 2.0))
    }

    @Test
    fun `sendChat uses the chat screen send without adding the payload to history`() {
        val unsafe = unsafe()
        val minecraftField = Minecraft::class.java.getDeclaredField("theMinecraft")
        val minecraftBase = unsafe.staticFieldBase(minecraftField)
        val minecraftOffset = unsafe.staticFieldOffset(minecraftField)
        val mcField = MinecraftInstance::class.java.getDeclaredField("mc")
        val mcBase = unsafe.staticFieldBase(mcField)
        val mcOffset = unsafe.staticFieldOffset(mcField)
        val originalMinecraft = unsafe.getObject(minecraftBase, minecraftOffset)
        val originalMc = unsafe.getObject(mcBase, mcOffset)

        try {
            val player = unsafe.allocateInstance(CapturingPlayer::class.java) as CapturingPlayer
            val minecraft = unsafe.allocateInstance(Minecraft::class.java) as Minecraft
            minecraft.thePlayer = player

            val screen = unsafe.allocateInstance(CapturingScreen::class.java) as CapturingScreen
            screen.mc = minecraft
            minecraft.currentScreen = screen

            unsafe.putObject(minecraftBase, minecraftOffset, minecraft)
            unsafe.putObject(mcBase, mcOffset, minecraft)

            CommandUtils.sendChat(".l payload")

            assertEquals(".l payload", screen.message)
            assertFalse(screen.addToChat)
            assertNull(player.message)

            minecraft.currentScreen = null
            CommandUtils.sendChat("plain payload")

            assertEquals("plain payload", player.message)
            assertTrue(player.viaGuiScreen)
        } finally {
            unsafe.putObject(mcBase, mcOffset, originalMc)
            unsafe.putObject(minecraftBase, minecraftOffset, originalMinecraft)
        }
    }

    private fun unsafe(): Unsafe =
        Unsafe::class.java.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null) as Unsafe

    private class CapturingScreen : GuiScreen() {
        var message: String? = null
        var addToChat = true

        override fun sendChatMessage(msg: String, addToChat: Boolean) {
            message = msg
            this.addToChat = addToChat
        }
    }

    private class CapturingPlayer : EntityPlayerSP(null, null, null, null) {
        var message: String? = null
        var viaGuiScreen = false

        override fun sendChatMessage(msg: String) {
            message = msg
            viaGuiScreen = Throwable().stackTrace.any {
                it.className == GuiScreen::class.java.name && it.methodName == "sendChatMessage"
            }
        }
    }
}
