/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("net.neoforged.moddev")
    id("configured.command-adapter-common")
}

val modId = "configured_neoforge_command_adapter"

repositories {
    maven("https://maven.neoforged.net/releases")
}

neoForge {
    version = prop("deps.neoforge")
    runs {
        register("client") {
            client()
            gameDirectory.set(file("run/"))
            ideName.set("NeoForge Client ($minecraftVersion)")
            programArgument("--username=ClickToPlay")
        }
        register("server") {
            server()
            gameDirectory.set(file("run/"))
            ideName.set("NeoForge Server ($minecraftVersion)")
        }
    }
    mods {
        register(modId) {
            sourceSet(sourceSets["main"])
        }
    }
}

sourceSets.named("test") {
    compileClasspath += sourceSets["main"].compileClasspath
    runtimeClasspath = output + sourceSets["main"].output + sourceSets["main"].compileClasspath + configurations["testRuntimeClasspath"]
}

tasks.processResources {
    val properties = mapOf(
        "version" to project.version.toString(),
        "targetVersion" to prop("mod.target_minecraft_version"),
        "minecraftVersion" to minecraftVersion,
    )
    inputs.properties(properties)
    filesMatching(listOf("META-INF/neoforge.mods.toml", "META-INF/mods.toml")) {
        expand(properties)
    }
}

tasks.named("createMinecraftArtifacts") {
    dependsOn(tasks.named("stonecutterGenerate"))
}
