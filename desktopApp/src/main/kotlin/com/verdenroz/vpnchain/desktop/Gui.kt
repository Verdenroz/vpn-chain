package com.verdenroz.vpnchain.desktop

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.verdenroz.vpnchain.app.VpnChainApp
import com.verdenroz.vpnchain.app.di.engineModules
import com.verdenroz.vpnchain.app.di.uiModules
import com.verdenroz.vpnchain.core.common.appVersion
import com.verdenroz.vpnchain.core.common.tray.TrayBackend
import com.verdenroz.vpnchain.core.common.tray.awtTraySupported
import com.verdenroz.vpnchain.core.common.tray.trayBackend
import com.verdenroz.vpnchain.core.data.ChainRepository
import com.verdenroz.vpnchain.core.data.SettingsRepository
import com.verdenroz.vpnchain.core.engine.EnginePaths
import com.verdenroz.vpnchain.core.engine.WindowRequests
import com.verdenroz.vpnchain.core.engine.claimOrHandOff
import com.verdenroz.vpnchain.core.engine.di.controlServerModule
import com.verdenroz.vpnchain.core.engine.di.startHostedEngine
import com.verdenroz.vpnchain.core.logging.createPlatformLogger
import com.verdenroz.vpnchain.core.model.ChainStatus
import com.verdenroz.vpnchain.core.model.UserSettings
import com.verdenroz.vpnchain.desktop.generated.resources.Res
import com.verdenroz.vpnchain.desktop.generated.resources.app_icon
import com.verdenroz.vpnchain.desktop.generated.resources.tray_cancel
import com.verdenroz.vpnchain.desktop.generated.resources.tray_connect
import com.verdenroz.vpnchain.desktop.generated.resources.tray_disconnect
import com.verdenroz.vpnchain.desktop.generated.resources.tray_open
import com.verdenroz.vpnchain.desktop.generated.resources.tray_quit
import com.verdenroz.vpnchain.desktop.generated.resources.tray_unblock_network
import com.verdenroz.vpnchain.desktop.generated.resources.window_title
import kotlin.system.exitProcess
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.core.context.startKoin

internal fun runGui(background: Boolean = false) {
    // Before any UI or engine exists: a second copy must never drive the shared relay unit.
    val lock = claimOrHandOff(EnginePaths.system(), appVersion, createPlatformLogger(), show = !background) ?: exitProcess(0)
    installShutdownWatchdog()
    // Resolved from the Koin instance directly rather than through Compose
    // locals: this runs outside any KoinApplication composition.
    val koin = startKoin { modules(engineModules + controlServerModule + uiModules) }.koin
    startHostedEngine(koin, lock, resume = !background, onUnserved = { if (background) exitProcess(1) })
    val backend = trayBackend
    application {
        val chain = remember { koin.get<ChainRepository>() }
        val settingsRepository = remember { koin.get<SettingsRepository>() }
        val scope = rememberCoroutineScope()

        val status by chain.status.collectAsState(ChainStatus())
        val settings by settingsRepository.settings.collectAsState(UserSettings())

        // The window can be closed while the chain keeps running, so the tray —
        // not the window — owns the app's lifetime from here on.
        var windowVisible by remember { mutableStateOf(!(background && backend != TrayBackend.None)) }
        var raiseCount by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            koin.get<WindowRequests>().requests.collect {
                windowVisible = true
                raiseCount++
            }
        }
        val labels = TrayLabels(
            open = stringResource(Res.string.tray_open),
            connect = stringResource(Res.string.tray_connect),
            disconnect = stringResource(Res.string.tray_disconnect),
            cancel = stringResource(Res.string.tray_cancel),
            unblock = stringResource(Res.string.tray_unblock_network),
            quit = stringResource(Res.string.tray_quit),
        )
        var quitPrompt by remember { mutableStateOf(false) }
        val quit = { if (status.networkBlocked) quitPrompt = true else exitApplication() }
        // The same repository calls the buttons make, so the tray never drives the tunnel by a second path.
        val actions = TrayActions(
            open = { windowVisible = true },
            connect = { scope.launch { chain.connect() } },
            disconnect = { scope.launch { chain.disconnect() } },
            quit = quit,
        )
        val entries = trayMenu(status, labels, actions)
        val tooltip = stringResource(tooltipFor(status.state))
        var sniRegistered by remember { mutableStateOf(false) }
        var sniFailed by remember { mutableStateOf(false) }
        val activeBackend = fallbackBackend(backend, sniFailed, awtTraySupported)
        val hideWindow = hideOnClose(settings.closeToTray, activeBackend, sniRegistered)

        LaunchedEffect(activeBackend) {
            if (activeBackend == TrayBackend.None) windowVisible = true
        }

        when (activeBackend) {
            TrayBackend.StatusNotifier -> SniTray(
                state = status.state,
                tooltip = tooltip,
                entries = entries,
                onActivate = { windowVisible = true },
                onRegistered = {
                    sniRegistered = it
                    if (!it) windowVisible = true
                },
                onStartFailed = { sniFailed = true },
            )
            TrayBackend.Awt -> AwtTray(status.state, tooltip, entries) { windowVisible = true }
            TrayBackend.None -> Unit
        }

        if (windowVisible) {
            Window(
                onCloseRequest = {
                    if (hideWindow) windowVisible = false else quit()
                },
                title = stringResource(Res.string.window_title),
                icon = painterResource(Res.drawable.app_icon),
            ) {
                LaunchedEffect(raiseCount) { window.toFront() }
                VpnChainApp()
            }
        }

        if (quitPrompt) {
            QuitPrompt(
                themeConfig = settings.themeConfig,
                onUnblockAndQuit = {
                    scope.launch {
                        chain.disconnect()
                        exitApplication()
                    }
                },
                onQuit = ::exitApplication,
                onStay = { quitPrompt = false },
            )
        }
    }
}
