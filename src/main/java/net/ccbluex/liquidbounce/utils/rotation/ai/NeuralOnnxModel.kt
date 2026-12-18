/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtException
import ai.onnxruntime.OnnxJavaType
import ai.onnxruntime.TensorInfo
import ai.onnxruntime.OrtSession
import ai.onnxruntime.OrtSession.SessionOptions
import java.io.File
import java.nio.FloatBuffer
import java.util.Collections

class NeuralOnnxModel(file: File) {

    val modelPath: String = file.absolutePath
    private var loadError: String? = null
    private var environment: OrtEnvironment? = null
    private var session: OrtSession? = null

    val isLoaded: Boolean
        get() = session != null

    fun getLoadError(): String? = loadError

    private lateinit var inputName: String
    private lateinit var shape: LongArray

    init {
        if (!OnnxRuntimeProbe.isAvailable) {
            loadError = OnnxRuntimeProbe.statusMessage
        } else {
            try {
                val env = OrtEnvironment.getEnvironment()
                val loaded = SessionOptions().use { options ->
                    options.setIntraOpNumThreads(1)
                    options.setOptimizationLevel(SessionOptions.OptLevel.ALL_OPT)
                    env.createSession(modelPath, options)
                }
                session = loaded
                environment = env
                val input = loaded.inputInfo.values.singleOrNull()
                    ?: error("Expected one ONNX input")
                inputName = input.name
                val tensor = input.info as? TensorInfo ?: error("Expected a tensor input")
                require(tensor.type == OnnxJavaType.FLOAT) { "Expected float32 input" }
                val dims = tensor.shape
                shape = when (dims.size) {
                    3 -> longArrayOf(1, 10, 28)
                    2 -> longArrayOf(1, 280)
                    else -> error("Expected [1,10,28] or [1,280] input")
                }
                require(dims.indices.all { dims[it] < 0 || dims[it] == shape[it] }) {
                    "Unsupported input shape " + dims.contentToString()
                }
                val output = loaded.outputInfo.values.firstOrNull()?.info as? TensorInfo
                require(output?.type == OnnxJavaType.FLOAT && output.shape.size in 1..3 &&
                    output.shape.last().let { it == 2L || it < 0 }) { "Expected a float32 yaw/pitch output" }
            } catch (error: OrtException) {
                fail(error)
            } catch (error: IllegalArgumentException) {
                fail(error)
            } catch (error: IllegalStateException) {
                fail(error)
            } catch (error: LinkageError) {
                fail(error)
            }
        }
    }

    fun runInference(features: FloatArray): FloatArray? {
        val activeSession = session ?: return null
        val env = environment ?: return null
        if (features.any { !it.isFinite() }) return null
        return try {
            OnnxTensor.createTensor(env, FloatBuffer.wrap(features), shape).use { input ->
                activeSession.run(Collections.singletonMap(inputName, input)).use { result ->
                    rotationPair(result[0].value)
                }
            }
        } catch (error: OrtException) {
            fail(error)
            null
        } catch (error: IllegalArgumentException) {
            fail(error)
            null
        } catch (error: IllegalStateException) {
            fail(error)
            null
        }
    }

    private fun rotationPair(output: Any?): FloatArray {
        var value = output
        while (value is Array<*>) value = value.lastOrNull()
        require(value is FloatArray && value.size == 2 && value.all { it.isFinite() }) {
            "Expected two finite rotation values"
        }
        return value
    }

    private fun fail(error: Throwable) {
        loadError = "ONNX " + (error.message ?: error.javaClass.simpleName)
        close()
    }

    fun close() {
        runCatching { session?.close() }
        session = null
        environment = null
    }
}
