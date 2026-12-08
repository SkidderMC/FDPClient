/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.event.UpdateEvent
import net.ccbluex.liquidbounce.event.handler
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import java.io.File

object MovementRecorder : Module("MovementRecorder", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS, gameDetecting = false) {

    private val mode by choices("Mode", arrayOf("Record", "Replay"), "Record")

    private var frames = JsonArray()
    private var replayIndex = 0
    private var replayFrames: List<JsonObject> = emptyList()

  override fun onEnable() {
        if (mode == "Record") {
            frames = JsonArray()
        } else {
            replayFrames = loadLatestFrames()
            replayIndex = 0
        }
    }

    override fun onDisable() {
        if (mode == "Record") {
            saveFrames(frames)
        }
        replayIndex = 0
        replayFrames = emptyList()
    }

    val onUpdate = handler<UpdateEvent> {
        val player = mc.thePlayer ?: return@handler
        when (mode) {
            "Record" -> {
                val frame = JsonObject()
                frame.addProperty("x", player.posX)
                frame.addProperty("y", player.posY)
                frame.addProperty("z", player.posZ)
                frame.addProperty("yaw", player.rotationYaw)
                frame.addProperty("pitch", player.rotationPitch)
                frames.add(frame)
            }
            "Replay" -> {
                val frame = replayFrames.getOrNull(replayIndex) ?: return@handler
                player.setPosition(frame.get("x").asDouble, frame.get("y").asDouble, frame.get("z").asDouble)
                player.rotationYaw = frame.get("yaw").asFloat
                player.rotationPitch = frame.get("pitch").asFloat
                replayIndex++
            }
        }
    }

    private fun saveFrames(data: JsonArray) {
        val directory = File(FileManager.dir, "movement_recordings")
        directory.mkdirs()
        File(directory, "recording-${System.currentTimeMillis()}.json").writeText(GsonBuilder().setPrettyPrinting().create().toJson(data))
    }

    private fun loadLatestFrames(): List<JsonObject> {
        val directory = File(FileManager.dir, "movement_recordings")
        val latest = directory.listFiles()?.maxByOrNull { it.lastModified() } ?: return emptyList()
        val gson = GsonBuilder().create()
        val array = gson.fromJson(latest.readText(), JsonArray::class.java)
        return (0 until array.size()).mapNotNull { index -> array[index] as? JsonObject }
    }
}