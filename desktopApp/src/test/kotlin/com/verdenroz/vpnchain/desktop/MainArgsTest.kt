package com.verdenroz.vpnchain.desktop

import kotlin.test.Test
import kotlin.test.assertEquals

class MainArgsTest {

    @Test
    fun `no arguments open the window`() {
        assertEquals(EntryMode.Gui, entryMode(emptyList()))
    }

    @Test
    fun `background alone starts the hidden app`() {
        assertEquals(EntryMode.BackgroundGui, entryMode(listOf("--background")))
    }

    @Test
    fun `anything else is the command line`() {
        assertEquals(EntryMode.Cli, entryMode(listOf("--background", "up")))
        assertEquals(EntryMode.Cli, entryMode(listOf("up")))
    }
}
