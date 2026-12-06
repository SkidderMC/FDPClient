/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.io

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateStatusTest {

    private val current = "b18"

    @Test
    fun `status version tolerates trailing line endings`() {
        assertEquals("b18", UpdateStatus.parseLatestVersion("id///secret///app///0///discord///b18\n"))
        assertEquals("b18", UpdateStatus.parseLatestVersion("id///secret///app///0///discord///b18\r\n"))
    }

    @Test
    fun `incomplete status payloads fail safely`() {
        assertNull(UpdateStatus.parseLatestVersion(null))
        assertNull(UpdateStatus.parseLatestVersion("b18\n"))
        assertNull(UpdateStatus.parseLatestVersion("id///secret///app///0///discord"))
        assertNull(UpdateStatus.parseLatestVersion("id///secret///app///0///discord///   \n"))
    }

    @Test
    fun `version comparison ignores case and surrounding whitespace`() {
        assertTrue(UpdateStatus.sameVersion(" b18\r\n", "B18"))
        assertFalse(UpdateStatus.sameVersion("b19", current))
        assertFalse(UpdateStatus.sameVersion(null, null))
    }

    @Test
    fun `ignored version suppresses the prompt`() {
        assertFalse(UpdateStatus.shouldPrompt(true, true, "b19", current, "B19\n"))
    }

    @Test
    fun `a different version prompts again`() {
        assertTrue(UpdateStatus.shouldPrompt(true, true, "b19", current, "b17"))
    }

    @Test
    fun `disabled notifications suppress the prompt`() {
        assertFalse(UpdateStatus.shouldPrompt(false, true, "b19", current, ""))
    }

    @Test
    fun `missing status or matching version never prompts`() {
        assertFalse(UpdateStatus.shouldPrompt(true, false, "b19", current, ""))
        assertFalse(UpdateStatus.shouldPrompt(true, true, "", current, ""))
        assertFalse(UpdateStatus.shouldPrompt(true, true, "b18\n", current, ""))
    }
}
