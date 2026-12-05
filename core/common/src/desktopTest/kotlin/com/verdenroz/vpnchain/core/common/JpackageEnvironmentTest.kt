package com.verdenroz.vpnchain.core.common

import kotlin.test.Test
import kotlin.test.assertEquals

class JpackageEnvironmentTest {

    @Test
    fun `the launcher marker is dropped and the rest kept`() {
        val env = mapOf("HOME" to "/h", "_JPACKAGE_LAUNCHER" to "1", "DISPLAY" to ":0")

        assertEquals(mapOf("HOME" to "/h", "DISPLAY" to ":0"), jpackageChildEnvironment(env))
    }
}
