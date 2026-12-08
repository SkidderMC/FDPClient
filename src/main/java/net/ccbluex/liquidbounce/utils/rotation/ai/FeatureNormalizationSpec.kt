/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.rotation.ai

data class FeatureNormalizationSpec(
    val name: String,
    val method: FeatureScalingMethod,
    val lo: Float,
    val hi: Float,
)