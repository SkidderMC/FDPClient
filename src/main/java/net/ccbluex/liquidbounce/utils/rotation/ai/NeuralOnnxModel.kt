/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions
import java.io.File
import java.io.IOException
import java.nio.FloatBuffer
import java.nio.file.Files
import java.util.Collections

class NeuralOnnxModel(file: File) {

    val modelPath: String = file.absolutePath
    private var loadError: String? = null
    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null

    val isLoaded: Boolean
        get() = session != null

    fun getLoadError(): String? = loadError

    init {
        if (!OnnxRuntimeProbe.isAvailable) {
            loadError = OnnxRuntimeProbe.statusMessage
        } else {
            try {
                val bytes = Files.readAllBytes(file.toPath())
                val env = OrtEnvironment.getEnvironment()
                val options = SessionOptions().apply {
                    setIntraOpNumThreads(1)
                    setOptimizationLevel(SessionOptions.OptLevel.ALL_OPT)
                }
                val loadedSession = env.createSession(bytes, options)
                environment = env
                session = loadedSession
            } catch (error: UnsatisfiedLinkError) {
                loadError = "ONNX Runtime native library failed to load: ${error.message}"
            } catch (error: OrtException) {
                loadError = "OrtException while creating session: ${error.message}"
            } catch (error: IOException) {
                loadError = "IO error reading model file: ${error.message}"
            }
        }
    }

    fun runInference(features: FloatArray, inputShape: LongArray): FloatArray? {
        val activeSession = session ?: return null
        val activeEnvironment = environment ?: return null

        var inputTensor: OnnxTensor? = null
        var result: OrtSession.Result? = null
        return try {
            inputTensor = OnnxTensor.createTensor(activeEnvironment, FloatBuffer.wrap(features), inputShape)
            result = activeSession.run(Collections.singletonMap("features", inputTensor))
            unwrapFloatArray(result[0].value)
        } catch (error: OrtException) {
            System.err.println("[NeuralRotation] Inference error: ${error.message}")
            null
        } finally {
            result?.close()
            inputTensor?.close()
        }
    }

    fun close() {
        runCatching {
            session?.close()
        }
        session = null
    }

    private fun unwrapFloatArray(value: Any?): FloatArray {
        var current: Any? = value
        while (current is Array<*>) {
            current = current.firstOrNull() ?: return FloatArray(0)
        }
        return current as? FloatArray
            ?: error("Unexpected ONNX output type: ${current?.javaClass?.name ?: "null"}")
    }
}