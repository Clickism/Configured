/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import dev.kikugie.stonecutter.build.StonecutterBuildExtension
import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.kotlin.dsl.findByType
import org.gradle.kotlin.dsl.getByType
import javax.inject.Inject

abstract class ConfiguredPublishingExtension @Inject constructor(
    private val project: Project,
    private val publication: MavenPublication
) {
    var artifactId: String
        get() = publication.artifactId
        set(value) {
            publication.artifactId = value
            project.extensions.findByType<BasePluginExtension>()?.archivesName?.set(value)
        }

    abstract val name: Property<String>
    abstract val description: Property<String>
}

val ALL_LOADERS = listOf("fabric", "neoforge", "paper")

val Project.sc: StonecutterBuildExtension
    get() = extensions.getByType<StonecutterBuildExtension>()

fun Project.prop(name: String): String = property(name).toString()

val Project.minecraftVersion: String
    get() = sc.current.version

val Project.adapterLoader: String
    get() = sc.current.project.substringAfterLast('-')

val Project.adapterJavaVersion: Int
    get() = when {
        sc.current.parsed >= "26.1" -> 25
        sc.current.parsed >= "1.20.5" -> 21
        else -> 17
    }

val Project.loaderDisplayName: String
    get() = when (adapterLoader) {
        "fabric" -> "Fabric"
        "neoforge" -> "NeoForge"
        "paper" -> "Paper"
        else -> error("Unknown command adapter loader: $adapterLoader")
    }
