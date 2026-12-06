package com.verdenroz.vpnchain.core.common

import com.verdenroz.vpnchain.core.common.tray.TrayBackend
import com.verdenroz.vpnchain.core.common.tray.trayBackend

actual val systemTrayAvailable: Boolean get() = trayBackend != TrayBackend.None
