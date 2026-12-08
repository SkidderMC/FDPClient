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

    private var modelsDir: File? = null
    private val modelNames = mutableListOf<String>()

    fun setModelsDirectory(directory: File) {
        modelsDir = directory
        refresh()
    }

    fun getModelsDir(): File? = modelsDir

    fun getModelNames(): List<String> = modelNames.toList()

    fun refresh() {
        modelNames.clear()
        val directory = modelsDir
        if (directory == null || !directory.isDirectory) {
            return
        }
        directory.listFiles { _, name -> name.endsWith(".onnx", ignoreCase = true) }
            ?.forEach { modelFile ->
                val baseName = modelFile.name.removeSuffix(".onnx")
                val normalization = File(directory, "$baseName.json")
                if (normalization.isFile) {
                    modelNames += baseName
                }
            }
        modelNames.sort()
    }

    fun getModelFile(name: String): File {
        val directory = modelsDir ?: error("models directory not set")
        return File(directory, "$name.onnx")
    }

    fun getNormalizationFile(name: String): File {
        val directory = modelsDir ?: error("models directory not set")
        return File(directory, "$name.json")
    }

    fun displayChoices(): Array<String> =
        if (modelNames.isEmpty()) arrayOf("None") else modelNames.toTypedArray()
}