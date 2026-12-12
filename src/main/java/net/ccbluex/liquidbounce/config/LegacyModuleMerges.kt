/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.config

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import net.ccbluex.liquidbounce.file.gson.asBooleanOrNull
import net.ccbluex.liquidbounce.file.gson.asIntOrNull
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER

object LegacyModuleMerges {

    private class Merge(
        val legacy: String,
        val survivor: String,
        val mode: String,
        val flatten: Boolean,
        val shared: Map<String, String>,
    )

    private val merges = listOf(
        Merge("AimAssist", "Aimbot", "Assist", true, mapOf("Range" to "Range", "OnlyWhileClicking" to "OnClick")),
        Merge("MoreKB", "SuperKnockback", "Humanized", false, emptyMap()),
    )

    private val adopted = mutableSetOf<String>()
    private var migrated = false

    fun migrateModules(root: JsonObject) = merges.forEach { adoptEntry(root, it) }

    fun migrateValues(root: JsonObject) = merges.forEach { moveSettings(root, it) }

    fun completeStartup(lookup: (String) -> Configurable?): Boolean {
        for (merge in merges) {
            if (adopted.remove(merge.survivor)) {
                lookup(merge.survivor)?.findDeep("Mode")?.fromText(merge.mode)
            }
        }
        return migrated.also { migrated = false }
    }

    private fun adoptEntry(root: JsonObject, merge: Merge) {
        val legacy = root.remove(merge.legacy) as? JsonObject ?: return
        migrated = true
        if (!isInUse(legacy)) return
        val survivor = root[merge.survivor] as? JsonObject
        if (survivor != null && isInUse(survivor)) {
            LOGGER.warn("[Cfg] ${merge.legacy} now lives in ${merge.survivor}; kept the ${merge.survivor} state and bind")
            return
        }
        root.add(merge.survivor, legacy)
        adopted += merge.survivor
    }

    private fun moveSettings(root: JsonObject, merge: Merge) {
        val legacy = root.remove(merge.legacy) as? JsonObject ?: return
        migrated = true
        val survivor = root[merge.survivor] as? JsonObject ?: JsonObject().also { root.add(merge.survivor, it) }
        val settings = if (merge.flatten) JsonObject().also { collectLeaves(legacy, it) } else legacy
        if (adopted.remove(merge.survivor)) {
            putLeaf(survivor, "Mode", JsonPrimitive(merge.mode))
            for ((from, to) in merge.shared) {
                settings[from]?.let { putLeaf(survivor, to, it) }
            }
        }
        if (!survivor.has(merge.mode)) {
            survivor.add(merge.mode, settings)
        }
    }

    private fun isInUse(entry: JsonObject) =
        entry["State"]?.asBooleanOrNull() == true || (entry["KeyBind"]?.asIntOrNull() ?: 0) != 0

    private fun collectLeaves(source: JsonObject, target: JsonObject) {
        for ((key, element) in source.entrySet()) {
            if (element.isJsonObject) {
                collectLeaves(element.asJsonObject, target)
            } else if (!target.has(key)) {
                target.add(key, element)
            }
        }
    }

    private fun putLeaf(root: JsonObject, name: String, element: JsonElement) {
        (findOwner(root, name) ?: root).add(name, element)
    }

    private fun findOwner(json: JsonObject, name: String): JsonObject? {
        val direct = json[name]
        if (direct != null && !direct.isJsonObject) return json
        for ((_, child) in json.entrySet()) {
            val owner = (child as? JsonObject)?.let { findOwner(it, name) }
            if (owner != null) return owner
        }
        return null
    }
}
