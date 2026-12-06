import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.withType
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.compose.desktop.application.tasks.AbstractJPackageTask

/**
 * Collapses the launcher classpath of every Linux app image the desktop app builds; see
 * [collapseClasspath]. Installers are built from these images, so every package gets it.
 * Other hosts lay the image out differently and their launchers don't share the bug.
 */
class DesktopAppConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        if (!System.getProperty("os.name").lowercase().contains("linux")) return
        tasks.withType<AbstractJPackageTask>().configureEach {
            if (targetFormat != TargetFormat.AppImage) return@configureEach
            val destination = destinationDir
            val name = packageName
            doLast {
                collapseClasspath(destination.get().asFile.resolve("${name.get()}/lib/app"), name.get())
            }
        }
    }
}
