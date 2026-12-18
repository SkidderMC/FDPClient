/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.hud

internal data class NotificationKey(val title: String, val message: String, val severity: String)

/** Immutable timing/count snapshot shared by notification producers and the render thread. */
internal data class NotificationGroup(
    val key: NotificationKey,
    val startedAt: Long,
    val expiresAt: Long,
    val count: Int = 1,
    val enteredAt: Long = startedAt
) {
    fun repeatIfActive(incoming: NotificationKey, now: Long, activeForMillis: Long): NotificationGroup? {
        if (key != incoming || now >= expiresAt) return null

        return copy(
            startedAt = now,
            expiresAt = maxOf(expiresAt, now + activeForMillis),
            count = if (count == Int.MAX_VALUE) count else count + 1
        )
    }

    fun withCount(text: String): String = if (count > 1) "$text  ×$count" else text

    companion object {
        fun start(key: NotificationKey, now: Long, activeForMillis: Long) =
            NotificationGroup(key, now, now + activeForMillis)
    }
}
