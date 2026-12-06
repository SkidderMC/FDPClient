/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.io

/**
 * Pure parsing and prompt decisions for update notifications.
 */
object UpdateStatus {

    /** Canonical version string: trimmed, or null when absent/blank. */
    fun normalize(version: String?): String? = version?.trim()?.takeIf { it.isNotEmpty() }

    fun sameVersion(first: String?, second: String?): Boolean {
        val a = normalize(first) ?: return false
        val b = normalize(second) ?: return false
        return a.equals(b, ignoreCase = true)
    }

    /**
     * Latest version from the raw status payload
     * (`clientId///secret///appId///?///discord///version`).
     * Returns null when the payload is incomplete or the version field is blank.
     */
    fun parseLatestVersion(rawStatus: String?): String? {
        val fields = rawStatus?.split("///") ?: return null
        if (fields.size < 6) return null
        return normalize(fields[5])
    }

    /** True when [latestVersion] is known, differs from the running client and was not ignored. */
    fun isUpdateAvailable(
        latestVersion: String?,
        currentVersion: String?,
        ignoredVersion: String?,
        notificationsEnabled: Boolean
    ): Boolean {
        if (!notificationsEnabled) return false
        val latest = normalize(latestVersion) ?: return false
        if (sameVersion(latest, currentVersion)) return false
        if (sameVersion(latest, ignoredVersion)) return false
        return true
    }

    /** Status-specific prompt decision; an unsuccessful status check never prompts. */
    fun shouldPrompt(
        notificationsEnabled: Boolean,
        statusChecked: Boolean,
        latestVersion: String?,
        currentVersion: String?,
        ignoredVersion: String?
    ): Boolean {
        return statusChecked && isUpdateAvailable(latestVersion, currentVersion, ignoredVersion, notificationsEnabled)
    }
}
