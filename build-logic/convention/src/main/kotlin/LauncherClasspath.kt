import java.io.File
import java.util.jar.Attributes
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.jar.Manifest

private const val CLASSPATH_KEY = "app.classpath="
private const val APPDIR_PREFIX = "\$APPDIR/"
private val SAFE_JAR_NAME = Regex("[A-Za-z0-9._+-]+\\.jar")

/**
 * Replaces the `app.classpath` lines of a jpackage app image's launcher config with one
 * manifest-only jar whose `Class-Path` lists the same jars in the same order.
 *
 * The Linux jpackage launcher hands its config from a child process to the parent over a
 * pipe and segfaults in `setenv` when one read returns less than the whole buffer
 * (JDK-8380085, fixed in JDK 27). A cfg of a few hundred bytes always fits one read.
 *
 * @param appDir the image's `lib/app` directory
 * @param budgetBytes the largest cfg allowed after collapsing, with `$APPDIR` expanded to the
 *   installed path as the launcher expands it before the pipe write
 */
fun collapseClasspath(appDir: File, packageName: String, budgetBytes: Int = 4096) {
    val cfg = File(appDir, "$packageName.cfg")
    val classpathJar = "$packageName-classpath.jar"
    val lines = cfg.readLines()
    val entries = lines.filter { it.startsWith(CLASSPATH_KEY) }.map { it.removePrefix(CLASSPATH_KEY) }
    if (entries.isEmpty()) return
    val jars = when (entries) {
        listOf(APPDIR_PREFIX + classpathJar) -> manifestClassPath(File(appDir, classpathJar))
        else -> entries.map(::appDirJar)
    }

    val collapsed = collapsedLines(lines, APPDIR_PREFIX + classpathJar).joinToString("\n", postfix = "\n")
    val size = collapsed.replace("\$APPDIR", "/opt/$packageName/lib/app").toByteArray().size
    check(size < budgetBytes) {
        "$packageName.cfg is $size bytes installed after collapsing its classpath, " +
            "not under the $budgetBytes-byte budget"
    }
    writeManifestJar(File(appDir, classpathJar), jars)
    cfg.writeText(collapsed)
}

private fun appDirJar(entry: String): String {
    val name = entry.removePrefix(APPDIR_PREFIX)
    check(entry.startsWith(APPDIR_PREFIX) && SAFE_JAR_NAME.matches(name)) {
        "classpath entry $entry is not a plainly named jar directly under \$APPDIR"
    }
    return name
}

private fun collapsedLines(lines: List<String>, classpathEntry: String): List<String> {
    val first = lines.indexOfFirst { it.startsWith(CLASSPATH_KEY) }
    return lines.filterIndexed { i, line -> i == first || !line.startsWith(CLASSPATH_KEY) }
        .map { if (it.startsWith(CLASSPATH_KEY)) CLASSPATH_KEY + classpathEntry else it }
}

private fun manifestClassPath(jar: File): List<String> {
    val classPath = JarFile(jar).use { it.manifest?.mainAttributes?.getValue(Attributes.Name.CLASS_PATH) }
    checkNotNull(classPath) { "$jar has no Class-Path; delete the app image and build it again" }
    return classPath.split(" ")
}

private fun writeManifestJar(jar: File, classPath: List<String>) {
    val manifest = Manifest().apply {
        mainAttributes[Attributes.Name.MANIFEST_VERSION] = "1.0"
        mainAttributes[Attributes.Name.CLASS_PATH] = classPath.joinToString(" ")
    }
    JarOutputStream(jar.outputStream()).use { out ->
        out.putNextEntry(JarEntry(JarFile.MANIFEST_NAME).apply { time = 0L })
        manifest.write(out)
        out.closeEntry()
    }
}
