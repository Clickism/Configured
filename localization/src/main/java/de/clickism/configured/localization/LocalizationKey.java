/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;
import java.util.Objects;

/**
 * Represents a key used to look up localized messages.
 * <p>
 * For enums, the default key is {@code name().toLowerCase(Locale.ROOT)} with {@code '$'} replaced by {@code '.'}
 * (for example, {@code MENU$TITLE} becomes {@code "menu.title"}).
 */
public interface LocalizationKey {
    /**
     * Creates a key with no declared parameters.
     *
     * @param key the localization key string
     * @return a new {@link LocalizationKey}
     */
    static @NotNull LocalizationKey of(@NotNull String key) {
        Objects.requireNonNull(key, "key must not be null");
        return new LocalizationKey() {
            @Override
            public @NotNull String key() {
                return key;
            }

            @Override
            public String toString() {
                return key;
            }
        };
    }

    /**
     * Creates a key with explicit parameter names.
     *
     * @param key        the localization key string
     * @param parameters the parameter names in argument order
     * @return a new {@link LocalizationKey}
     */
    static @NotNull LocalizationKey of(@NotNull String key, @NotNull String... parameters) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(parameters, "parameters must not be null");
        var copy = parameters.clone();
        for (int i = 0; i < copy.length; i++) {
            Objects.requireNonNull(copy[i], "parameter name at index " + i + " must not be null");
        }
        return new LocalizationKey() {
            @Override
            public @NotNull String key() {
                return key;
            }

            @Override
            public @NotNull String[] parameters() {
                return copy.length == 0 ? copy : copy.clone();
            }

            @Override
            public String toString() {
                return key;
            }
        };
    }

    /**
     * Returns the key string used to look up translations.
     *
     * @return the key string with {@code '$'} replaced by {@code '.'}
     */
    default @NotNull String key() {
        return getBaseKey().replace('$', '.');
    }

    /**
     * Derives the base key name before {@code '$'} to {@code '.'} conversion,
     * using {@link Locale#ROOT} for enum names so keys are locale-independent.
     */
    private String getBaseKey() {
        if (this instanceof Enum<?> enumKey) {
            return enumKey.name().toLowerCase(Locale.ROOT);
        }
        return toString();
    }

    /**
     * Returns the parameter names associated with this key, or an empty array if none are declared.
     *
     * @return the parameter names
     */
    default @NotNull String[] parameters() {
        return ParameterRegistry.getParameters(this);
    }
}
