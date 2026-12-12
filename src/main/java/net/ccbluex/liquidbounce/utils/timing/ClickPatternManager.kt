/*
 * FDPClient Hacked Client
 * A free open source mixin-based injection hacked client for Minecraft using Minecraft Forge.
 * https://github.com/SkidderMC/FDPClient/
 */
package net.ccbluex.liquidbounce.utils.timing

import com.google.gson.Gson
import net.ccbluex.liquidbounce.utils.io.DirectoryWatchService
import net.ccbluex.liquidbounce.utils.io.ProfileFiles
import java.io.Closeable
import java.io.File
import java.util.Locale

data class RecordedPattern(val version: Int, val intervalsMs: List<Int>) {
    fun valid() = version == 1 && intervalsMs.size in 1..4096 && intervalsMs.all { it in 1..10000 }
}

class PatternCursor {
    private var last: RecordedPattern? = null
    private var index = 0

    fun next(value: RecordedPattern?): Int? {
        if (value !== last) {
            last = value
            index = 0
        }
        if (value == null) return null
        val result = value.intervalsMs[index]
        index = (index + 1) % value.intervalsMs.size
        return result
    }
}

class ClickPatternManager(private val directory: File) : Closeable {
    private val gson = Gson()
    @Volatile private var catalog = emptyMap<String, RecordedPattern>()
    private var watcher: DirectoryWatchService? = null

    fun start() {
        if (watcher != null) return
        directory.mkdirs()
        watcher = DirectoryWatchService(directory, ::refresh)
        refresh()
    }

    @Synchronized fun refresh() {
        val files = directory.listFiles() ?: return
        val updated = mutableMapOf<String, RecordedPattern>()
        for (file in files.filter { it.extension.equals("json", true) }) {
            val id = ProfileFiles.name(file.nameWithoutExtension)?.lowercase(Locale.ROOT) ?: continue
            val previous = catalog[id]
            val value = runCatching {
                gson.fromJson(ProfileFiles.read(file, 65536), RecordedPattern::class.java).takeIf { it.valid() }
            }.getOrNull()
            // Editors can write a truncated file before saving the full JSON.
            if (value != null) updated[id] = if (previous == value) previous else value
            else if (previous != null) updated[id] = previous
        }
        catalog = updated
    }

    fun find(name: String) = catalog[name.trim().lowercase(Locale.ROOT)]
    fun names() = catalog.keys.sorted()

    fun save(name: String, intervals: List<Int>) {
        val key = requireNotNull(ProfileFiles.name(name))
        val pattern = RecordedPattern(1, intervals.toList())
        require(pattern.valid())
        ProfileFiles.save(File(directory, key + ".json"), gson.toJson(pattern))
        refresh()
    }

    override fun close() {
        watcher?.close()
        watcher = null
        catalog = emptyMap()
    }
}

object RecordedClicks {
    var manager: ClickPatternManager? = null
        private set
    private val intervals = mutableListOf<Int>()
    private var last = 0L
    private var profile: String? = null

    fun start(directory: File) {
        manager?.close()
        manager = ClickPatternManager(directory).also { it.start() }
    }

    fun begin(name: String) {
        intervals.clear()
        last = 0L
        profile = ProfileFiles.name(name)
    }

    fun click() {
        if (profile == null || intervals.size >= 4096) return
        val now = System.nanoTime()
        val ms = (now - last) / 1_000_000L
        if (last != 0L && ms in 1L..10000L) intervals += ms.toInt()
        last = now
    }

    fun finish() {
        val key = profile ?: return
        profile = null
        if (intervals.isNotEmpty()) manager?.save(key, intervals)
        intervals.clear()
    }

    fun close() {
        try {
            finish()
        } finally {
            manager?.close()
            manager = null
        }
    }
}
