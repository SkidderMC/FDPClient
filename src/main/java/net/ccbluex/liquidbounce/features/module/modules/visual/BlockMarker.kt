/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.visual

import com.google.gson.Gson
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.utils.client.ClientUtils.displayChatMessage
import net.ccbluex.liquidbounce.utils.io.ProfileFiles
import net.ccbluex.liquidbounce.utils.render.Render3D
import net.minecraft.util.BlockPos
import net.minecraft.util.MovingObjectPosition
import org.lwjgl.input.Keyboard
import java.awt.Color
import java.io.File
import java.util.UUID

internal class BlockMarkerProfile(private val file: File) {
    private val gson = Gson()
    private var entries = linkedSetOf<Long>()
    var positions: List<BlockPos> = emptyList()
        private set

    fun load() {
        val data = if (!file.exists()) longArrayOf()
        else gson.fromJson(ProfileFiles.read(file, 65536), LongArray::class.java)
        require(data.size <= 512)
        entries = data.toCollection(linkedSetOf())
        positions = entries.map { BlockPos.fromLong(it) }
    }

    fun toggle(pos: BlockPos): Boolean {
        val updated = LinkedHashSet(entries)
        val added = updated.add(pos.toLong())
        if (!added) updated.remove(pos.toLong())
        require(updated.size <= 512)
        ProfileFiles.save(file, gson.toJson(updated))
        entries = updated
        positions = entries.map { BlockPos.fromLong(it) }
        return added
    }
}

object BlockMarker : Module("BlockMarker", Category.VISUAL, Category.SubCategory.RENDER_OVERLAY, gameDetecting = false) {
    private val profile by text("Profile", "default").describe("Group name scoped to this server or save and dimension.")
    private val key by keybind("MarkKey", Keyboard.KEY_M).describe("Toggle a marker on the block under the crosshair.")
    private val tint by color("MarkerColor", Color(68, 228, 184, 120)).describe("Marker color.")
    private val distance by int("Distance", 80, 4..256).describe("Maximum distance to show marked blocks.")
    private var current: Pair<String, BlockMarkerProfile>? = null
    private var failed: String? = null
    private var worldKey: String? = null

    private fun selected(): BlockMarkerProfile? {
        val player = mc.thePlayer ?: return null
        val name = ProfileFiles.name(profile) ?: return null
        if (worldKey == null) {
            val scope = mc.currentServerData?.serverIP?.let { "server/" + it }
                ?: mc.integratedServer?.folderName?.let { "save/" + it } ?: return null
            worldKey = UUID.nameUUIDFromBytes(scope.toByteArray()).toString()
        }
        val id = worldKey + "/" + player.dimension + "/" + name
        current?.let { if (it.first == id) return it.second }
        if (failed == id) return null
        val loaded = BlockMarkerProfile(File(FileManager.dir, "block-markers/" + id + ".json"))
        return runCatching { loaded.load(); loaded }.onSuccess {
            current = id to it
            failed = null
        }.onFailure {
            failed = id
            displayChatMessage("BlockMarker: Cannot open this profile. Check the JSON file.")
        }.getOrNull()
    }

    internal fun points() = selected()?.positions.orEmpty()

    val onKey = handler<KeyStateEvent> { event ->
        if (mc.currentScreen != null || !event.pressed) return@handler
        if (event.key != key || Keyboard.isRepeatEvent()) return@handler
        val hit = mc.objectMouseOver ?: return@handler
        if (hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) return@handler
        val data = selected() ?: return@handler displayChatMessage("BlockMarker: Check the profile name and world.")
        runCatching { data.toggle(hit.blockPos) }.onSuccess {
            displayChatMessage("BlockMarker [" + profile + "] " + (if (it) "Added " else "Removed ") + hit.blockPos)
        }.onFailure { displayChatMessage("BlockMarker: Cannot save this profile (limit 512).") }
    }

    val onRender = handler<Render3DEvent> {
        val player = mc.thePlayer ?: return@handler
        for (pos in points()) {
            if (pos.distanceSq(player.position) <= distance * distance && mc.theWorld.isBlockLoaded(pos))
                Render3D.drawBlockBox(pos, tint, true)
        }
    }

    override fun onDisable() {
        current = null
        failed = null
        worldKey = null
    }

    val onWorld = handler<WorldEvent>(always = true) { onDisable() }
}
