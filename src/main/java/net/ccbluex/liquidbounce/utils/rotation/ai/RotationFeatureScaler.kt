/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

class RotationFeatureScaler private constructor(
    val version: Int,
    private val featureSpecs: List<FeatureNormalizationSpec>,
    private val targetSpecs: List<FeatureNormalizationSpec>,
) {

    fun getFeatureCount() = featureSpecs.size

    fun getTargetCount() = targetSpecs.size

    fun getTargetSpec(index: Int) = targetSpecs[index]

    fun normalizeInPlace(features: FloatArray) {
        require(features.size == featureSpecs.size) {
            "feature length mismatch: got ${features.size}, expected ${featureSpecs.size}"
        }
        for (i in features.indices) {
            features[i] = normalizeValue(featureSpecs[i], features[i])
        }
    }

    fun denormalizeTarget(index: Int, value: Float): Float {
        val spec = targetSpecs[index]
        return when (spec.method) {
            FeatureScalingMethod.MINMAX ->
                (value + 1f) * 0.5f * (spec.hi - spec.lo) + spec.lo
            FeatureScalingMethod.DIVIDE -> value * spec.lo
            FeatureScalingMethod.CLAMP, FeatureScalingMethod.IDENTITY -> value
        }
    }

    companion object {
        fun fromFile(file: File): RotationFeatureScaler {
            FileInputStream(file).use { input ->
                InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
                    return fromJson(JsonParser().parse(reader))
                }
            }
        }

        fun fromResource(resourcePath: String): RotationFeatureScaler {
            val stream = RotationFeatureScaler::class.java.getResourceAsStream(resourcePath)
                ?: throw IOException("normalization resource not found: $resourcePath")
            stream.use { input -> return fromStream(input) }
        }

        fun fromStream(input: InputStream): RotationFeatureScaler {
            InputStreamReader(input, StandardCharsets.UTF_8).use { reader ->
                return fromJson(JsonParser().parse(reader))
            }
        }

        fun fromJson(element: JsonElement): RotationFeatureScaler {
            val root = element.asJsonObject
            val version = root.get("version")?.let {
                require(it.isJsonPrimitive) { "Invalid normalization version" }
                it.asInt
            } ?: 1
            val features = parseSpecs(requireNotNull(root.get("features")) { "Missing features" }.asJsonArray)
            val targets = parseSpecs(requireNotNull(root.get("targets")) { "Missing targets" }.asJsonArray)
            return RotationFeatureScaler(version, features, targets)
        }

        private fun parseSpecs(array: JsonArray): List<FeatureNormalizationSpec> {
            return array.map { element ->
                val obj = element.asJsonObject
                fun field(key: String): JsonElement {
                    val value = requireNotNull(obj.get(key)) { "Missing field $key" }
                    require(value.isJsonPrimitive) { "Invalid field $key" }
                    return value
                }
                FeatureNormalizationSpec(
                    name = field("name").asString,
                    method = parseMethod(field("method").asString),
                    lo = field("lo").asFloat,
                    hi = field("hi").asFloat,
                ).also { spec ->
                    require(spec.lo.isFinite() && spec.hi.isFinite()) { "Non-finite limits for " + spec.name }
                    when (spec.method) {
                        FeatureScalingMethod.MINMAX -> require(spec.hi > spec.lo && (spec.hi - spec.lo).isFinite())
                        FeatureScalingMethod.CLAMP -> require(spec.hi >= spec.lo)
                        FeatureScalingMethod.DIVIDE -> require(spec.lo != 0f)
                        FeatureScalingMethod.IDENTITY -> Unit
                    }
                }
            }
        }

        private fun parseMethod(raw: String) = when (raw) {
            "minmax" -> FeatureScalingMethod.MINMAX
            "divide" -> FeatureScalingMethod.DIVIDE
            "clamp" -> FeatureScalingMethod.CLAMP
            "identity" -> FeatureScalingMethod.IDENTITY
            else -> throw IllegalArgumentException("Unknown normalization method: $raw")
        }

        private fun normalizeValue(spec: FeatureNormalizationSpec, value: Float): Float = when (spec.method) {
            FeatureScalingMethod.MINMAX -> {
                val clamped = value.coerceIn(spec.lo, spec.hi)
                2f * (clamped - spec.lo) / (spec.hi - spec.lo) - 1f
            }
            FeatureScalingMethod.DIVIDE -> value / spec.lo
            FeatureScalingMethod.CLAMP -> value.coerceIn(spec.lo, spec.hi)
            FeatureScalingMethod.IDENTITY -> value
        }
    }
}