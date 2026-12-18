/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.io

import java.io.Closeable
import java.io.File
import java.nio.file.ClosedWatchServiceException
import java.nio.file.Files
import java.nio.file.StandardWatchEventKinds.*
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** One daemon per catalog. The callback runs off the game thread and publishes an immutable snapshot. */
class DirectoryWatchService(
    folder: File,
    private val extensions: Set<String>,
    private val refresh: () -> Unit
) : Closeable {
    constructor(folder: File, refresh: () -> Unit) : this(folder, setOf("json"), refresh)

    private val path = Files.createDirectories(folder.toPath())
    private val watcher = path.fileSystem.newWatchService()
    @Volatile private var running = true
    private val worker: Thread

    init {
        runCatching {
            path.register(watcher, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY)
        }.onFailure { watcher.close() }.getOrThrow()
        worker = thread(isDaemon = true, name = "FDP catalog " + path.fileName) {
            try {
                while (running) {
                    var key = watcher.take()
                    var changed = false
                    do {
                        val relevant = key.pollEvents().any {
                            it.kind() == OVERFLOW || it.context().toString().substringAfterLast('.', "").lowercase() in extensions
                        }
                        changed = changed || relevant
                        if (!key.reset()) return@thread
                        key = watcher.poll(120, TimeUnit.MILLISECONDS) ?: break
                    } while (running)
                    if (running && changed) runCatching(refresh)
                }
            } catch (_: ClosedWatchServiceException) {
                // Closed by the owner.
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            } finally {
                watcher.close()
            }
        }
    }

    override fun close() {
        running = false
        watcher.close()
        if (Thread.currentThread() !== worker) worker.join(1500)
    }
}
