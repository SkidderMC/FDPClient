/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import net.ccbluex.liquidbounce.utils.rotation.Rotation
import net.ccbluex.liquidbounce.utils.rotation.RotationUtils
import net.minecraft.client.entity.EntityPlayerSP
import net.minecraft.entity.EntityLivingBase
import com.google.gson.JsonParseException
import java.io.File
import java.io.IOException

class NeuralRotationPredictor(modelFile: File, normalizationFile: File) {

    companion object {
        private const val FEATURE_COUNT = 28
        private const val SEQUENCE_LENGTH = 10
    }

    private var loadError: String? = null
    private val frameBuffer = FeatureFrameRingBuffer(SEQUENCE_LENGTH, FEATURE_COUNT)
    private val featureState = RotationFeatureState()
    private val scaler: RotationFeatureScaler?
    private val maxYawDelta: Float
    private val maxPitchDelta: Float
    private val model: NeuralOnnxModel

    init {
        var loadedScaler: RotationFeatureScaler? = null
        try {
            loadedScaler = RotationFeatureScaler.fromFile(normalizationFile).also {
                require(it.getFeatureCount() == FEATURE_COUNT && it.getTargetCount() == 2) {
                    "Expected $FEATURE_COUNT features and 2 targets"
                }
            }
        } catch (error: IOException) {
            normalizationError(error)
        } catch (error: JsonParseException) {
            normalizationError(error)
        } catch (error: IllegalArgumentException) {
            normalizationError(error)
        } catch (error: IllegalStateException) {
            normalizationError(error)
        }
        scaler = loadedScaler
        if (loadedScaler != null) {
            maxYawDelta = kotlin.math.abs(loadedScaler.getTargetSpec(0).hi)
            maxPitchDelta = kotlin.math.abs(loadedScaler.getTargetSpec(1).hi)
        } else {
            maxYawDelta = 180f
            maxPitchDelta = 90f
        }

        model = NeuralOnnxModel(modelFile)
        if (!model.isLoaded && loadError == null) {
            loadError = "failed to load model: ${model.getLoadError()}"
        }
    }

    private fun normalizationError(error: Throwable) {
        loadError = "failed to load normalization: " + error.message
    }

    fun isReady(): Boolean = loadError == null && model.isLoaded && scaler != null

    fun getLoadError(): String? = loadError ?: model.getLoadError()

    fun predict(player: EntityPlayerSP, entity: EntityLivingBase): Rotation? {
        val activeScaler = scaler ?: return null
        if (!isReady()) {
            return null
        }

        val previousRotation = RotationUtils.lastRotations.getOrElse(1) { RotationUtils.serverRotation }
        val lastTickRotation = RotationUtils.lastRotations.getOrElse(0) { RotationUtils.serverRotation }

        val features = RotationFeatureExtractor.extractFeatures(
            player,
            entity,
            featureState,
            previousRotation,
            lastTickRotation,
        )
        activeScaler.normalizeInPlace(features)
        frameBuffer.push(features)

        val output = model.runInference(frameBuffer.toFlatArray()) ?: return null
        if (output.size != 2) {
            return null
        }

        val yawDelta = activeScaler.denormalizeTarget(0, output[0]).coerceIn(-maxYawDelta, maxYawDelta)
        val pitchDelta = activeScaler.denormalizeTarget(1, output[1]).coerceIn(-maxPitchDelta, maxPitchDelta)
        return if (yawDelta.isFinite() && pitchDelta.isFinite()) Rotation(yawDelta, pitchDelta) else null
    }

    fun recordRotationDelta(yawDelta: Float, pitchDelta: Float) {
        featureState.setLastRotationDelta(yawDelta, pitchDelta)
    }

    fun syncTarget(entity: EntityLivingBase) {
        if (featureState.isInitialized()) {
            featureState.syncTarget(entity)
        }
    }

    fun reset() {
        frameBuffer.clear()
        featureState.reset()
    }

    fun close() {
        model.close()
    }
}