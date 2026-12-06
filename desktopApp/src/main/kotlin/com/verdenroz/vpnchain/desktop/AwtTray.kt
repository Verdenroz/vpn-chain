package com.verdenroz.vpnchain.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.window.ApplicationScope
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.rememberTrayState
import com.verdenroz.vpnchain.core.common.tray.TrayMenuEntry
import com.verdenroz.vpnchain.core.model.TunnelState

@Composable
internal fun ApplicationScope.AwtTray(
    state: TunnelState,
    tooltip: String,
    entries: List<TrayMenuEntry>,
    onActivate: () -> Unit,
) {
    Tray(
        state = rememberTrayState(),
        icon = remember(state) { TrayLamp(state) },
        tooltip = tooltip,
        onAction = onActivate,
        menu = {
            entries.forEach { entry ->
                when (entry) {
                    is TrayMenuEntry.Item -> Item(entry.label, enabled = entry.enabled, onClick = entry.onClick)
                    TrayMenuEntry.Separator -> Separator()
                }
            }
        },
    )
}
