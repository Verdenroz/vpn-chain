package com.verdenroz.vpnchain.desktop

import com.verdenroz.vpnchain.desktop.cli.runCli
import kotlin.system.exitProcess

internal enum class EntryMode { Gui, BackgroundGui, Cli }

internal fun entryMode(args: List<String>): EntryMode = when (args) {
    emptyList<String>() -> EntryMode.Gui
    listOf("--background") -> EntryMode.BackgroundGui
    else -> EntryMode.Cli
}

// Kept apart from the window code so the CLI path never loads a Compose or Koin class.
fun main(args: Array<String>) {
    when (entryMode(args.asList())) {
        EntryMode.Gui -> runGui()
        EntryMode.BackgroundGui -> runGui(background = true)
        EntryMode.Cli -> exitProcess(runCli(args.asList()))
    }
}
