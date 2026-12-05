package com.verdenroz.vpnchain.core.common.tray

import java.util.concurrent.atomic.AtomicReference
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.types.UInt32

internal const val ITEM_PATH = "/StatusNotifierItem"
internal const val MENU_PATH = "/MenuBar"

internal data class TrayState(
    val pixmaps: List<IconPixmap>,
    val tooltip: String,
    val layout: DBusMenuLayout,
)

/**
 * A StatusNotifierItem with a DBusMenu, exported on the session bus. It knows
 * nothing about tunnel state: callers push pixmaps, a tooltip and menu
 * entries through [update]. Every callback from the bus goes through
 * [dispatch] so UI code never runs on a D-Bus thread.
 */
class StatusNotifierTray internal constructor(
    private val dispatch: (() -> Unit) -> Unit,
    private val onActivate: () -> Unit,
    private val connect: () -> DBusConnection,
) : AutoCloseable {

    constructor(dispatch: (() -> Unit) -> Unit, onActivate: () -> Unit) :
        this(dispatch, onActivate, { DBusConnectionBuilder.forSessionBus().withShared(false).build() })

    private val state = AtomicReference(TrayState(emptyList(), "", DBusMenuLayout(emptyList())))
    private val busName = "org.kde.StatusNotifierItem-${ProcessHandle.current().pid()}-1"
    private var connection: DBusConnection? = null
    private var watcherSubscription: AutoCloseable? = null

    fun start() {
        val bus = connect()
        connection = bus
        bus.requestBusName(busName)
        bus.exportObject(ITEM_PATH, ItemObject({ state.get() }, { dispatch(onActivate) }))
        bus.exportObject(MENU_PATH, MenuObject({ state.get().layout }, dispatch))
        watcherSubscription = bus.addSigHandler(DBus.NameOwnerChanged::class.java) { changed ->
            if (changed.name == WATCHER_NAME && changed.newOwner.isNotEmpty()) register(bus)
        }
        register(bus)
    }

    fun update(pixmaps: List<IconPixmap>, tooltip: String, entries: List<TrayMenuEntry>) {
        val old = state.get()
        val revision = old.layout.revisionFor(entries)
        val next = TrayState(pixmaps, tooltip, DBusMenuLayout(entries, revision))
        state.set(next)
        val bus = connection ?: return
        if (next.pixmaps != old.pixmaps) bus.sendMessage(StatusNotifierItem.NewIcon(ITEM_PATH))
        if (next.tooltip != old.tooltip) bus.sendMessage(StatusNotifierItem.NewToolTip(ITEM_PATH))
        if (revision != old.layout.revision) bus.sendMessage(DBusMenu.LayoutUpdated(MENU_PATH, UInt32(revision.toLong()), 0))
    }

    override fun close() {
        val bus = connection ?: return
        connection = null
        watcherSubscription?.close()
        bus.close()
    }

    // The watcher can vanish between the backend probe and now; its next appearance re-registers.
    private fun register(bus: DBusConnection) {
        runCatching {
            bus.getRemoteObject(WATCHER_NAME, "/StatusNotifierWatcher", StatusNotifierWatcher::class.java)
                .RegisterStatusNotifierItem(busName)
        }
    }
}
