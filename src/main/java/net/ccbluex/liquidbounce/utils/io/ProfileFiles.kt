/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.io

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

object ProfileFiles {
    private val validName = Regex("[A-Za-z0-9_-]{1,48}")
    private val deviceName = Regex("(?i)CON|AUX|PRN|NUL|COM[0-9]|LPT[0-9]")

    fun name(value: String): String? = value.trim().takeIf {
        validName.matches(it) && !deviceName.matches(it)
    }

    fun read(file: File, limit: Long): String {
        require(file.isFile && !Files.isSymbolicLink(file.toPath()) && file.length() in 1..limit)
        return file.readText()
    }

    fun save(file: File, data: String) {
        val dir = Files.createDirectories(file.parentFile.toPath())
        val tmp = Files.createTempFile(dir, ".writing-", ".tmp")
        try {
            Files.write(tmp, data.toByteArray(Charsets.UTF_8))
            try {
                Files.move(tmp, file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp, file.toPath(), REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(tmp)
        }
    }
}
