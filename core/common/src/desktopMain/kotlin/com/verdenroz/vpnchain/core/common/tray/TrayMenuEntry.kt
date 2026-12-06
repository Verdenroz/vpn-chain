package com.verdenroz.vpnchain.core.common.tray

/** One row of a tray menu. */
sealed interface TrayMenuEntry {
    data class Item(
        val label: String,
        val enabled: Boolean = true,
        val onClick: () -> Unit,
    ) : TrayMenuEntry

    data object Separator : TrayMenuEntry
}
