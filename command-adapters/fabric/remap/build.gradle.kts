/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.fabric-conventions")
    id("net.fabricmc.fabric-loom-remap") version "1.14-SNAPSHOT"
}

val minecraftVersion = "1.20.1"
val fabricLoaderVersion = "0.18.0"

configuredFabric.configureTarget(
    minecraftVersion = minecraftVersion,
    fabricLoaderVersion = fabricLoaderVersion,
    javaVersion = 17,
    directSharedSources = true
)

dependencies {
    minecraft("com.mojang:minecraft:$minecraftVersion")
    mappings(loom.officialMojangMappings())
    modImplementation("net.fabricmc:fabric-loader:$fabricLoaderVersion")
}

configuredPublishing {
    artifactId = "configured-fabric-command-adapter"
    name.set("Configured - Fabric (Remapped) Command Adapter")
    description.set("FabricMC command adapter for the Configured configuration library.")
}
