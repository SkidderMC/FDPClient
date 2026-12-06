/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.io

import java.nio.Buffer
import java.nio.ByteBuffer

/**
 * Flips [this] through the Java 8 [Buffer] signature.
 *
 * [ByteBuffer.flip] was widened to return [ByteBuffer] in Java 9; code compiled against that
 * declaration throws [NoSuchMethodError] on the Java 8 client.
 */
fun ByteBuffer.flipSafely() {
    (this as Buffer).flip()
}
