package com.verdenroz.vpnchain.desktop

import com.verdenroz.vpnchain.core.common.tray.TrayBackend
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Item
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Separator
import com.verdenroz.vpnchain.core.model.ChainStatus
import com.verdenroz.vpnchain.core.model.TunnelState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TrayMenuTest {

    private val calls = mutableListOf<String>()

    private val labels = TrayLabels(
        open = "Open",
        connect = "Connect",
        disconnect = "Disconnect",
        cancel = "Cancel",
        unblock = "Unblock",
        quit = "Quit",
    )

    private val actions = TrayActions(
        open = { calls += "open" },
        connect = { calls += "connect" },
        disconnect = { calls += "disconnect" },
        quit = { calls += "quit" },
    )

    private fun menu(status: ChainStatus) = trayMenu(status, labels, actions)

    private fun List<TrayMenuEntry>.shape() = map { if (it is Item) it.label else "-" }

    @Test
    fun `disconnected offers open connect separator quit`() {
        assertEquals(listOf("Open", "Connect", "-", "Quit"), menu(ChainStatus()).shape())
    }

    @Test
    fun `connected offers disconnect`() {
        assertEquals("Disconnect", menu(ChainStatus(state = TunnelState.Connected)).shape()[1])
    }

    @Test
    fun `connecting offers cancel`() {
        assertEquals("Cancel", menu(ChainStatus(state = TunnelState.Connecting)).shape()[1])
    }

    @Test
    fun `error offers connect`() {
        assertEquals("Connect", menu(ChainStatus(state = TunnelState.Error)).shape()[1])
    }

    @Test
    fun `blocked while down inserts unblock before the separator`() {
        val entries = menu(ChainStatus(state = TunnelState.Error, networkBlocked = true))

        assertEquals(listOf("Open", "Connect", "Unblock", "-", "Quit"), entries.shape())
        (entries[2] as Item).onClick()
        assertEquals(listOf("disconnect"), calls)
    }

    @Test
    fun `the toggle item connects when down and disconnects when up`() {
        (menu(ChainStatus())[1] as Item).onClick()
        (menu(ChainStatus(state = TunnelState.Connecting))[1] as Item).onClick()

        assertEquals(listOf("connect", "disconnect"), calls)
    }

    @Test
    fun `separator is a separator`() {
        assertEquals(Separator, menu(ChainStatus())[2])
    }

    @Test
    fun `hide on close needs the setting and a tray`() {
        assertFalse(hideOnClose(closeToTray = true, backend = TrayBackend.None, registered = true))
        assertTrue(hideOnClose(closeToTray = true, backend = TrayBackend.StatusNotifier, registered = true))
        assertTrue(hideOnClose(closeToTray = true, backend = TrayBackend.Awt, registered = false))
        assertFalse(hideOnClose(closeToTray = false, backend = TrayBackend.StatusNotifier, registered = true))
    }

    @Test
    fun `an unregistered status notifier item does not hide the window`() {
        assertFalse(hideOnClose(closeToTray = true, backend = TrayBackend.StatusNotifier, registered = false))
    }

    @Test
    fun `a failed status notifier start falls back to awt, then to none`() {
        val sni = TrayBackend.StatusNotifier

        assertEquals(sni, fallbackBackend(sni, statusNotifierFailed = false, awtSupported = true))
        assertEquals(TrayBackend.Awt, fallbackBackend(sni, statusNotifierFailed = true, awtSupported = true))
        assertEquals(TrayBackend.None, fallbackBackend(sni, statusNotifierFailed = true, awtSupported = false))
        assertEquals(TrayBackend.Awt, fallbackBackend(TrayBackend.Awt, statusNotifierFailed = true, awtSupported = false))
    }
}
