/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Convenience extension of {@link LocalizationKey} bound to a {@link Localization} instance.
 */
public interface Translatable extends LocalizationKey {
    /**
     * Returns the {@link Localization} instance backing this key.
     *
     * @return the localization instance
     */
    @NotNull Localization localization();

    /**
     * Gets the formatted localized string for this key.
     *
     * @param args arguments in the order declared by {@link #parameters()} (or positional {@code {0}}, {@code {1}} if none)
     * @return the localized string, or the key name if missing
     */
    default @NotNull String get(Object... args) {
        return localization().get(this, args);
    }

    /**
     * Gets the formatted localized string for this key using named parameters.
     *
     * @param params map of parameter names to values
     * @return the localized string, or the key name if missing
     */
    default @NotNull String get(@NotNull Map<String, ?> params) {
        return localization().get(this, params);
    }

    /**
     * Gets the formatted localized string for this key, or empty if no translation is defined.
     *
     * @param args arguments for placeholder substitution
     * @return the localized string, or empty if missing
     */
    default @NotNull Optional<String> getOptional(Object... args) {
        return localization().getOptional(this, args);
    }

    /**
     * Gets the formatted localized string for this key using named parameters, or empty if missing.
     *
     * @param params map of parameter names to values
     * @return the localized string, or empty if missing
     */
    default @NotNull Optional<String> getOptional(@NotNull Map<String, ?> params) {
        return localization().getOptional(this, params);
    }

    /**
     * Gets the formatted localized message split into lines.
     *
     * @param args arguments for placeholder substitution
     * @return unmodifiable list of formatted lines
     */
    default @NotNull List<String> getLines(Object... args) {
        return localization().getLines(this, args);
    }

    /**
     * Gets the formatted localized message split into lines using named parameters.
     *
     * @param params map of parameter names to values
     * @return unmodifiable list of formatted lines
     */
    default @NotNull List<String> getLines(@NotNull Map<String, ?> params) {
        return localization().getLines(this, params);
    }

    /**
     * Checks whether a translation exists for this key in the loaded language or fallback language.
     *
     * @return true if a translation exists
     */
    default boolean exists() {
        return localization().has(this);
    }
}
