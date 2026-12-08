/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

class FeatureFrameRingBuffer(private val capacity: Int, private val numFeatures: Int) {

    init {
        require(capacity > 0 && numFeatures > 0) { "capacity and numFeatures must be > 0" }
    }

    private val frames = Array(capacity) { FloatArray(numFeatures) }
    private var writeIndex = 0
    private var size = 0

    fun push(frame: FloatArray) {
        require(frame.size == numFeatures) {
            "frame length mismatch: got ${frame.size}, expected $numFeatures"
        }
        System.arraycopy(frame, 0, frames[writeIndex], 0, numFeatures)
        writeIndex = (writeIndex + 1) % capacity
        if (size < capacity) {
            size++
        }
    }

    fun toFlatArray(): FloatArray {
        val flat = FloatArray(capacity * numFeatures)
        val paddingFrames = capacity - size
        var oldestIndex = (writeIndex - size + capacity) % capacity
        for (i in 0 until size) {
            val frameIndex = (oldestIndex + i) % capacity
            val flatOffset = (paddingFrames + i) * numFeatures
            System.arraycopy(frames[frameIndex], 0, flat, flatOffset, numFeatures)
        }
        return flat
    }

    fun clear() {
        writeIndex = 0
        size = 0
    }
}