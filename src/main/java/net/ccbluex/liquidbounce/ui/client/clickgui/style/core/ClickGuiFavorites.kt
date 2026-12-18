/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import net.ccbluex.liquidbounce.features.module.ModuleManager
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.utils.client.ClientUtils.LOGGER
import net.ccbluex.liquidbounce.utils.io.ProfileFiles
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS

/** Shared local UI preferences. Call mutations on the game thread because they validate the module registry. */
object ClickGuiFavorites {
    private val store by lazy {
        ClickGuiFavoritesStore(
            File(FileManager.dir, "clickgui-favorites.json"),
            { name -> ModuleManager.any { it.name == name } },
            { failure -> LOGGER.warn("[ClickGUI] Unable to load or save favorites.", failure) }
        )
    }

    fun isFavorite(name: String): Boolean = store.isFavorite(name)

    fun snapshot(): List<String> = store.snapshot()

    /** Returns true for a persisted change or a valid no-op. */
    fun setFavorite(name: String, favorite: Boolean): Boolean = store.setFavorite(name, favorite)

    /** Returns success, not the new favorite state. */
    fun toggle(name: String): Boolean = store.toggle(name)
}

internal class ClickGuiFavoritesStore(
    private val file: File,
    private val isRegisteredModule: (String) -> Boolean,
    private val reportFailure: (Throwable) -> Unit = {}
) {
    private var initialized = false
    private var state: SavedFavorites? = null

    @Synchronized
    fun isFavorite(name: String): Boolean = load()?.names?.contains(name) == true

    @Synchronized
    fun snapshot(): List<String> = load()?.names?.toList() ?: emptyList()

    @Synchronized
    fun setFavorite(name: String, favorite: Boolean): Boolean {
        if (!canChange(name)) return false
        val current = load() ?: return false
        if (current.names.contains(name) == favorite) return true

        val updated = LinkedHashSet(current.names)
        if (favorite) {
            if (updated.size >= MAX_FAVORITES) return false
            updated.add(name)
        } else {
            updated.remove(name)
        }

        return runCatching {
            // Do not replace a file edited elsewhere since we loaded it, including a new invalid file.
            check(readDisk() == current.raw) { "Favorites changed on disk; reopen the game to reload them." }
            val encoded = encode(updated)
            // Uses a sibling temporary file and an atomic move where supported; never deletes the old file first.
            ProfileFiles.save(file, encoded)
            state = SavedFavorites(updated, encoded)
            true
        }.onFailure(reportFailure).getOrDefault(false)
    }

    @Synchronized
    fun toggle(name: String): Boolean = setFavorite(name, !isFavorite(name))

    private fun canChange(name: String): Boolean = validId(name) && isRegisteredModule(name)

    private fun load(): SavedFavorites? {
        if (!initialized) {
            initialized = true
            state = runCatching {
                val raw = readDisk()
                SavedFavorites(if (raw == null) emptySet() else decode(raw), raw)
            }.onFailure(reportFailure).getOrNull()
        }
        return state
    }

    private fun readDisk(): String? =
        if (Files.notExists(file.toPath(), NOFOLLOW_LINKS)) null else ProfileFiles.read(file, MAX_FILE_BYTES)

    private data class SavedFavorites(val names: Set<String>, val raw: String?)

    companion object {
        private const val VERSION = 1
        private const val MAX_ID_LENGTH = 128
        private const val MAX_FAVORITES = 512
        private const val MAX_FILE_BYTES = 512L * 1024L

        private fun validId(name: String): Boolean =
            name.length in 1..MAX_ID_LENGTH && name == name.trim() && name.none { it.isISOControl() }

        private fun decode(raw: String): Set<String> {
            val root = JsonParser().parse(raw).asJsonObject
            val version = root.getAsJsonPrimitive("version")
            require(root.entrySet().size == 2 && version != null && version.isNumber && version.asString == VERSION.toString())
            val favorites = root.getAsJsonArray("favorites")
            require(favorites != null && favorites.size() <= MAX_FAVORITES)
            return favorites.mapTo(linkedSetOf()) {
                require(it.isJsonPrimitive && it.asJsonPrimitive.isString)
                it.asString.also { name -> require(validId(name)) }
            }
        }

        private fun encode(names: Set<String>): String = JsonObject().apply {
            addProperty("version", VERSION)
            add("favorites", JsonArray().apply { names.forEach { add(JsonPrimitive(it)) } })
        }.toString()
    }
}
