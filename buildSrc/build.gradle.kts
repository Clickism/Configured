/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    `kotlin-dsl`
}

repositories {
    mavenCentral()
    gradlePluginPortal()
    maven("https://maven.fabricmc.net/")
    maven("https://maven.neoforged.net/releases/")
    maven("https://maven.kikugie.dev/releases")
    maven("https://maven.kikugie.dev/snapshots")
}

dependencies {
    // Stonecutter is applied as a settings plugin; compileOnly avoids classloader conflicts
    compileOnly("dev.kikugie:stonecutter:0.10.1")

    implementation("net.fabricmc.fabric-loom:net.fabricmc.fabric-loom.gradle.plugin:1.19.7")
    implementation("net.fabricmc.fabric-loom-remap:net.fabricmc.fabric-loom-remap.gradle.plugin:1.19.7")
    implementation("net.neoforged.moddev:net.neoforged.moddev.gradle.plugin:2.0.150")
}

kotlin {
    jvmToolchain(25)
}
