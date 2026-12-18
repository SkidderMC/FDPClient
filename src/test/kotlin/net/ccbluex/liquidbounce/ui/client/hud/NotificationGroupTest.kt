package net.ccbluex.liquidbounce.ui.client.hud

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NotificationGroupTest {
    private val key = NotificationKey("Preferences", "Layout saved", "INFO")

    @Test
    fun `identical active notice renews expiry and displays a count`() {
        val first = NotificationGroup.start(key, now = 100, activeForMillis = 2_000)
        val repeated = assertNotNull(first.repeatIfActive(key.copy(), now = 1_900, activeForMillis = 2_000))

        assertEquals(1, first.count)
        assertEquals(2, repeated.count)
        assertEquals(3_900L, repeated.expiresAt)
        assertEquals(100L, repeated.enteredAt)
        assertEquals(1_900L, repeated.startedAt)
        assertEquals("Layout saved  \u00d72", repeated.withCount("Layout saved"))
    }

    @Test
    fun `case whitespace title message and severity are part of exact identity`() {
        val first = NotificationGroup.start(key, now = 100, activeForMillis = 2_000)
        val differentKeys = listOf(
            key.copy(title = "preferences"),
            key.copy(title = "Another title"),
            key.copy(message = "Layout saved "),
            key.copy(message = "Another message"),
            key.copy(severity = "WARNING"),
            key.copy(severity = "SUCCESS"),
            key.copy(severity = "ERROR")
        )

        for (different in differentKeys) {
            assertNull(first.repeatIfActive(different, now = 101, activeForMillis = 2_000))
        }
    }

    @Test
    fun `at the expiry boundary an identical notice starts a new group`() {
        val first = NotificationGroup.start(key, now = 100, activeForMillis = 500)

        assertNotNull(first.repeatIfActive(key, now = 599, activeForMillis = 500))
        assertNull(first.repeatIfActive(key, now = 600, activeForMillis = 500))
        assertNull(first.repeatIfActive(key, now = 601, activeForMillis = 500))

        val next = NotificationGroup.start(key, now = 600, activeForMillis = 500)
        assertEquals(1, next.count)
        assertEquals(1_100L, next.expiresAt)
        assertEquals("Layout saved", next.withCount("Layout saved"))
    }

    @Test
    fun `a shorter repeat cannot shorten time remaining`() {
        val first = NotificationGroup.start(key, now = 100, activeForMillis = 2_000)
        val repeated = assertNotNull(first.repeatIfActive(key, now = 110, activeForMillis = 10))

        assertEquals(2_100L, repeated.expiresAt)
        assertEquals(2, repeated.count)
    }

    @Test
    fun `counter saturates without overflowing`() {
        val full = NotificationGroup.start(key, now = 100, activeForMillis = 500).copy(count = Int.MAX_VALUE)
        val repeated = assertNotNull(full.repeatIfActive(key, now = 200, activeForMillis = 500))

        assertEquals(Int.MAX_VALUE, repeated.count)
        assertEquals(700L, repeated.expiresAt)
    }
}
