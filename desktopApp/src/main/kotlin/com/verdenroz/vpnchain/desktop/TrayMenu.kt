package com.verdenroz.vpnchain.desktop

import com.verdenroz.vpnchain.core.common.tray.TrayBackend
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Item
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry.Separator
import com.verdenroz.vpnchain.core.model.ChainStatus
import com.verdenroz.vpnchain.core.model.TunnelState
import com.verdenroz.vpnchain.desktop.generated.resources.Res
import com.verdenroz.vpnchain.desktop.generated.resources.tray_tooltip_connected
import com.verdenroz.vpnchain.desktop.generated.resources.tray_tooltip_connecting
import com.verdenroz.vpnchain.desktop.generated.resources.tray_tooltip_disconnected
import com.verdenroz.vpnchain.desktop.generated.resources.tray_tooltip_error
import org.jetbrains.compose.resources.StringResource

internal data class TrayLabels(
    val open: String,
    val connect: String,
    val disconnect: String,
    val cancel: String,
    val unblock: String,
    val quit: String,
)

internal data class TrayActions(
    val open: () -> Unit,
    val connect: () -> Unit,
    val disconnect: () -> Unit,
    val quit: () -> Unit,
)

internal fun trayMenu(status: ChainStatus, labels: TrayLabels, actions: TrayActions): List<TrayMenuEntry> {
    val toggle = when (status.state) {
        TunnelState.Connected -> Item(labels.disconnect, onClick = actions.disconnect)
        // The kill switch can already be up while connecting, and Cancel has to reach it.
        TunnelState.Connecting -> Item(labels.cancel, onClick = actions.disconnect)
        TunnelState.Disconnected, TunnelState.Error -> Item(labels.connect, onClick = actions.connect)
    }
    return buildList {
        add(Item(labels.open, onClick = actions.open))
        add(toggle)
        if (status.blockedWhileDown) add(Item(labels.unblock, onClick = actions.disconnect))
        add(Separator)
        add(Item(labels.quit, onClick = actions.quit))
    }
}

internal fun tooltipFor(state: TunnelState): StringResource = when (state) {
    TunnelState.Connected -> Res.string.tray_tooltip_connected
    TunnelState.Connecting -> Res.string.tray_tooltip_connecting
    TunnelState.Error -> Res.string.tray_tooltip_error
    TunnelState.Disconnected -> Res.string.tray_tooltip_disconnected
}

internal fun fallbackBackend(probed: TrayBackend, statusNotifierFailed: Boolean, awtSupported: Boolean): TrayBackend = when {
    probed != TrayBackend.StatusNotifier || !statusNotifierFailed -> probed
    awtSupported -> TrayBackend.Awt
    else -> TrayBackend.None
}

// Hiding the window without a tray to restore it from would leave a
// running VPN with no way to reach it.
internal fun hideOnClose(closeToTray: Boolean, backend: TrayBackend, registered: Boolean): Boolean = closeToTray && when (backend) {
    TrayBackend.StatusNotifier -> registered
    TrayBackend.Awt -> true
    TrayBackend.None -> false
}
