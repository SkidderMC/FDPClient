/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import net.ccbluex.liquidbounce.utils.client.MinecraftInstance
import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.entity.EntityLivingBase
import net.minecraft.util.MathHelper
import java.io.File

object NeuralRotationProvider : MinecraftInstance {

    val registry = NeuralModelRegistry()

    private var predictor: NeuralRotationPredictor? = null
    private var loadedModelName: String? = null
    private var lastStatus: String = "no model selected"

    fun status(): String = when {
        predictor?.isReady() == true -> "ready ($loadedModelName)"
        predictor != null -> predictor?.getLoadError() ?: "model not ready"
        else -> lastStatus
    }

    fun isReady(): Boolean = predictor?.isReady() == true

    fun refreshModels(modelsDirectory: File) {
        if (!modelsDirectory.exists()) {
            modelsDirectory.mkdirs()
        }
        unloadModel()
        registry.setModelsDirectory(modelsDirectory)
        lastStatus = if (registry.getModelNames().isEmpty()) {
            "no paired .onnx/.json models in ${modelsDirectory.absolutePath}"
        } else {
            "no model selected"
        }
    }

    fun ensureModelLoaded(modelName: String) {
        if (modelName == "None" || modelName.isBlank()) {
            unloadModel()
            return
        }

        if (loadedModelName == modelName) {
            return
        }

        unloadModel()
        // Retry on a catalog change or an explicit refresh, never on every frame of a broken file.
        loadedModelName = modelName
        if (!registry.contains(modelName)) {
            lastStatus = "unknown model: $modelName"
            return
        }
        val modelFile = registry.getModelFile(modelName)
        val normalizationFile = registry.getNormalizationFile(modelName)
        if (!modelFile.isFile || !normalizationFile.isFile) {
            lastStatus = "missing model or normalization for $modelName"
            return
        }

        val loaded = NeuralRotationPredictor(modelFile, normalizationFile)
        predictor = loaded
        lastStatus = if (loaded.isReady()) {
            "ready ($modelName)"
        } else {
            loaded.getLoadError() ?: "failed to load $modelName"
        }
    }

    fun unloadModel() {
        predictor?.close()
        predictor = null
        loadedModelName = null
    }

    fun resetPredictor() {
        predictor?.reset()
    }

    fun onTargetChanged(entity: EntityLivingBase?) {
        entity ?: return
        predictor?.syncTarget(entity)
    }

    fun predictDelta(player: EntityPlayerSP, entity: EntityLivingBase): Rotation? {
        val activePredictor = predictor ?: return null
        val delta = activePredictor.predict(player, entity) ?: return null
        recordRotationDelta()
        return delta
    }

    fun applyNeuralStep(current: Rotation, entity: EntityLivingBase): Rotation? {
        val player = mc.thePlayer ?: return null
        val delta = predictDelta(player, entity) ?: return null
        return Rotation(
            current.yaw + delta.yaw,
            MathHelper.clamp_float(current.pitch + delta.pitch, -90f, 90f),
        )
    }

    private fun recordRotationDelta() {
        val history = RotationUtils.lastRotations
        val previous = history.getOrElse(1) { RotationUtils.serverRotation }
        val lastTick = history.getOrElse(0) { RotationUtils.serverRotation }
        predictor?.recordRotationDelta(
            previous.yaw - lastTick.yaw,
            previous.pitch - lastTick.pitch,
        )
    }
}