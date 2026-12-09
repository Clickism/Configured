/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.java-conventions")
    id("configured.publishing-conventions")
}

dependencies {
    implementation(project(":core"))
    testImplementation(project(":yaml"))
    testImplementation(project(":json"))
}

val syncCommonAdapterSources by tasks.registering(Sync::class) {
    from(rootProject.layout.projectDirectory.dir("command-adapters/common/src/main/java"))
    into(layout.buildDirectory.dir("generated/sources/command-adapter-common/java"))
}

sourceSets.named("main") {
    java.srcDir(syncCommonAdapterSources)
}
