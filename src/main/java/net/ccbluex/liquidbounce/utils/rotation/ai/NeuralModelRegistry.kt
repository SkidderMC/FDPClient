/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import java.io.File

/**
 * Scans a models directory for paired `.onnx` + `.json` normalization files.
 * Fails soft when the directory is missing or ONNX is unavailable.
 */
class NeuralModelRegistry {

    private data class PairFiles(val model: File, val normalization: File)
    private var modelsDir: File? = null
    private var models: Map<String, PairFiles> = emptyMap()

    fun setModelsDirectory(directory: File) {
        modelsDir = directory
        refresh()
    }

    fun getModelsDir(): File? = modelsDir
    fun getModelNames(): List<String> = models.keys.toList()

    fun refresh() {
        val files = modelsDir?.listFiles().orEmpty().filter { it.isFile }.sortedBy { it.name }
        val normalizations = files.filter { it.extension.equals("json", true) }
            .associateBy { it.nameWithoutExtension.lowercase() }
        val pairs = sortedMapOf<String, PairFiles>(String.CASE_INSENSITIVE_ORDER)
        for (model in files) {
            val name = model.nameWithoutExtension
            if (!model.extension.equals("onnx", true) || name.isBlank() || name.equals("None", true)) continue
            val json = normalizations[name.lowercase()] ?: continue
            pairs[name] = PairFiles(model, json)
        }
        models = pairs
    }

    fun contains(name: String) = name in models
    fun getModelFile(name: String) = models.getValue(name).model
    fun getNormalizationFile(name: String) = models.getValue(name).normalization
    fun displayChoices(): Array<String> = (listOf("None") + models.keys).toTypedArray()
}
