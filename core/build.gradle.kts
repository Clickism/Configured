/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.java-conventions")
    id("configured.publishing-conventions")
}

configuredPublishing {
    artifactId = "configured-core"
    name.set("Configured")
    description.set("Format-independent Java library for generating versioned, documented configuration files from code.")
}