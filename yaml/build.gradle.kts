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
    implementation("org.yaml:snakeyaml:2.0")
}

configuredPublishing {
    artifactId = "configured-yaml"
    name.set("Configured - YAML")
    description.set("YAML configuration support for Configured.")
}