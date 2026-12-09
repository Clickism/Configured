/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.command-adapter-conventions")
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21-R0.1-SNAPSHOT")
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
}

configuredPublishing {
    artifactId = "configured-paper-command-adapter"
    name.set("Configured - Paper Command Adapter")
    description.set("PaperMC command adapter for the Configured configuration library.")
}
