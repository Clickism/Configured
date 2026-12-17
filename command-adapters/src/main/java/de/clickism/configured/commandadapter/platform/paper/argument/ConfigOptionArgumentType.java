/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.platform.paper.argument;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.argument.ConfigOptionArgument;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Paper custom argument type for selecting a registered {@link ConfigOption} by its full key.
 */
@SuppressWarnings("UnstableApiUsage")
public class ConfigOptionArgumentType implements CustomArgumentType<ConfigOption<?>, String> {
    private final Config config;

    /**
     * Creates a new ConfigOptionArgumentType.
     *
     * @param config the configuration instance
     */
    public ConfigOptionArgumentType(@NotNull Config config) {
        this.config = Objects.requireNonNull(config, "config must not be null");
    }

    @Override
    public @NotNull ConfigOption<?> parse(@NotNull StringReader reader) throws CommandSyntaxException {
        String key = StringArgumentType.string().parse(reader);
        return ConfigOptionArgument.parse(config, key);
    }

    @Override
    public @NotNull ArgumentType<String> getNativeType() {
        return StringArgumentType.string();
    }

    @Override
    public @NotNull <S> CompletableFuture<Suggestions> listSuggestions(
        @NotNull CommandContext<S> context,
        @NotNull SuggestionsBuilder builder
    ) {
        return ConfigOptionArgument.listSuggestions(config, builder);
    }
}
