package com.verdenroz.vpnchain.desktop.cli

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EngineStarterTest {
    private val app = "/opt/vpn-chain/bin/vpn-chain"
    private val display = mapOf("DISPLAY" to ":0")

    @Test
    fun `up use and list start the app`() {
        assertTrue(startsEngine(Command.Up(null, wait = true)))
        assertTrue(startsEngine(Command.Use("Home")))
        assertTrue(startsEngine(Command.List))
    }

    @Test
    fun `down status and logs never start it`() {
        assertFalse(startsEngine(Command.Down))
        assertFalse(startsEngine(Command.Status(watch = false)))
        assertFalse(startsEngine(Command.Logs(null)))
    }

    @Test
    fun `linux launches detached in its own session without the jpackage marker`() {
        val env = display + mapOf("HOME" to "/h", "_JPACKAGE_LAUNCHER" to "1")
        val launch = launchCommand(app, linux = true, env = env, hasSetsid = true)

        assertEquals(listOf("setsid", app, "--background"), launch.command())
        assertEquals(display + mapOf("HOME" to "/h"), launch.environment().toMap())
    }

    @Test
    fun `without setsid the app launches directly`() {
        assertEquals(listOf(app, "--background"), launchCommand(app, linux = true, env = display, hasSetsid = false).command())
        assertEquals(listOf(app, "--background"), launchCommand(app, linux = false, env = emptyMap(), hasSetsid = true).command())
    }

    @Test
    fun `a source build is told how to run the app`() {
        val reason = startRefusal(appPath = null, linux = true, env = display)

        assertTrue("./gradlew :desktopApp:run" in reason!!, reason)
    }

    @Test
    fun `linux without a display refuses`() {
        assertTrue("X display" in startRefusal(app, linux = true, env = emptyMap())!!)
        assertTrue("X display" in startRefusal(app, linux = true, env = mapOf("WAYLAND_DISPLAY" to "wayland-0"))!!)
        assertNull(startRefusal(app, linux = true, env = display))
    }

    @Test
    fun `macos needs no display variable`() {
        assertNull(startRefusal(app, linux = false, env = emptyMap()))
    }
}
