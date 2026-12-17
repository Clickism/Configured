/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.command;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.commandadapter.CommandPlatform;
import org.jetbrains.annotations.NotNull;

/**
 * Interface representing a subcommand attached to a {@link de.clickism.configured.commandadapter.CommandAdapter}.
 *
 * @param <C> the platform command sender type
 */
@FunctionalInterface
public interface SubCommand<C> {

    /**
     * Builds this subcommand's Brigadier argument tree.
     *
     * @param config   the configuration instance
     * @param platform the platform bridge
     * @param <S>      the Brigadier command source type
     * @return the literal argument builder for this subcommand
     */
    <S> @NotNull LiteralArgumentBuilder<S> build(@NotNull Config config, @NotNull CommandPlatform<S, C> platform);
}
