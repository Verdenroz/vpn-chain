package com.verdenroz.vpnchain.core.domain

import com.verdenroz.vpnchain.core.data.ChainRepository
import com.verdenroz.vpnchain.core.data.ConnectivityRepository
import com.verdenroz.vpnchain.core.data.ProfileRepository
import com.verdenroz.vpnchain.core.data.SettingsRepository
import com.verdenroz.vpnchain.core.model.ChainProfile
import com.verdenroz.vpnchain.core.model.ChainStatus
import com.verdenroz.vpnchain.core.model.DnsFilter
import com.verdenroz.vpnchain.core.model.SavedProfile
import com.verdenroz.vpnchain.core.model.WireGuardEntry
import com.verdenroz.vpnchain.core.model.SessionStats
import com.verdenroz.vpnchain.core.model.ThemeConfig
import com.verdenroz.vpnchain.core.model.TunnelState
import com.verdenroz.vpnchain.core.model.UserSettings
import com.verdenroz.vpnchain.core.model.WarpMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChainSupervisorTest {

    @Test
    fun `connects on launch when the setting is on and a profile exists`() = runTest {
        val world = SupervisorWorld(this, settings = settings(autoConnectOnLaunch = true))

        world.run()
        advanceTimeBy(SETTLE_MS)

        assertEquals(1, world.chain.connectCalls)
    }

    @Test
    fun `does not connect on launch without a profile`() = runTest {
        val world = SupervisorWorld(this, settings = settings(autoConnectOnLaunch = true))
        world.profiles.stored.value = null

        world.run()
        advanceTimeBy(SETTLE_MS)

        assertEquals(0, world.chain.connectCalls)
    }

    @Test
    fun `does not connect on launch when the setting is off`() = runTest {
        val world = SupervisorWorld(this, settings = settings(autoConnectOnLaunch = false))

        world.run()
        advanceTimeBy(SETTLE_MS)

        assertEquals(0, world.chain.connectCalls)
    }

    @Test
    fun `a launch that does not resume neither connects nor redials a saved intent`() = runTest {
        val world = SupervisorWorld(this, settings = settings(autoConnectOnLaunch = true))
        world.chain.connectionIntent.value = true

        world.run(resume = false)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.connectCalls)
        assertEquals(0, world.chain.reconnectCalls)
    }

    @Test
    fun `a launch that resumes redials a saved intent`() = runTest {
        val world = SupervisorWorld(this)
        world.chain.connectionIntent.value = true

        world.run()
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + SETTLE_MS)

        assertEquals(1, world.chain.reconnectCalls)
    }

    @Test
    fun `a launch that does not resume still supervises a connection made later`() = runTest {
        val world = SupervisorWorld(this)
        world.run(resume = false)
        advanceTimeBy(SETTLE_MS)

        world.chain.connect()
        advanceTimeBy(SETTLE_MS)
        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + SETTLE_MS)

        assertEquals(1, world.chain.reconnectCalls)
    }

    @Test
    fun `reconnects after an unexpected drop while the user wants to be connected`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + SETTLE_MS)

        assertEquals(1, world.chain.reconnectCalls)
    }

    /**
     * The whole point of tracking intent separately: a user-initiated
     * disconnect leaves the tunnel down, and reconnecting them would make the
     * disconnect button useless.
     */
    @Test
    fun `does not reconnect after the user disconnects`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = false
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Disconnected)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.reconnectCalls)
    }

    /**
     * The Android notification's Disconnect key clears intent a moment after the
     * tunnel is already down, so the check that has to hold is the one after the
     * backoff — not the one that entered it.
     */
    @Test
    fun `abandons a pending retry when the user disconnects mid-backoff`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Disconnected)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) / 2)
        world.chain.connectionIntent.value = false
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.reconnectCalls)
    }

    @Test
    fun `does not reconnect when auto-reconnect is switched off`() = runTest {
        val world = SupervisorWorld(
            this,
            settings = settings(autoReconnect = false),
            initialState = TunnelState.Connected,
        )
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.reconnectCalls)
    }

    @Test
    fun `backs off further after each failed attempt`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)

        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + 1)
        assertEquals(1, world.chain.reconnectCalls)

        // Still only one retry partway into the second, longer backoff.
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(2) / 2)
        assertEquals(1, world.chain.reconnectCalls)

        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(2))
        assertEquals(2, world.chain.reconnectCalls)
    }

    @Test
    fun `starts over from the base delay after a successful reconnect`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + 1)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(2) + 1)
        assertEquals(2, world.chain.reconnectCalls)

        world.chain.emit(TunnelState.Connected)
        advanceTimeBy(SETTLE_MS)
        world.chain.emit(TunnelState.Error)

        // Base delay again: had the counter not reset, this would still be
        // waiting out attempt 3's much longer backoff.
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + 1)
        assertEquals(3, world.chain.reconnectCalls)
    }

    /**
     * A tunnel that dropped because the Wi-Fi went away should come back when
     * the Wi-Fi does, not after the remaining backoff.
     */
    @Test
    fun `retries immediately when the network comes back mid-backoff`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.network.reachable.value = false
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) / 4)
        assertEquals(0, world.chain.reconnectCalls, "backoff should not have elapsed yet")

        world.network.reachable.value = true
        advanceTimeBy(10)

        assertEquals(1, world.chain.reconnectCalls, "network return should short-circuit the backoff")
    }

    /**
     * A Wi-Fi to cellular handover never leaves `online` — both links are usable
     * across it — so the only thing that says "every socket the last attempt made
     * is bound to a link that is gone" is the handover itself.
     */
    @Test
    fun `retries immediately when the link changes under a backoff`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) / 4)
        assertEquals(0, world.chain.reconnectCalls, "backoff should not have elapsed yet")

        world.network.handovers.emit(Unit)
        advanceTimeBy(10)

        assertEquals(1, world.chain.reconnectCalls, "a handover should short-circuit the backoff")
    }

    /**
     * Measured on a device: an attempt with no link to dial on still holds the
     * tunnel's wake lock until its readiness check times out — longer than the
     * capped backoff, so an outage kept the CPU awake continuously. Waiting
     * costs nothing, because the link returning already ends a backoff early.
     */
    @Test
    fun `does not dial while there is no link to dial on`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.network.reachable.value = false
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS * 4)

        assertEquals(0, world.chain.reconnectCalls, "an offline attempt can only burn battery")
    }

    /** The cap exists so a link that never reports usable can't stall retries forever. */
    @Test
    fun `dials anyway once the offline wait is capped out`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.network.reachable.value = false
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(OFFLINE_WAIT_CAP_MS + ReconnectPolicy.MAX_DELAY_MS)

        assertTrue(world.chain.reconnectCalls > 0, "the cap has to release the attempt")
    }

    /**
     * Android holds its VpnService in the foreground across a drop so a retry is
     * possible at all. When none is coming, something has to let go — otherwise
     * the user keeps a notification promising a reconnect that will never happen.
     */
    @Test
    fun `releases the tunnel after a drop it will not retry`() = runTest {
        val world = SupervisorWorld(
            this,
            settings = settings(autoReconnect = false),
            initialState = TunnelState.Connected,
        )
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(SETTLE_MS)

        assertEquals(1, world.chain.releaseCalls)
    }

    @Test
    fun `holds the tunnel while a retry is still coming`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.chain.reconnectKeepsFailing = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS * 2)

        assertEquals(0, world.chain.releaseCalls, "a chain still being retried must stay held")
    }

    @Test
    fun `slows down to a steady interval once attempts keep carrying nothing`() = runTest {
        val world = silentWorld()
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(SILENT_RETRIES_MS)
        assertEquals(ReconnectState.CutOff, world.supervisor.state.value)
        val attempts = world.chain.reconnectCalls
        advanceTimeBy(CUT_OFF_RETRY_MS * 3 + SETTLE_MS)

        assertEquals(3, attempts)
        assertEquals(attempts + 3, world.chain.reconnectCalls, "one retry per slow interval")
        assertEquals(ReconnectState.CutOff, world.supervisor.state.value)
        assertEquals(0, world.chain.releaseCalls, "the tunnel stays held while retries continue")
    }

    @Test
    fun `a success after the cut-off state clears it`() = runTest {
        val world = silentWorld()
        world.run()
        advanceTimeBy(SETTLE_MS)
        world.chain.emit(TunnelState.Error)
        advanceTimeBy(SILENT_RETRIES_MS)
        assertEquals(ReconnectState.CutOff, world.supervisor.state.value)

        world.chain.reconnectKeepsFailing = false
        advanceTimeBy(CUT_OFF_RETRY_MS + SETTLE_MS)

        assertEquals(ReconnectState.Idle, world.supervisor.state.value)
        assertEquals(TunnelState.Connected, world.chain.currentState())
    }

    @Test
    fun `keeps reconnecting while the link is down`() = runTest {
        val world = silentWorld()
        world.network.reachable.value = false
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(OFFLINE_WAIT_CAP_MS * 8)

        assertTrue(world.chain.reconnectCalls > 3, "an outage has to keep retrying")
        assertNotEquals(ReconnectState.CutOff, world.supervisor.state.value)
    }

    @Test
    fun `a recovery before the last attempt leaves no cut-off behind`() = runTest {
        val world = silentWorld()
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + ReconnectPolicy.delayForAttemptMillis(2) + SETTLE_MS)
        assertEquals(2, world.chain.reconnectCalls)
        world.chain.reconnectKeepsFailing = false
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(3) + SETTLE_MS)

        assertEquals(ReconnectState.Idle, world.supervisor.state.value)

        world.chain.reconnectKeepsFailing = true
        world.chain.emit(TunnelState.Error)
        advanceTimeBy(ReconnectPolicy.delayForAttemptMillis(1) + ReconnectPolicy.delayForAttemptMillis(2) + SETTLE_MS)
        assertNotEquals(ReconnectState.CutOff, world.supervisor.state.value, "the count starts over after a recovery")
    }

    @Test
    fun `a cut-off clears when the connection is replaced`() = runTest {
        val world = silentWorld()
        world.run()
        advanceTimeBy(SETTLE_MS)
        world.chain.emit(TunnelState.Error)
        advanceTimeBy(SILENT_RETRIES_MS)
        assertEquals(ReconnectState.CutOff, world.supervisor.state.value)

        world.profiles.stored.value = null
        advanceTimeBy(SETTLE_MS)

        assertEquals(ReconnectState.Idle, world.supervisor.state.value)
    }

    @Test
    fun `leaves a connecting tunnel alone`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Connecting)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.reconnectCalls)
    }

    @Test
    fun `a connection switch that stays connecting starts no retry`() = runTest {
        val world = SupervisorWorld(this, initialState = TunnelState.Connected)
        world.chain.connectionIntent.value = true
        world.run()
        advanceTimeBy(SETTLE_MS)

        world.chain.emit(TunnelState.Connecting)
        advanceTimeBy(SWITCH_MS)
        world.chain.emit(TunnelState.Connected)
        advanceTimeBy(ReconnectPolicy.MAX_DELAY_MS)

        assertEquals(0, world.chain.reconnectCalls)
    }

}

/** Long enough for three silent attempts and the backoffs between them. */
private val SILENT_RETRIES_MS = ReconnectPolicy.delayForAttemptMillis(1) +
    ReconnectPolicy.delayForAttemptMillis(2) +
    ReconnectPolicy.delayForAttemptMillis(3) +
    SETTLE_MS

private fun TestScope.silentWorld(): SupervisorWorld {
    val world = SupervisorWorld(this, initialState = TunnelState.Connected)
    world.chain.connectionIntent.value = true
    world.chain.reconnectKeepsFailing = true
    world.chain.failsSilently = true
    return world
}

/** Long enough for a switch to tear down one relay and dial the next. */
private const val SWITCH_MS = 5_000L

/** Enough virtual time for the supervisor's non-delayed work to run. */
private const val SETTLE_MS = 100L

/** Mirrors ChainSupervisor's own cap on waiting for a link. */
private const val OFFLINE_WAIT_CAP_MS = 5 * 60 * 1000L

/** Mirrors ChainSupervisor's own slow retry interval. */
private const val CUT_OFF_RETRY_MS = 2 * 60 * 1000L

private fun settings(
    autoConnectOnLaunch: Boolean = false,
    autoReconnect: Boolean = true,
) = UserSettings(
    themeConfig = ThemeConfig.FOLLOW_SYSTEM,
    autoConnectOnLaunch = autoConnectOnLaunch,
    autoReconnect = autoReconnect,
)

private val SUPERVISED_RELAY = ChainProfile(
    vpsIp = "203.0.113.10",
    vlessUuid = "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0",
    realityPublicKey = "key",
    shortId = "ab",
)

private val SUPERVISED_PROFILE = SavedProfile(id = "a", name = "a", relay = SUPERVISED_RELAY)

private class SupervisorWorld(
    private val scope: TestScope,
    settings: UserSettings = settings(),
    initialState: TunnelState = TunnelState.Disconnected,
) {
    val chain = FakeChainRepository(initialState)
    val profiles = FakeProfileRepository()
    val settingsRepo = FakeSettingsRepository(settings)
    val network = FakeConnectivity()

    val supervisor = ChainSupervisor(
        chain = chain,
        profiles = profiles,
        settings = settingsRepo,
        network = network,
        now = { scope.testScheduler.currentTime },
    )

    /** backgroundScope so the supervisor's endless retry loop is torn down with the test. */
    fun run(resume: Boolean = true) {
        scope.backgroundScope.launch { supervisor.run(resume) }
    }
}

private class FakeChainRepository(initialState: TunnelState) : ChainRepository {
    private val statusFlow = MutableStateFlow(ChainStatus(state = initialState))
    override val status: Flow<ChainStatus> = statusFlow
    override val connectionIntent = MutableStateFlow(false)
    override val stats = MutableStateFlow(SessionStats())
    override val killSwitchGuidanceSupported = false
    override val alwaysOnDetected = MutableStateFlow(false)
    override fun openSystemVpnSettings() = Unit

    var connectCalls = 0
    var reconnectCalls = 0
    var releaseCalls = 0
    var reconnectKeepsFailing = false
    var failsSilently = false

    fun currentState() = statusFlow.value.state

    fun emit(state: TunnelState) {
        statusFlow.value = statusFlow.value.copy(state = state)
    }

    override suspend fun connect(): Result<Unit> {
        connectCalls++
        connectionIntent.value = true
        emit(TunnelState.Connected)
        return Result.success(Unit)
    }

    override suspend fun reconnect(): Result<Unit> {
        reconnectCalls++
        if (reconnectKeepsFailing) {
            // A failed attempt leaves the tunnel where it was: still down, and
            // with no new status emission for the supervisor to react to.
            statusFlow.value = statusFlow.value.copy(state = TunnelState.Error, carriedNothing = failsSilently)
            return Result.failure(IllegalStateException("still down"))
        }
        emit(TunnelState.Connected)
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        connectionIntent.value = false
        emit(TunnelState.Disconnected)
    }

    override suspend fun release() {
        releaseCalls++
        emit(TunnelState.Disconnected)
    }
}

private class FakeProfileRepository : ProfileRepository {
    val stored = MutableStateFlow<SavedProfile?>(SUPERVISED_PROFILE)
    override val profile: Flow<SavedProfile?> = stored
    override val profiles: Flow<List<SavedProfile>> = MutableStateFlow(emptyList())
    override val activeProfileId: Flow<String?> = MutableStateFlow(null)
    override suspend fun saveRelay(relay: ChainProfile) = Unit
    override suspend fun setEntryHop(entry: WireGuardEntry?) = Result.success(Unit)
    override suspend fun setDeviceExit(exit: WireGuardEntry?) = Result.success(Unit)
    override suspend fun save(relay: ChainProfile, entryHop: WireGuardEntry?) = Unit
    override suspend fun add(name: String, relay: ChainProfile?, wireGuard: WireGuardEntry?) = "id"
    override suspend fun rename(id: String, name: String) = Unit
    override suspend fun delete(id: String) = Unit
    override suspend fun setActive(id: String) = Unit
    override suspend fun clear() = Unit
    override suspend fun importFromSecretsEnv(text: String, activate: Boolean) = Result.success(SUPERVISED_RELAY)
    override suspend fun importWireGuardConf(text: String, intoActive: Boolean, activate: Boolean) =
        Result.failure<WireGuardEntry>(IllegalStateException("not used"))
}

private class FakeSettingsRepository(value: UserSettings) : SettingsRepository {
    val state = MutableStateFlow(value)
    override val settings: Flow<UserSettings> = state
    override suspend fun setThemeConfig(themeConfig: ThemeConfig) = Unit
    override suspend fun setSystemWideTun(enabled: Boolean) = Unit
    override suspend fun setKillSwitchEnabled(enabled: Boolean) = Unit
    override suspend fun setAllowLocalNetworks(enabled: Boolean) = Unit
    override suspend fun setDnsFilter(filter: DnsFilter) = Unit
    override suspend fun setEntryHopEnabled(enabled: Boolean) = Unit
    override suspend fun setWarpMode(mode: WarpMode) = Unit
    override suspend fun setLearnBlockedSites(enabled: Boolean) = Unit
    override suspend fun setFailOpen(enabled: Boolean) = Unit
    override suspend fun setAutoConnectOnLaunch(enabled: Boolean) = Unit
    override suspend fun setAutoReconnect(enabled: Boolean) = Unit

    override suspend fun setConnectionLog(enabled: Boolean) = Unit
    override suspend fun setCloseToTray(enabled: Boolean) = Unit
    override val autostartSupported = false
    override suspend fun setAutoStartOnLogin(enabled: Boolean) = Result.success(Unit)
}

private class FakeConnectivity : ConnectivityRepository {
    val reachable = MutableStateFlow(true)
    val handovers = MutableSharedFlow<Unit>()
    override val online: Flow<Boolean> = reachable
    override val linkChanges: Flow<Unit> = handovers
}
