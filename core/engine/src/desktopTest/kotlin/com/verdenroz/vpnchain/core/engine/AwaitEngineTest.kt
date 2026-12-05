package com.verdenroz.vpnchain.core.engine

import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class AwaitEngineTest {
    private val clock = TestTimeSource()
    private var slept = Duration.ZERO
    private val sleep: (Duration) -> Unit = {
        slept += it
        clock += it
    }
    private val refusal = EngineUnavailableException(Path.of("/run/vpn-chain/control.sock"), IOException("refused"))

    @Test
    fun `three refusals then success returns the client`() {
        var attempts = 0
        val client = awaitEngine(
            connect = { if (++attempts <= 3) throw refusal else "engine" },
            exitCode = { null },
            timeout = 30.seconds,
            clock = clock,
            sleep = sleep,
        )

        assertEquals("engine", client)
        assertEquals(4, attempts)
        assertEquals(300.milliseconds, slept)
    }

    @Test
    fun `a child that exited fails at once naming its code`() {
        var attempts = 0
        val failure = assertFailsWith<IOException> {
            awaitEngine<String>(connect = { attempts++; throw refusal }, exitCode = { 1 }, timeout = 30.seconds, clock = clock, sleep = sleep)
        }

        assertTrue("code 1" in failure.message!!, failure.message)
        assertEquals(1, attempts)
        assertEquals(Duration.ZERO, slept)
    }

    @Test
    fun `a child that never brings the engine up times out on the clock`() {
        val failure = assertFailsWith<IOException> {
            awaitEngine<String>(connect = { throw refusal }, exitCode = { null }, timeout = 30.seconds, clock = clock, sleep = sleep)
        }

        assertTrue("30s" in failure.message!!, failure.message)
        assertEquals(30.seconds, slept)
    }

    @Test
    fun `a failure other than a missing engine is not retried`() {
        assertFailsWith<EngineVersionException> {
            awaitEngine<String>(connect = { throw EngineVersionException("old") }, exitCode = { null }, timeout = 30.seconds, clock = clock, sleep = sleep)
        }
    }
}
