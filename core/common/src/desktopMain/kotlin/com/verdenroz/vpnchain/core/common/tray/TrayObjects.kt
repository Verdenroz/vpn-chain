package com.verdenroz.vpnchain.core.common.tray

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

internal class ItemObject(
    private val state: () -> TrayState,
    private val activate: () -> Unit,
) : StatusNotifierItem {
    override fun getObjectPath() = ITEM_PATH

    override fun Activate(x: Int, y: Int) = activate()
    override fun SecondaryActivate(x: Int, y: Int) = Unit
    override fun ContextMenu(x: Int, y: Int) = Unit
    override fun Scroll(delta: Int, orientation: String) = Unit

    override fun getCategory() = "ApplicationStatus"
    override fun getId() = "vpn-chain"
    override fun getTitle() = "VPN Chain"
    override fun getStatus() = "Active"
    override fun getWindowId() = 0
    override fun getIconName() = ""
    override fun getIconPixmap() = state().pixmaps.map { PixmapStruct(it.width, it.height, it.argb) }.toTypedArray()
    override fun getToolTip() = ToolTipStruct("", emptyList(), state().tooltip, "")
    override fun getItemIsMenu() = false
    override fun getMenu() = DBusPath(MENU_PATH)
}

internal class MenuObject(
    private val layout: () -> DBusMenuLayout,
    private val dispatch: (() -> Unit) -> Unit,
) : DBusMenu {
    override fun getObjectPath() = MENU_PATH

    override fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: Array<String>): ReplyPair<UInt32, LayoutNode> {
        val current = layout()
        val node = if (parentId == 0) {
            val children = if (recursionDepth == 0) emptyList() else current.children.map { Variant(it.toLayoutNode(), NODE_SIGNATURE) }
            LayoutNode(0, current.root.properties.asVariants(), children)
        } else {
            current.children.firstOrNull { it.id == parentId }?.toLayoutNode() ?: LayoutNode(parentId, emptyMap(), emptyList())
        }
        return ReplyPair(UInt32(current.revision.toLong()), node)
    }

    override fun GetGroupProperties(ids: IntArray, propertyNames: Array<String>): Array<GroupProperties> {
        val current = layout()
        val nodes = listOf(current.root) + current.children
        return nodes.filter { it.id in ids }.map { GroupProperties(it.id, it.properties.asVariants()) }.toTypedArray()
    }

    override fun GetProperty(id: Int, name: String): Variant<*> {
        val current = layout()
        val node = (listOf(current.root) + current.children).first { it.id == id }
        return Variant(node.properties.getValue(name))
    }

    override fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32) {
        dispatch { layout().dispatch(id, eventId) }
    }

    override fun EventGroup(events: Array<EventStruct>): IntArray {
        events.forEach { Event(it.id, it.eventId, it.data, it.timestamp) }
        return IntArray(0)
    }

    override fun AboutToShow(id: Int) = false

    override fun AboutToShowGroup(ids: IntArray) = ReplyPair(IntArray(0), IntArray(0))

    override fun getVersion() = UInt32(3)
    override fun getTextDirection() = "ltr"
    override fun getStatus() = "normal"
    override fun getIconThemePath() = emptyArray<String>()
}

private fun MenuNode.toLayoutNode() = LayoutNode(id, properties.asVariants(), emptyList())

private fun Map<String, Any>.asVariants(): Map<String, Variant<*>> = mapValues { Variant(it.value) }
