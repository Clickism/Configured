/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import org.jetbrains.annotations.NotNull;

import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Primary and alternative keys used to look up a {@link ConfigOption} or {@link ConfigSection}.
 *
 * <p>
 * The primary key is the main name written to the config file. Alternative keys are checked
 * on load for backward compatibility when a key has been renamed.
 * </p>
 *
 * @param primary      the primary key
 * @param alternatives the alternative keys
 */
public record Keys(
    @NotNull String primary,
    @NotNull List<String> alternatives
) implements Iterable<String> {
    /**
     * Creates a Keys record, validating non-null inputs and copying the alternatives list.
     *
     * @param primary      the primary key
     * @param alternatives the alternative keys
     */
    public Keys {
        Objects.requireNonNull(primary, "primary must not be null");
        alternatives = List.copyOf(Objects.requireNonNull(alternatives, "alternatives must not be null"));
    }

    @Override
    public @NotNull Iterator<String> iterator() {
        return Stream.concat(
            Stream.of(primary),
            alternatives.stream()
        ).iterator();
    }

    /**
     * Returns a new Keys instance with extra alternative keys added after the existing ones.
     *
     * @param alternatives the extra alternative keys to add
     * @return a new Keys instance with the combined alternative keys
     */
    public @NotNull Keys layer(@NotNull List<String> alternatives) {
        Objects.requireNonNull(alternatives, "alternatives must not be null");
        return new Keys(primary,
            Stream.concat(
                this.alternatives.stream(),
                alternatives.stream()
            ).toList());
    }

}
