package com.verdenroz.vpnchain.core.common

// The jpackage launcher treats a process carrying this as its own re-exec and skips the JVM arguments.
private const val JPACKAGE_LAUNCHER_ENV = "_JPACKAGE_LAUNCHER"

/** [parentEnv] minus the jpackage launcher marker, for a child that starts the launcher afresh. */
fun jpackageChildEnvironment(parentEnv: Map<String, String> = System.getenv()): Map<String, String> =
    parentEnv - JPACKAGE_LAUNCHER_ENV
