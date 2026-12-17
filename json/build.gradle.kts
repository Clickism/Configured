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
    implementation("com.google.code.gson:gson:2.10")
}

configuredPublishing {
    artifactId = "configured-json"
    name.set("Configured - JSON")
    description.set("JSON configuration support for Configured.")
}