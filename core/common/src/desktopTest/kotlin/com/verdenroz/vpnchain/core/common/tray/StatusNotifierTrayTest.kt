package com.verdenroz.vpnchain.core.common.tray

import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Item
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Separator
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.freedesktop.dbus.bin.EmbeddedDBusDaemon
import org.freedesktop.dbus.connections.impl.DBusConnection
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus
import org.freedesktop.dbus.interfaces.Properties
import org.freedesktop.dbus.types.UInt32
import org.freedesktop.dbus.types.Variant

class StatusNotifierTrayTest {

    private val dir = Files.createTempDirectory("sni-test")
    private val address = "unix:path=${dir.resolve("bus")}"
    private val daemon = EmbeddedDBusDaemon("$address,listen=true")
    private val connections = mutableListOf<DBusConnection>()
    private val clicks = CopyOnWriteArrayList<String>()
    private val activations = AtomicInteger()
    private val tray = StatusNotifierTray(dispatch = { it() }, onActivate = { activations.incrementAndGet() }, connect = ::connect)

    private fun connect(): DBusConnection =
        DBusConnectionBuilder.forAddress(address).withShared(false).build().also(connections::add)

    @BeforeTest
    fun startBus() = daemon.startInBackgroundAndWait(10_000)

    @AfterTest
    fun stopBus() {
        tray.close()
        connections.forEach { runCatching { it.close() } }
        daemon.close()
        dir.toFile().deleteRecursively()
    }

    private class FakeWatcher(val registered: CopyOnWriteArrayList<String>) : StatusNotifierWatcher {
        override fun RegisterStatusNotifierItem(service: String) {
            registered += service
        }

        override fun getObjectPath() = "/StatusNotifierWatcher"
    }

    private fun startWatcher(registered: CopyOnWriteArrayList<String>): DBusConnection {
        val bus = connect()
        bus.requestBusName(WATCHER_NAME)
        bus.exportObject("/StatusNotifierWatcher", FakeWatcher(registered))
        return bus
    }

    private fun item(name: String) = connect().getRemoteObject(name, "/StatusNotifierItem", StatusNotifierItem::class.java)

    private fun menu(name: String) = connect().getRemoteObject(name, "/MenuBar", DBusMenu::class.java)

    private fun itemName() = "org.kde.StatusNotifierItem-${ProcessHandle.current().pid()}-1"

    private fun entries() = listOf(
        Item("Open") { clicks += "Open" },
        Item("Quit") { clicks += "Quit" },
        Separator,
    )

    private fun awaitTrue(what: String, condition: () -> Boolean) {
        val deadline = System.nanoTime() + 5_000_000_000L
        while (!condition()) {
            check(System.nanoTime() < deadline) { "timed out waiting for $what" }
            Thread.sleep(20)
        }
    }

    @Test
    fun `start registers the item name with the watcher`() {
        val registered = CopyOnWriteArrayList<String>()
        startWatcher(registered)

        tray.start()

        awaitTrue("registration") { registered.isNotEmpty() }
        assertEquals(itemName(), registered.single())
    }

    @Test
    fun `a restarted watcher gets the item registered again`() {
        val first = CopyOnWriteArrayList<String>()
        val watcher = startWatcher(first)
        tray.start()
        awaitTrue("first registration") { first.isNotEmpty() }
        watcher.close()

        val second = CopyOnWriteArrayList<String>()
        startWatcher(second)

        awaitTrue("second registration") { second.isNotEmpty() }
    }

    @Test
    fun `activate runs onActivate through dispatch`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()

        item(itemName()).Activate(0, 0)

        awaitTrue("activation") { activations.get() == 1 }
    }

    @Test
    fun `get layout returns the labels in order`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()
        tray.update(emptyList(), "tip", entries())

        val reply = menu(itemName()).GetLayout(0, -1, emptyArray())

        val labels = reply.second.children.map { child ->
            val node = child.value as Array<*>
            @Suppress("UNCHECKED_CAST")
            (node[1] as Map<String, Variant<*>>)["label"]?.value
        }
        assertEquals(listOf("Open", "Quit", null), labels)
    }

    @Test
    fun `clicked event runs the item click`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()
        tray.update(emptyList(), "tip", entries())

        menu(itemName()).Event(2, "clicked", Variant(0), UInt32(0))

        awaitTrue("click") { clicks.isNotEmpty() }
        assertEquals(listOf("Quit"), clicks.toList())
    }

    @Test
    fun `tooltip update emits the signal and the property follows`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()
        tray.update(emptyList(), "before", entries())
        val listener = connect()
        val signals = AtomicInteger()
        listener.addSigHandler(StatusNotifierItem.NewToolTip::class.java) { signals.incrementAndGet() }

        tray.update(emptyList(), "after", entries())

        awaitTrue("NewToolTip") { signals.get() == 1 }
        val props = listener.getRemoteObject(itemName(), "/StatusNotifierItem", Properties::class.java)
        val tooltip = props.Get<Array<Any?>>("org.kde.StatusNotifierItem", "ToolTip")
        assertEquals("after", tooltip[2])
    }

    @Test
    fun `an unchanged update emits no signals`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()
        tray.update(emptyList(), "same", entries())
        val listener = connect()
        val signals = AtomicInteger()
        listener.addSigHandler(StatusNotifierItem.NewToolTip::class.java) { signals.incrementAndGet() }
        listener.addSigHandler(DBusMenu.LayoutUpdated::class.java) { signals.incrementAndGet() }

        tray.update(emptyList(), "same", entries())
        Thread.sleep(300)

        assertEquals(0, signals.get())
    }

    @Test
    fun `close drops the bus name`() {
        startWatcher(CopyOnWriteArrayList())
        tray.start()
        val probe = connect().getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus::class.java)
        assertTrue(probe.NameHasOwner(itemName()))

        tray.close()

        awaitTrue("name release") { !probe.NameHasOwner(itemName()) }
        assertFalse(probe.NameHasOwner(itemName()))
    }
}
