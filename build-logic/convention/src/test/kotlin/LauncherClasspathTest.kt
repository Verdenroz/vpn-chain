import java.io.File
import java.nio.file.Files
import java.util.jar.JarFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class LauncherClasspathTest {

    private val appDir: File = Files.createTempDirectory("launcher-classpath").toFile()

    @AfterTest
    fun cleanUp() {
        appDir.deleteRecursively()
    }

    private val jars = (1..95).map { "library-$it-0123456789abcdef0123456789abcdef.jar" }

    private fun writeCfg(entries: List<String> = jars.map { "\$APPDIR/$it" }): File =
        File(appDir, "vpn-chain.cfg").apply {
            writeText(
                buildString {
                    appendLine("[Application]")
                    appendLine("app.classpath=${entries.first()}")
                    appendLine("app.mainclass=com.example.MainKt")
                    entries.drop(1).forEach { appendLine("app.classpath=$it") }
                    appendLine()
                    appendLine("[JavaOptions]")
                    appendLine("java-options=-Dvpnchain.version=1.2.3")
                    appendLine("java-options=-Dskiko.library.path=\$APPDIR")
                }
            )
        }

    private fun manifestClassPath(): List<String> =
        JarFile(File(appDir, "vpn-chain-classpath.jar")).use {
            it.manifest.mainAttributes.getValue("Class-Path").split(" ")
        }

    @Test
    fun `classpath collapses to one entry and other lines keep their order`() {
        val cfg = writeCfg()

        collapseClasspath(appDir, "vpn-chain")

        assertEquals(
            listOf(
                "[Application]",
                "app.classpath=\$APPDIR/vpn-chain-classpath.jar",
                "app.mainclass=com.example.MainKt",
                "",
                "[JavaOptions]",
                "java-options=-Dvpnchain.version=1.2.3",
                "java-options=-Dskiko.library.path=\$APPDIR",
            ),
            cfg.readLines(),
        )
    }

    @Test
    fun `manifest lists the original jars in order`() {
        writeCfg()

        collapseClasspath(appDir, "vpn-chain")

        assertEquals(jars, manifestClassPath())
    }

    @Test
    fun `a second run changes nothing`() {
        val cfg = writeCfg()
        collapseClasspath(appDir, "vpn-chain")
        val cfgBefore = cfg.readBytes()
        val jarBefore = File(appDir, "vpn-chain-classpath.jar").readBytes()

        collapseClasspath(appDir, "vpn-chain")

        assertContentEquals(cfgBefore, cfg.readBytes())
        assertContentEquals(jarBefore, File(appDir, "vpn-chain-classpath.jar").readBytes())
        assertEquals(jars, manifestClassPath())
    }

    @Test
    fun `the jar is the same across builds`() {
        writeCfg()
        collapseClasspath(appDir, "vpn-chain")
        val first = File(appDir, "vpn-chain-classpath.jar").readBytes()
        writeCfg()
        Thread.sleep(1_100)

        collapseClasspath(appDir, "vpn-chain")

        assertContentEquals(first, File(appDir, "vpn-chain-classpath.jar").readBytes())
    }

    @Test
    fun `an entry outside the app directory is refused`() {
        writeCfg(listOf("\$APPDIR/a.jar", "/usr/share/java/b.jar"))

        val error = assertFailsWith<IllegalStateException> { collapseClasspath(appDir, "vpn-chain") }

        assertTrue("/usr/share/java/b.jar" in error.message.orEmpty())
    }

    @Test
    fun `a cfg still over budget fails and names its size`() {
        writeCfg()

        val error = assertFailsWith<IllegalStateException> {
            collapseClasspath(appDir, "vpn-chain", budgetBytes = 64)
        }

        assertTrue("64" in error.message.orEmpty())
        assertTrue("bytes" in error.message.orEmpty())
    }

    @Test
    fun `the budget counts APPDIR at its installed length`() {
        writeCfg()
        val raw = collapsedSizeWith(budgetBytes = Int.MAX_VALUE)

        assertFailsWith<IllegalStateException> { collapseClasspath(appDir, "vpn-chain", budgetBytes = raw + 1) }
    }

    private fun collapsedSizeWith(budgetBytes: Int): Int {
        collapseClasspath(appDir, "vpn-chain", budgetBytes)
        return File(appDir, "vpn-chain.cfg").readBytes().size
    }

    @Test
    fun `a jar name the manifest cannot carry is refused`() {
        writeCfg(listOf("\$APPDIR/a.jar", "\$APPDIR/foo bar.jar"))

        assertFailsWith<IllegalStateException> { collapseClasspath(appDir, "vpn-chain") }
    }

    @Test
    fun `a cfg without a classpath is left alone`() {
        val cfg = File(appDir, "vpn-chain.cfg").apply { writeText("[Application]\napp.mainmodule=m/com.example.Main\n") }

        collapseClasspath(appDir, "vpn-chain")

        assertEquals("[Application]\napp.mainmodule=m/com.example.Main\n", cfg.readText())
        assertTrue(!File(appDir, "vpn-chain-classpath.jar").exists())
    }

    @Test
    fun `a classpath jar without Class-Path names itself`() {
        writeCfg()
        collapseClasspath(appDir, "vpn-chain")
        java.util.jar.JarOutputStream(File(appDir, "vpn-chain-classpath.jar").outputStream()).close()

        val error = assertFailsWith<IllegalStateException> { collapseClasspath(appDir, "vpn-chain") }

        assertTrue("vpn-chain-classpath.jar" in error.message.orEmpty())
    }
}
