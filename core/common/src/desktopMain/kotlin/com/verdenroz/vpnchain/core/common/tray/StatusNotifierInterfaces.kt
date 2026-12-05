@file:Suppress("FunctionName")

package com.verdenroz.vpnchain.core.common.tray

import org.freedesktop.dbus.DBusPath
import org.freedesktop.dbus.Struct
import org.freedesktop.dbus.Tuple
import org.freedesktop.dbus.annotations.DBusBoundProperty
import org.freedesktop.dbus.annotations.DBusInterfaceName
import org.freedesktop.dbus.annotations.Position
import org.freedesktop.dbus.interfaces.DBusInterface
import org.freedesktop.dbus.messages.DBusSignal
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

internal const val NODE_SIGNATURE = "(ia{sv}av)"

@JvmSuppressWildcards
@DBusInterfaceName("org.kde.StatusNotifierItem")
internal interface StatusNotifierItem : DBusInterface {
    fun Activate(x: Int, y: Int)
    fun SecondaryActivate(x: Int, y: Int)
    fun ContextMenu(x: Int, y: Int)
    fun Scroll(delta: Int, orientation: String)

    @DBusBoundProperty fun getCategory(): String
    @DBusBoundProperty fun getId(): String
    @DBusBoundProperty fun getTitle(): String
    @DBusBoundProperty fun getStatus(): String
    @DBusBoundProperty fun getWindowId(): Int
    @DBusBoundProperty fun getIconName(): String
    @DBusBoundProperty fun getIconPixmap(): Array<PixmapStruct>
    @DBusBoundProperty fun getToolTip(): ToolTipStruct
    @DBusBoundProperty fun getItemIsMenu(): Boolean
    @DBusBoundProperty fun getMenu(): DBusPath

    class NewIcon(path: String) : DBusSignal(path)
    class NewToolTip(path: String) : DBusSignal(path)
}

@JvmSuppressWildcards
@DBusInterfaceName("org.kde.StatusNotifierWatcher")
internal interface StatusNotifierWatcher : DBusInterface {
    fun RegisterStatusNotifierItem(service: String)
}

@JvmSuppressWildcards
@DBusInterfaceName("com.canonical.dbusmenu")
internal interface DBusMenu : DBusInterface {
    fun GetLayout(parentId: Int, recursionDepth: Int, propertyNames: Array<String>): ReplyPair<UInt32, LayoutNode>
    fun GetGroupProperties(ids: IntArray, propertyNames: Array<String>): Array<GroupProperties>
    fun GetProperty(id: Int, name: String): Variant<*>
    fun Event(id: Int, eventId: String, data: Variant<*>, timestamp: UInt32)
    fun EventGroup(events: Array<EventStruct>): IntArray
    fun AboutToShow(id: Int): Boolean
    fun AboutToShowGroup(ids: IntArray): ReplyPair<IntArray, IntArray>

    @DBusBoundProperty fun getVersion(): UInt32
    @DBusBoundProperty fun getTextDirection(): String
    @DBusBoundProperty fun getStatus(): String
    @DBusBoundProperty fun getIconThemePath(): Array<String>

    class LayoutUpdated(path: String, revision: UInt32, parent: Int) : DBusSignal(path, revision, parent)
}

internal class PixmapStruct(
    @field:Position(0) @JvmField val width: Int,
    @field:Position(1) @JvmField val height: Int,
    @field:Position(2) @JvmField val bytes: ByteArray,
) : Struct()

internal class ToolTipStruct(
    @field:Position(0) @JvmField val iconName: String,
    @field:Position(1) @JvmField val icons: List<PixmapStruct>,
    @field:Position(2) @JvmField val title: String,
    @field:Position(3) @JvmField val description: String,
) : Struct()

internal class LayoutNode(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val properties: Map<String, Variant<*>>,
    @field:Position(2) @JvmField val children: List<Variant<*>>,
) : Struct()

internal class GroupProperties(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val properties: Map<String, Variant<*>>,
) : Struct()

internal class EventStruct(
    @field:Position(0) @JvmField val id: Int,
    @field:Position(1) @JvmField val eventId: String,
    @field:Position(2) @JvmField val data: Variant<*>,
    @field:Position(3) @JvmField val timestamp: UInt32,
) : Struct()

/** dbus-java only marshals a multi-value reply from a generic Tuple subclass. */
internal class ReplyPair<A, B>(
    @field:Position(0) @JvmField val first: A,
    @field:Position(1) @JvmField val second: B,
) : Tuple()
