/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.config

import com.google.gson.JsonElement
import com.google.gson.JsonObject

/** Versioned migration entry point plus flat-to-nested compatibility for grouped values. */
object ConfigMigration {
    const val CURRENT_VERSION = 3

    fun migrate(root: JsonObject, fromVersion: Int): JsonObject {
        var version = fromVersion.coerceAtLeast(0)
        while (version < CURRENT_VERSION) {
            when (version) {
                0 -> migrateInitialSchema(root)
                1 -> migratePacketDebuggerFilter(root)
                2 -> migrateScaffoldServerFrame(root)
            }
            version++
        }
        root.addProperty("ConfigVersion", CURRENT_VERSION)
        return root
    }

    /**
     * Returns a normal nested value when available. For a newly grouped configurable, constructs
     * the nested object from matching legacy flat keys so old profiles retain every setting.
     */
    fun findValue(moduleJson: JsonObject, value: Value<*>): JsonElement? {
        val directHit = direct(moduleJson, value)
        if (value !is Configurable) return directHit

        // Prefer each child's stored value from the group object, but fill in any child that is
        // missing from it (e.g. one added after the profile was saved) from its legacy flat key,
        // so an already-nested profile still picks up newly grouped settings instead of losing them.
        val stored = directHit as? JsonObject
        val migrated = JsonObject()
        for (child in value.values) {
            val childElement = stored?.get(child.name) ?: findValue(moduleJson, child) ?: continue
            migrated.add(child.name, childElement)
        }
        return migrated.takeIf { it.entrySet().isNotEmpty() } ?: directHit
    }

    private fun direct(json: JsonObject, value: Value<*>): JsonElement? =
        json[value.name] ?: value.aliases.firstNotNullOfOrNull(json::get)

    private fun migratePacketDebuggerFilter(root: JsonObject) {
        val moduleJson = root["PacketDebugger"] as? JsonObject ?: return
        val filterJson = moduleJson["Filter"] as? JsonObject ?: return
        if (filterJson.has("Mode")) return

        val hasSelection = filterJson.entrySet().any { containsTrueBoolean(it.value) }
        filterJson.addProperty("Mode", if (hasSelection) "Selected" else "All")
    }

    private fun migrateScaffoldServerFrame(root: JsonObject) {
        val scaffold = root["Scaffold"] as? JsonObject ?: return
        val movement = scaffold["Movement"] as? JsonObject ?: scaffold
        val sprintMode = movement["SprintMode"] ?: scaffold["SprintMode"] ?: return
        if (!sprintMode.isJsonPrimitive || !sprintMode.asJsonPrimitive.isString ||
            !sprintMode.asString.equals("ServerFrame", ignoreCase = true)
        ) {
            return
        }

        if (!movement.has("AlignJumpImpulseToPacketYaw")) {
            val flatAlignment = scaffold["AlignJumpImpulseToPacketYaw"]
            if (flatAlignment != null) {
                movement.add("AlignJumpImpulseToPacketYaw", flatAlignment)
            } else {
                movement.addProperty("AlignJumpImpulseToPacketYaw", true)
            }
        }
        movement.addProperty("SprintMode", "Normal")
    }

    private fun containsTrueBoolean(element: JsonElement): Boolean = when {
        element.isJsonObject -> element.asJsonObject.entrySet().any { containsTrueBoolean(it.value) }
        element.isJsonPrimitive && element.asJsonPrimitive.isBoolean -> element.asBoolean
        else -> false
    }

    private fun migrateInitialSchema(root: JsonObject) {
        // Version zero is the existing unversioned schema. Structural value migration is resolved
        // lazily by findValue because module classes own the authoritative value tree.
    }
}
