/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Immutable representation of a local key and its full dot-separated path within a {@link Config}.
 */
public final class ConfigPath {
    /**
     * The root path representing the top-level {@link Config}.
     */
    public static final ConfigPath ROOT = new ConfigPath(null, null);

    private final @Nullable String key;
    private final @Nullable String fullKey;

    private ConfigPath(@Nullable String key, @Nullable String fullKey) {
        this.key = key;
        this.fullKey = fullKey;
    }

    /**
     * Creates a top-level path for the given key.
     *
     * @param key the key
     * @return a new ConfigPath
     */
    public static ConfigPath of(@NotNull String key) {
        Objects.requireNonNull(key, "key must not be null");
        return new ConfigPath(key, key);
    }

    /**
     * Creates a child path beneath this path.
     *
     * @param childKey the child's local key
     * @return the child path
     */
    public ConfigPath child(@NotNull String childKey) {
        Objects.requireNonNull(childKey, "childKey must not be null");
        var nextFull = fullKey != null
            ? fullKey + "." + childKey
            : childKey;
        return new ConfigPath(childKey, nextFull);
    }

    /**
     * Checks if this is the root path.
     *
     * @return true if root
     */
    public boolean isRoot() {
        return key == null;
    }

    /**
     * Gets the local key (last segment), or null for {@link #ROOT}.
     *
     * @return the local key, or null
     */
    public @Nullable String key() {
        return key;
    }

    /**
     * Gets the full dot-separated path, or null for {@link #ROOT}.
     *
     * @return the full key path, or null
     */
    public @Nullable String fullKey() {
        return fullKey;
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(fullKey);
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof ConfigPath other && Objects.equals(this.fullKey, other.fullKey);
    }

    @Override
    public String toString() {
        return fullKey != null
            ? fullKey
            : "<root>";
    }
}
