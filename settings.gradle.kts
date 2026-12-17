pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
        maven("https://maven.fabricmc.net/")
        maven("https://maven.neoforged.net/releases/")
        maven("https://maven.kikugie.dev/releases")
        maven("https://maven.kikugie.dev/snapshots")
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("com.gradleup.nmcp.settings").version("1.6.2")
    id("dev.kikugie.stonecutter").version("0.10.1")
}

nmcpSettings {
    centralPortal {
        username = providers.gradleProperty("ossrhUsername").orNull
        password = providers.gradleProperty("ossrhPassword").orNull
        publishingType = "USER_MANAGED"
    }
}

rootProject.name = "Configured"

include(
    ":core",
    ":localization",
    ":yaml",
    ":json",
    ":command-adapters"
)

// Set up stonecutter
stonecutter {
    create(":command-adapters") {
        fun version(version: String, vararg loaders: String) {
            loaders.forEach {
                val loader = it.substringBeforeLast('-')
                this.version("$version-$loader", version)
                    .buildscript = "build.$it.gradle.kts"
            }
        }

        version("1.20.1", "fabric-remap")
        version("1.21", "paper")
        version("1.21.1", "neoforge")
        version("26.1", "fabric")
        version("26.4", "fabric", "neoforge")

        vcsVersion = "26.4-fabric"
    }
}
