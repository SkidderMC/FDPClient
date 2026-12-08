/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

object OnnxRuntimeProbe {

    val isAvailable: Boolean by lazy {
        runCatching {
            Class.forName("ai.onnxruntime.OrtEnvironment")
            Class.forName("ai.onnxruntime.OrtSession")
        }.isSuccess
    }

    val statusMessage: String
        get() = if (isAvailable) {
            "ONNX Runtime classes available"
        } else {
            "ONNX Runtime not on classpath (add com.microsoft.onnxruntime:onnxruntime or place the jar in libs/)"
        }
}