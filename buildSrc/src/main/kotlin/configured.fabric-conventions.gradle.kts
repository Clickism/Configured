/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

plugins {
    id("configured.mod-conventions")
}

val modExtension = extensions.getByType<ConfiguredModExtension>()

extensions.create(
    "configuredFabric",
    ConfiguredFabricExtension::class.java,
    project,
    modExtension
)
