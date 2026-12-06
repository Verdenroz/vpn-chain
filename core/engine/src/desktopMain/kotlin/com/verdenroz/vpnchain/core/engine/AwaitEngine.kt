package com.verdenroz.vpnchain.core.engine

import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

/**
 * Retries [connect] while a freshly started app brings its engine up, giving up after
 * [timeout] or as soon as the app's process has exited ([exitCode] is non-null).
 * A failure other than [EngineUnavailableException] is not retried.
 */
fun <T> awaitEngine(
    connect: () -> T,
    exitCode: () -> Int?,
    timeout: Duration,
    clock: TimeSource = TimeSource.Monotonic,
    sleep: (Duration) -> Unit = { Thread.sleep(it.inWholeMilliseconds) },
): T {
    val deadline = clock.markNow() + timeout
    while (true) {
        val exited = exitCode()
        try {
            return connect()
        } catch (e: EngineUnavailableException) {
            if (exited != null) throw IOException("vpn-chain exited with code $exited before its engine came up", e)
            if (deadline.hasPassedNow()) throw IOException("vpn-chain didn't come up within ${timeout.inWholeSeconds}s", e)
            sleep(RETRY_PAUSE)
        }
    }
}

private val RETRY_PAUSE = 100.milliseconds
