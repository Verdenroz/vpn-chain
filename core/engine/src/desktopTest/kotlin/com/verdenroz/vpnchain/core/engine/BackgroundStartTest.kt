package com.verdenroz.vpnchain.core.engine

import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.io.path.deleteRecursively
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

class BackgroundStartTest {
    private val root: Path = Files.createTempDirectory("background-start")
    private val paths = EnginePaths(runtimeDir = root.resolve("run/vpn-chain"), configDir = root.resolve("config"))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val locksHeld = AtomicInteger()

    @AfterTest
    fun tearDown() {
        scope.cancel()
        @OptIn(kotlin.io.path.ExperimentalPathApi::class)
        root.deleteRecursively()
    }

    private fun spawnBackgroundApp(): CompletableFuture<Int> {
        val exit = CompletableFuture<Int>()
        thread {
            Thread.sleep(300)
            claimOrHandOff(paths, "1.2.3", SilentLogger, show = false)?.let { lock ->
                locksHeld.incrementAndGet()
                val handler = handlerOver(FakeChainRepository(), FakeProfileRepository(emptyList()), FakeLogRepository())
                ControlServer(handler, paths, "1.2.3", scope, SilentLogger).start(lock)
            }
            exit.complete(0)
        }
        return exit
    }

    private fun startAndCall(): Reply {
        val exit = spawnBackgroundApp()
        val client = awaitEngine(
            connect = { EngineClient.connect(paths.socket, "1.2.3") },
            exitCode = { if (exit.isDone) exit.get() else null },
            timeout = 10.seconds,
        )
        return client.use { it.call(Request.Down) }
    }

    @Test
    fun `two commands starting the app at once share one engine`() {
        val replies = List(2) { CompletableFuture.supplyAsync(::startAndCall) }

        assertEquals(listOf(Reply.Ok, Reply.Ok), replies.map { it.get() })
        assertEquals(1, locksHeld.get())
    }
}
