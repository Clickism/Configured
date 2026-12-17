/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.argument;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.Versioning;
import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;

/**
 * Shared Brigadier helper for suggesting and resolving registered {@link ConfigOption} keys.
 */
public final class ConfigOptionArgument {

    private ConfigOptionArgument() {
    }

    /**
     * Suggests full keys of all registered configuration options matching the remaining input.
     *
     * @param config  the configuration instance
     * @param builder the suggestions builder
     * @return a future with matching suggestions
     */
    public static @NotNull CompletableFuture<Suggestions> listSuggestions(
        @NotNull Config config,
        @NotNull SuggestionsBuilder builder
    ) {
        Objects.requireNonNull(config, "config must not be null");
        Objects.requireNonNull(builder, "builder must not be null");
        String remaining = builder.getRemainingLowerCase();
        for (ConfigOption<?> option : config.registeredOptions()) {
            String key = option.fullKey();
            if (Versioning.isMetadataKey(key)) continue;
            String escaped = StringArgumentType.escapeIfRequired(key);
            if (key.toLowerCase(Locale.ROOT).startsWith(remaining)
                || escaped.toLowerCase(Locale.ROOT).startsWith(remaining)) {
                builder.suggest(escaped);
            }
        }
        return builder.buildFuture();
    }

    /**
     * Resolves a registered {@link ConfigOption} by its full dot-separated key.
     *
     * @param config the configuration instance
     * @param key    the full key of the option
     * @return the matching option
     * @throws CommandSyntaxException if no registered option matches {@code key}
     */
    public static @NotNull ConfigOption<?> parse(
        @NotNull Config config,
        @NotNull String key
    ) throws CommandSyntaxException {
        Objects.requireNonNull(config, "config must not be null");
        Objects.requireNonNull(key, "key must not be null");
        if (Versioning.isMetadataKey(key)) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.literalIncorrect().create(key);
        }
        var option = config.findOption(key);
        if (option.isEmpty()) {
            throw CommandSyntaxException.BUILT_IN_EXCEPTIONS.literalIncorrect().create(key);
        }
        return option.get();
    }
}
