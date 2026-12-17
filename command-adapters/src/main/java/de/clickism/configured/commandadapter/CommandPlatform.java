/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.argument.ConfigOptionArgument;
import de.clickism.configured.commandadapter.argument.ValueArgument;
import org.jetbrains.annotations.NotNull;

/**
 * Platform abstraction bridging shared Brigadier configuration commands with a concrete
 * Minecraft server/mod platform (such as Paper, Fabric, or NeoForge).
 *
 * @param <S> the Brigadier command source type
 * @param <C> the sender type passed to callbacks and used to send messages
 */
public interface CommandPlatform<S, C> {

    /**
     * Extracts the platform sender from a Brigadier command source.
     *
     * @param source the Brigadier command source
     * @return the platform sender
     */
    @NotNull C getSender(@NotNull S source);

    /**
     * Sends the default success message for a {@code get} command.
     *
     * @param sender    the command sender
     * @param optionKey the full key of the option
     * @param value     the option's current value
     */
    void sendGetSuccess(@NotNull C sender, @NotNull String optionKey, @NotNull Object value);

    /**
     * Sends the default success message for a {@code set} command.
     *
     * @param sender    the command sender
     * @param optionKey the full key of the option
     * @param value     the option's new value
     */
    void sendSetSuccess(@NotNull C sender, @NotNull String optionKey, @NotNull Object value);

    /**
     * Sends the default success message for a {@code path} command.
     *
     * @param sender the command sender
     * @param path   the absolute path of the configuration file
     */
    void sendPathSuccess(@NotNull C sender, @NotNull String path);

    /**
     * Sends the default success message for a {@code reload} command.
     *
     * @param sender the command sender
     */
    void sendReloadSuccess(@NotNull C sender);

    /**
     * Creates a Brigadier argument node for selecting a {@link ConfigOption}.
     *
     * @param name   the argument name
     * @param config the configuration instance
     * @return the argument builder
     */
    default @NotNull RequiredArgumentBuilder<S, ?> optionArgument(@NotNull String name, @NotNull Config config) {
        return RequiredArgumentBuilder.<S, String>argument(name, StringArgumentType.string())
            .suggests((ctx, builder) -> ConfigOptionArgument.listSuggestions(config, builder));
    }

    /**
     * Resolves a {@link ConfigOption} from a command context created using {@link #optionArgument}.
     *
     * @param ctx    the command context
     * @param name   the argument name
     * @param config the configuration instance
     * @return the resolved option
     * @throws CommandSyntaxException if the option key does not match any registered option
     */
    default @NotNull ConfigOption<?> resolveOption(
        @NotNull CommandContext<S> ctx,
        @NotNull String name,
        @NotNull Config config
    ) throws CommandSyntaxException {
        return ConfigOptionArgument.parse(config, StringArgumentType.getString(ctx, name));
    }

    /**
     * Creates a Brigadier argument node for parsing a value for a {@link ConfigOption}.
     *
     * @param name   the argument name
     * @param option the target configuration option
     * @param <T>    the option value type
     * @return the argument builder
     */
    default <T> @NotNull RequiredArgumentBuilder<S, ?> valueArgument(
        @NotNull String name,
        @NotNull ConfigOption<T> option
    ) {
        return RequiredArgumentBuilder.<S, String>argument(name, StringArgumentType.string())
            .suggests((ctx, builder) -> ValueArgument.listSuggestions(option, ctx, builder));
    }

    /**
     * Resolves and decodes a value for {@code option} from a command context created using {@link #valueArgument}.
     *
     * @param ctx    the command context
     * @param name   the argument name
     * @param option the target configuration option
     * @param <T>    the option value type
     * @return the decoded value
     * @throws CommandSyntaxException if the input cannot be parsed or decoded
     */
    default <T> @NotNull T resolveValue(
        @NotNull CommandContext<S> ctx,
        @NotNull String name,
        @NotNull ConfigOption<T> option
    ) throws CommandSyntaxException {
        return ValueArgument.parse(StringArgumentType.getString(ctx, name), option);
    }
}
