/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.command-adapter-common")
}

repositories {
    maven("https://repo.papermc.io/repository/maven-public/")
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:${prop("deps.paper_api")}")
    testImplementation("io.papermc.paper:paper-api:${prop("deps.paper_api")}")
}
