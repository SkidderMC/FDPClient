/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.features.module.modules.movement

import com.google.gson.Gson
import net.ccbluex.liquidbounce.event.*
import net.ccbluex.liquidbounce.features.module.Category
import net.ccbluex.liquidbounce.features.module.Module
import net.ccbluex.liquidbounce.file.FileManager
import net.ccbluex.liquidbounce.utils.client.ClientUtils.displayChatMessage
import net.ccbluex.liquidbounce.utils.io.ProfileFiles
import net.minecraft.block.Block
import net.minecraft.util.BlockPos
import java.io.File

internal data class RecordedMovementInput(
    val forward: Float, val strafe: Float, val jump: Boolean, val sneak: Boolean,
    val sprint: Boolean, val yaw: Float, val pitch: Float
) {
    fun valid() = forward in -1f..1f && strafe in -1f..1f && yaw.isFinite() && pitch in -90f..90f
}

internal data class MovementRecording(
    val version: Int, val dimension: Int, val blocks: List<Int>, val frames: List<RecordedMovementInput>
) {
    fun matches(dim: Int, signature: List<Int>) = version == 2 && dimension == dim && blocks == signature &&
        frames.size in 1..12000 && frames.all { it.valid() }
}

object MovementRecorder : Module("MovementRecorder", Category.MOVEMENT, Category.SubCategory.MOVEMENT_EXTRAS, gameDetecting = false) {
    private val mode by choices("Mode", arrayOf("Record", "Replay"), "Record")
    private val profile by text("Profile", "latest").describe("Use the same name to replay a saved input sequence.")
    private val directory get() = File(FileManager.dir, "movement_recordings")
    private val gson = Gson()
    private var recording = false
    private var active: File? = null
    private var dimension = 0
    private var signature = emptyList<Int>()
    private val frames = mutableListOf<RecordedMovementInput>()
    private var index = 0
    override val tag get() = if (recording) "Record " + frames.size else "Replay " + index + "/" + frames.size

    private fun signature(): List<Int> {
        val origin = BlockPos(mc.thePlayer)
        return buildList {
            for (dy in -1..1) for (dx in -1..1) for (dz in -1..1) {
                add(Block.getStateId(mc.theWorld.getBlockState(origin.add(dx, dy, dz))))
            }
        }
    }

    private fun stop(message: String) {
        displayChatMessage("MovementRecorder: " + message)
        state = false
    }

    override fun onEnable() {
        val player = mc.thePlayer ?: return stop("Enter a world first.")
        val name = ProfileFiles.name(profile) ?: return stop("Invalid profile name.")
        val file = File(directory, "inputs-" + name + ".json")
        active = file
        recording = mode == "Record"
        dimension = player.dimension
        signature = signature()
        if (!recording) {
            val saved = runCatching {
                gson.fromJson(ProfileFiles.read(file, 4_000_000), MovementRecording::class.java)
                    .takeIf { it.matches(dimension, signature) }
            }.getOrNull() ?: return stop("Missing recording or different starting blocks.")
            frames.addAll(saved.frames)
        }
    }

    override fun onDisable() {
        val file = active
        if (recording && file != null && frames.isNotEmpty()) {
            runCatching {
                ProfileFiles.save(file, gson.toJson(MovementRecording(2, dimension, signature, frames)))
            }.onFailure { displayChatMessage("MovementRecorder: Could not save recording.") }
        }
        active = null
        recording = false
        frames.clear()
        index = 0
    }

    val onWorld = handler<WorldEvent> { state = false }
    val onQuit = handler<ClientShutdownEvent> { state = false }
    val onInput = handler<MovementInputEvent> { event ->
        val player = mc.thePlayer ?: return@handler
        if (mc.currentScreen != null || active == null) return@handler
        if (player.dimension != dimension) return@handler stop("Dimension changed.")
        val input = event.originalInput
        if (recording) {
            frames += RecordedMovementInput(input.moveForward, input.moveStrafe, input.jump, input.sneak,
                player.isSprinting, player.rotationYaw, player.rotationPitch)
            if (frames.size >= 12000) state = false
        } else {
            if (index == 0 && signature() != signature) return@handler stop("Starting blocks changed.")
            val frame = frames.getOrNull(index++) ?: return@handler stop("Replay complete.")
            input.moveForward = frame.forward
            input.moveStrafe = frame.strafe
            input.jump = frame.jump
            input.sneak = frame.sneak
            player.rotationYaw = frame.yaw
            player.rotationPitch = frame.pitch
            player.isSprinting = frame.sprint
        }
    }
}
