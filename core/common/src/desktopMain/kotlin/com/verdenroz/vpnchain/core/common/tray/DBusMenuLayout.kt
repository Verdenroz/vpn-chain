package com.verdenroz.vpnchain.core.common.tray

import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Item
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Separator

internal data class MenuNode(val id: Int, val properties: Map<String, Any>)

/**
 * A flat com.canonical.dbusmenu tree: a submenu root (id 0) over the entries,
 * numbered 1..n in order.
 */
internal class DBusMenuLayout(
    private val entries: List<TrayMenuEntry>,
    val revision: Int = 1,
) {
    val root = MenuNode(0, mapOf("children-display" to "submenu"))

    val children: List<MenuNode> = entries.mapIndexed { index, entry -> MenuNode(index + 1, entry.properties()) }

    /** Bumped only when what a bar renders differs, so stats-driven updates never make it refetch. */
    fun revisionFor(next: List<TrayMenuEntry>): Int =
        if (next.map(::shape) == entries.map(::shape)) revision else revision + 1

    val nodes: List<MenuNode> = listOf(root) + children

    fun node(id: Int): MenuNode? = nodes.firstOrNull { it.id == id }

    /** Resolved at receipt so a later menu change cannot redirect the click. */
    fun clickFor(id: Int, eventId: String): (() -> Unit)? =
        if (eventId == "clicked") (entries.getOrNull(id - 1) as? Item)?.onClick else null

    fun dispatch(id: Int, eventId: String) {
        clickFor(id, eventId)?.invoke()
    }

    private fun shape(entry: TrayMenuEntry): Any = if (entry is Item) entry.label to entry.enabled else Separator
}

private fun TrayMenuEntry.properties(): Map<String, Any> = when (this) {
    Separator -> mapOf("type" to "separator")
    is Item -> if (enabled) mapOf("label" to label) else mapOf("label" to label, "enabled" to false)
}
