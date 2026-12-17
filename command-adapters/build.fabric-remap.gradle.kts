/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("net.fabricmc.fabric-loom-remap")
    id("configured.command-adapter-fabric")
}

dependencies {
    mappings(loom.officialMojangMappings())
}
