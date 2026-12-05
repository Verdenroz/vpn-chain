package com.verdenroz.vpnchain.desktop.cli

import com.verdenroz.vpnchain.core.common.appVersion
import com.verdenroz.vpnchain.core.common.jpackageChildEnvironment
import com.verdenroz.vpnchain.core.engine.EngineClient
import com.verdenroz.vpnchain.core.engine.awaitEngine
import java.io.File
import java.io.IOException
import java.nio.file.Path
import kotlin.time.Duration.Companion.seconds

internal fun startsEngine(command: Command): Boolean =
    command is Command.Up || command is Command.Use || command == Command.List

/** Why the app can't be started from here, or null when it can. */
internal fun startRefusal(appPath: String?, linux: Boolean, env: Map<String, String>): String? = when {
    appPath == null -> "this build can't start the app by itself; run ./gradlew :desktopApp:run"
    linux && "DISPLAY" !in env && "WAYLAND_DISPLAY" !in env ->
        "no display to start vpn-chain on; open VPN Chain from a desktop session"
    else -> null
}

internal fun launchCommand(
    appPath: String,
    linux: Boolean,
    env: Map<String, String>,
    hasSetsid: Boolean,
): ProcessBuilder {
    val command = if (linux && hasSetsid) listOf("setsid", appPath, BACKGROUND_FLAG) else listOf(appPath, BACKGROUND_FLAG)
    return ProcessBuilder(command)
        .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
        .redirectError(ProcessBuilder.Redirect.DISCARD)
        .apply {
            environment().apply {
                clear()
                putAll(jpackageChildEnvironment(env))
            }
        }
}

/** Starts the app hidden and waits for its engine to take connections. */
internal fun startEngine(socket: Path): EngineClient {
    val appPath = System.getProperty("jpackage.app-path")
    val linux = System.getProperty("os.name").startsWith("Linux")
    val env = System.getenv()
    startRefusal(appPath, linux, env)?.let { throw IOException(it) }
    val child = launchCommand(appPath!!, linux, env, hasSetsid = onPath("setsid")).start()
    return awaitEngine(
        connect = { EngineClient.connect(socket, appVersion) },
        exitCode = { if (child.isAlive) null else child.exitValue() },
        timeout = START_TIMEOUT,
    )
}

private fun onPath(program: String): Boolean =
    System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, program).canExecute() }

private const val BACKGROUND_FLAG = "--background"
private val START_TIMEOUT = 30.seconds
