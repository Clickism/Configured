/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.argument;

import com.mojang.brigadier.LiteralMessage;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.codec.CodecException;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Shared Brigadier helper for validating, suggesting, and parsing scalar values
 * for {@link ConfigOption}s using their configured {@link de.clickism.configured.codec.Codec}.
 */
public final class ValueArgument {

    private ValueArgument() {
    }

    /**
     * Checks whether the given option has a scalar value type supported by command input.
     *
     * @param option the configuration option to check
     * @return true if supported
     */
    public static boolean hasSupportedType(@NotNull ConfigOption<?> option) {
        Objects.requireNonNull(option, "option must not be null");
        Object defaultValue = option.defaultValue();
        return defaultValue instanceof Boolean
            || defaultValue instanceof Byte
            || defaultValue instanceof Short
            || defaultValue instanceof Integer
            || defaultValue instanceof Long
            || defaultValue instanceof Float
            || defaultValue instanceof Double
            || defaultValue instanceof Character
            || defaultValue instanceof String
            || defaultValue instanceof UUID
            || defaultValue instanceof Enum<?>;
    }

    /**
     * Suggests possible values based on the configuration option's type.
     *
     * @param option  the configuration option
     * @param context the command context
     * @param builder the suggestions builder
     * @return a future with the suggestions
     */
    public static @NotNull CompletableFuture<Suggestions> listSuggestions(
        @NotNull ConfigOption<?> option,
        @NotNull CommandContext<?> context,
        @NotNull SuggestionsBuilder builder
    ) {
        Objects.requireNonNull(option, "option must not be null");
        Objects.requireNonNull(context, "context must not be null");
        Objects.requireNonNull(builder, "builder must not be null");
        Object defaultValue = option.defaultValue();
        if (defaultValue instanceof Boolean) {
            return BoolArgumentType.bool().listSuggestions(context, builder);
        }
        if (defaultValue instanceof Enum<?> enumValue) {
            String remaining = builder.getRemainingLowerCase();
            for (Enum<?> constant : enumValue.getDeclaringClass().getEnumConstants()) {
                String name = constant.name();
                if (name.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                    builder.suggest(name);
                }
            }
            return builder.buildFuture();
        }
        return builder.buildFuture();
    }

    /**
     * Parses a string argument into a raw scalar and decodes it through the option's codec.
     *
     * @param input  the raw command argument string
     * @param option the target configuration option
     * @param <T>    the option value type
     * @return the decoded value
     * @throws CommandSyntaxException if parsing or codec decoding fails
     */
    public static <T> @NotNull T parse(
        @NotNull String input,
        @NotNull ConfigOption<T> option
    ) throws CommandSyntaxException {
        Objects.requireNonNull(input, "input must not be null");
        Objects.requireNonNull(option, "option must not be null");
        Object raw = parseRaw(input, option.defaultValue());
        try {
            return option.decode(raw);
        } catch (CodecException e) {
            var message = e.getMessage() != null && !e.getMessage().isBlank()
                ? e.getMessage()
                : "Invalid value '" + input + "'";
            throw new SimpleCommandExceptionType(new LiteralMessage(message)).create();
        }
    }

    private static @NotNull Object parseRaw(
        @NotNull String input,
        @NotNull Object defaultValue
    ) throws CommandSyntaxException {
        if (defaultValue instanceof Boolean) {
            if ("true".equalsIgnoreCase(input)) return Boolean.TRUE;
            if ("false".equalsIgnoreCase(input)) return Boolean.FALSE;
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidBool().create(input);
        }
        if (defaultValue instanceof Byte) {
            try {
                return Byte.parseByte(input);
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidInt().create(input);
            }
        }
        if (defaultValue instanceof Short) {
            try {
                return Short.parseShort(input);
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidInt().create(input);
            }
        }
        if (defaultValue instanceof Integer) {
            try {
                return Integer.parseInt(input);
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidInt().create(input);
            }
        }
        if (defaultValue instanceof Long) {
            try {
                return Long.parseLong(input);
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidLong().create(input);
            }
        }
        if (defaultValue instanceof Float) {
            try {
                float value = Float.parseFloat(input);
                if (!Float.isFinite(value)) {
                    throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidFloat().create(input);
                }
                return value;
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidFloat().create(input);
            }
        }
        if (defaultValue instanceof Double) {
            try {
                double value = Double.parseDouble(input);
                if (!Double.isFinite(value)) {
                    throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidDouble().create(input);
                }
                return value;
            } catch (NumberFormatException e) {
                throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.readerInvalidDouble().create(input);
            }
        }
        if (defaultValue instanceof Character) {
            if (input.length() != 1) {
                throw new SimpleCommandExceptionType(
                    new LiteralMessage("Expected a single character, got '" + input + "'")
                ).create();
            }
            return input.charAt(0);
        }
        // String, UUID, Enum, and any string-backed codec are decoded directly by the option's codec
        return input;
    }
}
