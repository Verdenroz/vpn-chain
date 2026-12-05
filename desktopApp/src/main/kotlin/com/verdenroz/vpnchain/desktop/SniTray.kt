package com.verdenroz.vpnchain.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import com.verdenroz.vpnchain.core.common.tray.StatusNotifierTray
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry
import com.verdenroz.vpnchain.core.common.tray.toPixmap
import com.verdenroz.vpnchain.core.model.TunnelState
import javax.swing.SwingUtilities
import kotlinx.coroutines.awaitCancellation

private val PIXMAP_SIZES = listOf(16, 22, 24, 32, 48)

@Composable
internal fun SniTray(
    state: TunnelState,
    tooltip: String,
    entries: List<TrayMenuEntry>,
    onActivate: () -> Unit,
    onRegistered: (Boolean) -> Unit,
    onStartFailed: () -> Unit,
) {
    val activate by rememberUpdatedState(onActivate)
    val registered by rememberUpdatedState(onRegistered)
    val tray = remember {
        StatusNotifierTray(
            dispatch = { SwingUtilities.invokeLater(it) },
            onActivate = { activate() },
            onRegistered = { registered(it) },
        )
    }
    val pixmaps = remember(state) { PIXMAP_SIZES.map { TrayLamp(state).toBufferedImage(it).toPixmap() } }

    DisposableEffect(tray) {
        try {
            tray.start()
        } catch (_: Exception) {
            onStartFailed()
        }
        onDispose(tray::close)
    }
    LaunchedEffect(pixmaps, tooltip, entries) { tray.update(pixmaps, tooltip, entries) }
    // Like Tray, this composable alone keeps the application alive once the window is hidden.
    LaunchedEffect(Unit) { awaitCancellation() }
}
