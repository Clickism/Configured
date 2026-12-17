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

configuredPublishing {
    artifactId = "configured-localization"
    name.set("Configured - Localization")
    description.set("Easy to use, enum-based localization library built on Configured.")
}