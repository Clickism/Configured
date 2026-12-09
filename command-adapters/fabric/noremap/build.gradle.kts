/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.fabric-conventions")
    id("net.fabricmc.fabric-loom") version "1.15-SNAPSHOT"
}

val minecraftVersion = "26.1"
val fabricLoaderVersion = "0.18.4"

configuredFabric.configureTarget(
    minecraftVersion = minecraftVersion,
    fabricLoaderVersion = fabricLoaderVersion,
    javaVersion = 25,
    directSharedSources = false
)

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    implementation("net.fabricmc:fabric-loader:$fabricLoaderVersion")
}

configuredPublishing {
    artifactId = "configured-fabric-noremap-command-adapter"
    name.set("Configured - Fabric Command Adapter")
    description.set("FabricMC command adapter for the Configured configuration library.")
}
