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
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.argument.ValueArgument;
import io.papermc.paper.command.brigadier.argument.CustomArgumentType;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Paper custom argument type for parsing and decoding values for a {@link ConfigOption}.
 *
 * @param <T> the option value type
 */
@SuppressWarnings("UnstableApiUsage")
public class ValueArgumentType<T> implements CustomArgumentType<T, String> {
    private final ConfigOption<T> option;

    /**
     * Creates a new ValueArgumentType for the given configuration option.
     *
     * @param option the configuration option
     */
    public ValueArgumentType(@NotNull ConfigOption<T> option) {
        this.option = Objects.requireNonNull(option, "option must not be null");
    }

    @Override
    public @NotNull T parse(@NotNull StringReader reader) throws CommandSyntaxException {
        String input = StringArgumentType.string().parse(reader);
        return ValueArgument.parse(input, option);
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
        return ValueArgument.listSuggestions(option, context, builder);
    }
}
