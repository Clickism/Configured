/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.commandadapter.command.SubCommand;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * Base builder for creating Brigadier command trees that manage a {@link Config}.
 *
 * @param <S> the Brigadier command source type
 * @param <C> the sender type passed to subcommand callbacks
 * @param <A> the concrete adapter subtype for fluent chaining
 */
public abstract class CommandAdapter<S, C, A extends CommandAdapter<S, C, A>> {
    private final Config config;
    private final CommandPlatform<S, C> platform;
    private final List<SubCommand<C>> subCommands = new ArrayList<>();
    private @Nullable Predicate<S> requirement;

    /**
     * Creates a new command adapter for the given configuration and platform.
     *
     * @param config   the configuration instance
     * @param platform the platform bridge
     */
    protected CommandAdapter(@NotNull Config config, @NotNull CommandPlatform<S, C> platform) {
        this.config = Objects.requireNonNull(config, "config must not be null");
        this.platform = Objects.requireNonNull(platform, "platform must not be null");
    }

    /**
     * Returns this adapter instance typed as the concrete subtype.
     *
     * @return this adapter
     */
    protected abstract @NotNull A self();

    /**
     * Sets a requirement predicate for the root command.
     *
     * @param requirement the requirement predicate, or null for no requirement
     * @return this adapter
     */
    public @NotNull A requires(@Nullable Predicate<S> requirement) {
        this.requirement = requirement;
        return self();
    }

    /**
     * Adds a subcommand to this adapter.
     *
     * @param subCommand the subcommand to add
     * @return this adapter
     */
    public @NotNull A add(@NotNull SubCommand<C> subCommand) {
        this.subCommands.add(Objects.requireNonNull(subCommand, "subCommand must not be null"));
        return self();
    }

    /**
     * Builds the root {@code "config"} command with all added subcommands.
     *
     * @return the literal argument builder for the root command
     */
    public @NotNull LiteralArgumentBuilder<S> buildRoot() {
        return buildRoot("config");
    }

    /**
     * Builds a root command with the given literal name and all added subcommands.
     *
     * @param literal the root command literal
     * @return the literal argument builder for the root command
     */
    public @NotNull LiteralArgumentBuilder<S> buildRoot(@NotNull String literal) {
        var root = LiteralArgumentBuilder.<S>literal(Objects.requireNonNull(literal, "literal must not be null"));
        if (requirement != null) {
            root.requires(requirement);
        }
        for (var command : subCommands) {
            root.then(command.build(config, platform));
        }
        return root;
    }
}
