package com.verdenroz.vpnchain.core.common.tray

import com.verdenroz.vpnchain.core.common.autostart.DesktopOs
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import org.freedesktop.dbus.connections.impl.DBusConnection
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

private const val PROBE_TIMEOUT_MS = 750L

/** Whether AWT can show a tray icon. On Wayland bars it can report true while nothing draws it. */
val awtTraySupported: Boolean by lazy { runCatching { java.awt.SystemTray.isSupported() }.getOrDefault(false) }

/**
 * Resolved once, lazily. A StatusNotifierWatcher on the session bus means a
 * bar will draw our item; the AWT tray is invisible there.
 */
val trayBackend: TrayBackend by lazy {
    chooseBackend(
        linux = DesktopOs.current() == DesktopOs.Linux,
        watcherPresent = ::watcherOnSessionBus,
        awtSupported = { awtTraySupported },
    )
}

private fun watcherOnSessionBus(): Boolean {
    val answer = CompletableFuture<Boolean>()
    val probe = AtomicReference<DBusConnection?>()
    thread(isDaemon = true, name = "tray-probe") {
        try {
            val bus = DBusConnectionBuilder.forSessionBus().withShared(false).build()
            probe.set(bus)
            answer.complete(
                bus.getRemoteObject("org.freedesktop.DBus", "/org/freedesktop/DBus", DBus::class.java).NameHasOwner(WATCHER_NAME),
            )
        } catch (_: Exception) {
            answer.complete(false)
        } finally {
            probe.get()?.close()
        }
    }
    return runCatching { answer.get(PROBE_TIMEOUT_MS, TimeUnit.MILLISECONDS) }.getOrElse {
        probe.get()?.close()
        false
    }
}
