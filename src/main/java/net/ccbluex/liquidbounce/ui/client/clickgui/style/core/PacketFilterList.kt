package net.ccbluex.liquidbounce.ui.client.clickgui.style.core

import net.ccbluex.liquidbounce.config.BoolValue
import net.ccbluex.liquidbounce.config.ListValue
import net.ccbluex.liquidbounce.config.TextValue
import net.ccbluex.liquidbounce.features.module.modules.exploit.packetdebugger.PacketCatalog
import net.ccbluex.liquidbounce.features.module.modules.exploit.packetdebugger.PacketFilter
import java.util.Locale

/** Transient list state; searching never changes or serializes the packet selection. */
class PacketFilterList(val filter: PacketFilter) {
    val search = TextValue("Search", "")
    private val mode = filter.findDeep("Mode") as ListValue
    private val choices = PacketCatalog.packets.associate { it.simpleName to (filter.findDeep(it.simpleName) as BoolValue) }
    private var lastQuery: String? = null
    private var matches = emptyList<BoolValue>()
    private var categoryMatches = emptyMap<String, List<BoolValue>>()

    val enabled: Boolean
        get() = filter.isSupported() && mode.get() == "Selected"

    fun visible(category: String? = null): List<BoolValue> {
        val query = search.get().trim().lowercase(Locale.ROOT)
        if (query != lastQuery) {
            val packets = PacketCatalog.packets.filter {
                query.isEmpty() || it.simpleName.contains(query, true) || it.label.contains(query, true) ||
                    it.direction.name.contains(query, true) || it.category.displayName.contains(query, true)
            }
            matches = packets.map { choices.getValue(it.simpleName) }
            categoryMatches = packets.groupBy { it.category.displayName }
                .mapValues { (_, packetsInCategory) -> packetsInCategory.map { choices.getValue(it.simpleName) } }
            lastQuery = query
        }
        return if (category == null) matches else categoryMatches[category].orEmpty()
    }

    fun selectionMark(category: String? = null): String {
        val visible = visible(category)
        val selected = visible.count { it.get() }
        return when {
            selected == 0 -> "[ ]"
            selected == visible.size -> "[x]"
            else -> "[-]"
        }
    }

    /** Toggles only matching types. The caller persists once after the whole operation. */
    fun toggle(category: String? = null): Boolean {
        if (!enabled) return false
        val visible = visible(category).filter { it.isSupported() && it.shouldDisplay() }
        if (visible.isEmpty()) return false
        val enabled = visible.any { !it.get() }
        var changed = false
        for (choice in visible) changed = choice.set(enabled, saveImmediately = false) || changed
        return changed
    }
}
