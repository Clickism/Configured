/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.java-conventions")
    id("configured.publishing-conventions")
}

version = "${prop("library_version")}+$minecraftVersion-$adapterLoader"

val javaVersion = adapterJavaVersion

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(javaVersion))
    sourceCompatibility = JavaVersion.toVersion(javaVersion)
    targetCompatibility = JavaVersion.toVersion(javaVersion)
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(javaVersion)
}

sourceSets {
    main {
        java {
            val platform = "de/clickism/configured/commandadapter/platform"
            ALL_LOADERS
                .filter { it != adapterLoader }
                .forEach { exclude("$platform/$it/**") }
        }
        resources {
            if (adapterLoader != "fabric") {
                exclude("fabric.mod.json")
            }
            if (adapterLoader != "neoforge") {
                exclude("META-INF/neoforge.mods.toml", "META-INF/mods.toml")
            }
        }
    }
}

dependencies {
    implementation(project(":core"))
    testImplementation(project(":yaml"))
    testImplementation(project(":json"))
}

tasks.matching {
    it.name == "processResources" || it.name == "sourcesJar" || it.name == "javadoc"
}.configureEach {
    dependsOn(tasks.named("stonecutterGenerate"))
}

extensions.configure<ConfiguredPublishingExtension> {
    artifactId = "configured-command-adapter"
    name.set("Configured - $loaderDisplayName Command Adapter ($minecraftVersion)")
    description.set("$loaderDisplayName command adapter for the Configured configuration library.")
}
