package com.verdenroz.vpnchain.core.common.tray

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

private val MENU_DEFAULTS = mapOf<String, Any>("enabled" to true, "visible" to true, "type" to "standard", "label" to "")

/**
 * dbus-java answers Properties.Get from the bare property value, which strict
 * clients reject; an implementation of Properties itself gets called instead
 * and can return the variant the spec requires.
 */
internal abstract class PropertyObject : Properties {
    protected abstract fun properties(): Map<String, Variant<*>>

    @Suppress("UNCHECKED_CAST")
    override fun <A> Get(interfaceName: String, propertyName: String): A = properties().getValue(propertyName) as A

    override fun <A> Set(interfaceName: String, propertyName: String, value: A) = Unit

    override fun GetAll(interfaceName: String): Map<String, Variant<*>> = properties()
}

internal class ItemObject(
    private val state: () -> TrayState,
    private val activate: () -> Unit,
) : PropertyObject(), StatusNotifierItem {
    override fun getObjectPath() = ITEM_PATH

    override fun Activate(x: Int, y: Int) = activate()
    override fun SecondaryActivate(x: Int, y: Int) = Unit
    override fun ContextMenu(x: Int, y: Int) = Unit
    override fun Scroll(delta: Int, orientation: String) = Unit

    override fun properties(): Map<String, Variant<*>> {
        val current = state()
        val pixmaps = current.pixmaps.map { PixmapStruct(it.width, it.height, it.argb) }.toTypedArray()
        return mapOf(
            "Category" to Variant("ApplicationStatus"),
            "Id" to Variant("vpn-chain"),
            "Title" to Variant("VPN Chain"),
            "Status" to Variant("Active"),
            "WindowId" to Variant(0),
            "IconName" to Variant(""),
            "IconPixmap" to Variant(pixmaps, "a(iiay)"),
            "ToolTip" to Variant(ToolTipStruct("", emptyList(), current.tooltip, ""), "(sa(iiay)ss)"),
            "ItemIsMenu" to Variant(false),
            "Menu" to Variant(DBusPath(MENU_PATH)),
        )
    }
}

internal class MenuObject(
    private val layout: () -> DBusMenuLayout,
    private val dispatch: (() -> Unit) -> Unit,
) : PropertyObject(), DBusMenu {
    override fun getObjectPath() = MENU_PATH

    override fun properties(): Map<String, Variant<*>> = mapOf(
        "Version" to Variant(UInt32(3)),
        "TextDirection" to Variant("ltr"),
        "Status" to Variant("normal"),
        "IconThemePath" to Variant(emptyArray<String>()),
    )

    override fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: Array<String>): ReplyPair<UInt32, LayoutNode> {
        val current = layout()
        val node = if (parentId == 0) {
            val children = if (recursionDepth == 0) emptyList() else current.children.map { Variant(it.toLayoutNode(), NODE_SIGNATURE) }
            LayoutNode(0, current.root.properties.asVariants(), children)
        } else {
            current.node(parentId)?.toLayoutNode() ?: LayoutNode(parentId, emptyMap(), emptyList())
        }
        return ReplyPair(UInt32(current.revision.toLong()), node)
    }

    override fun GetGroupProperties(ids: IntArray, propertyNames: Array<String>): Array<GroupProperties> =
        layout().nodes
            .filter { ids.isEmpty() || it.id in ids }
            .map { node ->
                val wanted = node.properties.filterKeys { propertyNames.isEmpty() || it in propertyNames }
                GroupProperties(node.id, wanted.asVariants())
            }
            .toTypedArray()

    override fun GetProperty(id: Int, name: String): Variant<*> =
        Variant(layout().node(id)?.properties?.get(name) ?: MENU_DEFAULTS[name] ?: "")

    override fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32) {
        val click = layout().clickFor(id, eventId) ?: return
        dispatch(click)
    }

    override fun EventGroup(events: Array<EventStruct>): IntArray {
        events.forEach { Event(it.id, it.eventId, it.data, it.timestamp) }
        return IntArray(0)
    }

    override fun AboutToShow(id: Int) = false

    override fun AboutToShowGroup(ids: IntArray) = ReplyPair(IntArray(0), IntArray(0))
}

private fun MenuNode.toLayoutNode() = LayoutNode(id, properties.asVariants(), emptyList())

private fun Map<String, Any>.asVariants(): Map<String, Variant<*>> = mapValues { Variant(it.value) }
