/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.command-adapter-common")
}

val isRemap = plugins.hasPlugin("net.fabricmc.fabric-loom-remap")
val modImplConfig = if (isRemap) "modImplementation" else "implementation"

dependencies {
    "minecraft"("com.mojang:minecraft:$minecraftVersion")
    modImplConfig("net.fabricmc:fabric-loader:${prop("deps.fabric_loader")}")
}

tasks.processResources {
    val properties = mapOf(
        "version" to project.version.toString(),
        "targetVersion" to prop("mod.target_minecraft_version"),
        "minecraftVersion" to minecraftVersion,
        "fabricVersion" to prop("deps.fabric_loader"),
        "javaVersion" to adapterJavaVersion.toString(),
    )
    inputs.properties(properties)
    filesMatching("fabric.mod.json") {
        expand(properties)
    }
}
