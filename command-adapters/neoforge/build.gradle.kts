/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.mod-conventions")
    id("net.neoforged.moddev") version "2.0.137"
}

val minecraftVersion = "1.21.1"
val neoforgeVersion = "21.1.1"
val modId = "configured_neoforge_command_adapter"

repositories {
    maven("https://maven.neoforged.net/releases")
}

neoForge {
    version = neoforgeVersion
    runs {
        register("client") {
            client()
            gameDirectory = file("run/")
            ideName = "NeoForge Client"
            programArgument("--username=ClickToPlay")
        }
        register("server") {
            server()
            gameDirectory = file("run/")
            ideName = "NeoForge Server"
        }
    }
    mods {
        register(modId) {
            sourceSet(sourceSets["main"])
        }
    }
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

configuredMod.expandResources(
    "META-INF/neoforge.mods.toml",
    "META-INF/mods.toml",
    properties = mapOf(
        "version" to project.version.toString(),
        "targetVersion" to ">=$minecraftVersion",
        "minecraftVersion" to minecraftVersion,
    )
)

configuredPublishing {
    artifactId = "configured-neoforge-command-adapter"
    name.set("Configured - Neoforge Command Adapter")
    description.set("Neoforge command adapter for the Configured configuration library.")
}
