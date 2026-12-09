/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.command-adapter-conventions")
}

extensions.create(
    "configuredMod",
    ConfiguredModExtension::class.java,
    tasks
)
