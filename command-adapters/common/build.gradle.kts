/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.java-conventions")
}

repositories {
    maven("https://libraries.minecraft.net")
}

dependencies {
    implementation(project(":core"))
    compileOnly("com.mojang:brigadier:1.0.18")
    testImplementation("com.mojang:brigadier:1.0.18")
    testImplementation(project(":yaml"))
    testImplementation(project(":json"))
}
