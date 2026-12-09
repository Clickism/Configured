/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import org.gradle.api.Project
import org.gradle.api.plugins.BasePluginExtension
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.provider.Property
import org.gradle.api.publish.maven.MavenPublication
import org.gradle.api.tasks.SourceSetContainer
import org.gradle.api.tasks.Sync
import org.gradle.api.tasks.TaskContainer
import org.gradle.jvm.toolchain.JavaLanguageVersion
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.findByType
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.named
import org.gradle.kotlin.dsl.register
import org.gradle.language.jvm.tasks.ProcessResources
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

abstract class ConfiguredModExtension @Inject constructor(
    private val tasks: TaskContainer
) {
    fun expandResources(vararg patterns: String, properties: Map<String, Any>) {
        tasks.named<ProcessResources>("processResources") {
            inputs.properties(properties)
            filesMatching(patterns.toList()) {
                expand(properties)
            }
        }
    }
}

abstract class ConfiguredFabricExtension @Inject constructor(
    private val project: Project,
    private val modExtension: ConfiguredModExtension
) {
    fun configureTarget(
        minecraftVersion: String,
        fabricLoaderVersion: String,
        javaVersion: Int,
        directSharedSources: Boolean = false
    ) {
        project.extensions.configure<JavaPluginExtension> {
            toolchain.languageVersion.set(JavaLanguageVersion.of(javaVersion))
        }

        val sharedSrcRoot = project.rootProject.layout.projectDirectory
            .dir("command-adapters/fabric/src/main")
        val mainSourceSet = project.extensions.getByType<SourceSetContainer>().named("main")

        if (directSharedSources) {
            mainSourceSet.configure {
                java.srcDir(sharedSrcRoot.dir("java"))
                resources.srcDir(sharedSrcRoot.dir("resources"))
            }
        } else {
            val syncFabricJava = project.tasks.register<Sync>("syncFabricSources") {
                from(sharedSrcRoot.dir("java"))
                into(project.layout.buildDirectory.dir("generated/sources/fabric-shared/java"))
            }
            val syncFabricResources = project.tasks.register<Sync>("syncFabricResources") {
                from(sharedSrcRoot.dir("resources"))
                into(project.layout.buildDirectory.dir("generated/resources/fabric-shared"))
            }
            mainSourceSet.configure {
                java.srcDir(syncFabricJava)
                resources.srcDir(syncFabricResources)
            }
        }

        modExtension.expandResources(
            "fabric.mod.json",
            properties = mapOf(
                "version" to project.version.toString(),
                "targetVersion" to ">=$minecraftVersion",
                "minecraftVersion" to minecraftVersion,
                "fabricVersion" to fabricLoaderVersion,
                "javaVersion" to javaVersion.toString(),
            )
        )
    }
}
