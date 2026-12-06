package com.verdenroz.vpnchain.core.common.tray

import kotlin.test.Test
import kotlin.test.assertEquals

class TrayBackendTest {

    @Test
    fun `linux with a watcher uses status notifier without asking awt`() {
        val backend = chooseBackend(linux = true, watcherPresent = { true }, awtSupported = { error("awt probed") })

        assertEquals(TrayBackend.StatusNotifier, backend)
    }

    @Test
    fun `linux without a watcher falls back to awt`() {
        assertEquals(TrayBackend.Awt, chooseBackend(true, { false }, { true }))
    }

    @Test
    fun `no watcher and no awt means none`() {
        assertEquals(TrayBackend.None, chooseBackend(true, { false }, { false }))
    }

    @Test
    fun `other platforms never ask for a watcher`() {
        val backend = chooseBackend(linux = false, watcherPresent = { error("watcher probed") }, awtSupported = { true })

        assertEquals(TrayBackend.Awt, backend)
    }
}
