package com.verdenroz.vpnchain.core.common.tray

import com.verdenroz.vpnchain.core.common.autostart.DesktopOs
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import org.freedesktop.dbus.connections.impl.DBusConnectionBuilder
import org.freedesktop.dbus.interfaces.DBus

enum class TrayBackend { StatusNotifier, Awt, None }

internal fun chooseBackend(
    linux: Boolean,
    watcherPresent: () -> Boolean,
    awtSupported: () -> Boolean,
): TrayBackend = when {
    linux && watcherPresent() -> TrayBackend.StatusNotifier
    awtSupported() -> TrayBackend.Awt
    else -> TrayBackend.None
}

internal const val WATCHER_NAME = "org.kde.StatusNotifierWatcher"

private const val PROBE_TIMEOUT_MS = 2_000L

/**
 * Resolved once, lazily. A StatusNotifierWatcher on the session bus means a
 * bar will draw our item; the AWT tray is invisible there.
 */
val trayBackend: TrayBackend by lazy {
    chooseBackend(
        linux = DesktopOs.current() == DesktopOs.Linux,
        watcherPresent = ::watcherOnSessionBus,
        awtSupported = { runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false) },
    )
}

private fun watcherOnSessionBus(): Boolean = runCatching {
    CompletableFuture.supplyAsync {
        DBusConnectionBuilder.forSessionBus().withShared(false).build().use { bus ->
            bus.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus::class.java)
                .NameHasOwner(WATCHER_NAME)
        }
    }.get(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
}.getOrDefault(false)
