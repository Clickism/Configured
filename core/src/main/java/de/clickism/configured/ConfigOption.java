/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.codec.Codec;
import de.clickism.configured.codec.CodecException;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.comments.DefaultFormatter;
import de.clickism.configured.comments.HeaderFooter;
import de.clickism.configured.event.ConfigEventBus;
import de.clickism.configured.event.ConfigEventHandler;
import de.clickism.configured.event.ConfigEventType;
import de.clickism.configured.format.CommentMeta;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.logging.Level;
import java.util.stream.Collectors;

/**
 * Represents a strongly-typed configuration option.
 *
 * @param <T> the value type of this option
 */
public class ConfigOption<T> extends HeaderFooter<ConfigOption<T>> {
    private final ConfigPath path;
    private final Set<String> alternativeKeys = new LinkedHashSet<>();

    private final T defaultValue;
    private final @Nullable ConfigEventBus eventBus;
    private Codec<T> codec;

    private @Nullable String description;
    private @Nullable DefaultFormatter defaultFormatter;
    private boolean hidden;

    private volatile @Nullable T value;

    /**
     * Creates a standalone option with an inferred codec.
     *
     * @param key          the key of the option
     * @param defaultValue the default value
     */
    public ConfigOption(@NotNull String key, @NotNull T defaultValue) {
        this(ConfigPath.of(key), defaultValue, Codecs.inferredFrom(defaultValue), null);
    }

    /**
     * Creates a config option with an explicit path, codec, and optional event bus.
     *
     * @param path         the non-root path of this option
     * @param defaultValue the default value
     * @param codec        the codec for encoding and decoding values
     * @param eventBus     optional event bus
     */
    public ConfigOption(
        @NotNull ConfigPath path,
        @NotNull T defaultValue,
        @NotNull Codec<T> codec,
        @Nullable ConfigEventBus eventBus
    ) {
        Objects.requireNonNull(path, "path must not be null");
        if (path.isRoot()) {
            throw new IllegalArgumentException("ConfigOption cannot use root path");
        }
        this.path = path;
        this.defaultValue = Objects.requireNonNull(defaultValue, "defaultValue must not be null");
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        this.eventBus = eventBus;
    }

    /**
     * Formats a default value for display in comments, rendering collections as bracketed lists.
     */
    private static String formatDefaultValue(Object value) {
        if (value instanceof Collection<?> collection) {
            return "[" + collection.stream()
                .map(ConfigOption::formatDefaultValue)
                .collect(Collectors.joining(", ")) + "]";
        }
        return String.valueOf(value);
    }

    /**
     * Gets the current value, or the default value if not set.
     *
     * @return the current value
     */
    public @NotNull T get() {
        var current = value;
        return current != null
            ? current
            : defaultValue;
    }

    /**
     * Gets the explicitly set/loaded value, or null if using the default.
     *
     * @return the current value, or null
     */
    public @Nullable T getOrNull() {
        return value;
    }

    /**
     * Sets the value of this option and notifies {@link ConfigEventType#CHANGE} listeners.
     * Passing null clears the value so it falls back to the default.
     *
     * @param value the new value, or null
     */
    public void set(@Nullable T value) {
        this.value = value;
        if (eventBus != null) {
            eventBus.trigger(this, get(), ConfigEventType.CHANGE);
        }
    }

    /**
     * Resets this option to its default value and notifies {@link ConfigEventType#RESET}
     * and {@link ConfigEventType#CHANGE} listeners.
     */
    public void reset() {
        this.value = null;
        if (eventBus != null) {
            eventBus.trigger(this, defaultValue, ConfigEventType.RESET, ConfigEventType.CHANGE);
        }
    }

    /**
     * Sets the codec for this option.
     *
     * @param codec the codec
     * @return this option
     */
    public ConfigOption<T> withCodec(@NotNull Codec<T> codec) {
        this.codec = Objects.requireNonNull(codec, "codec must not be null");
        return this;
    }

    /**
     * Gets the codec for this option.
     *
     * @return the codec
     */
    public @NotNull Codec<T> codec() {
        return codec;
    }

    /**
     * Decodes a raw value using this option's codec.
     *
     * @param raw the raw value
     * @return the decoded value
     * @throws CodecException if decoding fails or {@code raw} is null
     */
    public @NotNull T decode(@NotNull Object raw) throws CodecException {
        if (raw == null) {
            throw new CodecException("Raw value must not be null");
        }
        return codec.decode(raw);
    }

    /**
     * Encodes a value using this option's codec.
     *
     * @param value the value to encode
     * @return the encoded value
     * @throws CodecException if encoding fails or {@code value} is null
     */
    public @NotNull Object encode(@NotNull T value) throws CodecException {
        if (value == null) {
            throw new CodecException("Value must not be null");
        }
        return codec.encode(value);
    }

    /**
     * Gets the description of this option.
     *
     * @return the description, or null
     */
    public @Nullable String description() {
        return description;
    }

    /**
     * Sets the description of this option.
     *
     * @param description the description
     * @return this option
     */
    public ConfigOption<T> description(@Nullable String description) {
        this.description = description != null
            ? description.trim()
            : null;
        return this;
    }

    /**
     * Appends the default value to the description using block style.
     *
     * @return this option
     */
    public ConfigOption<T> appendDefault() {
        return appendDefault(DefaultFormatter.block());
    }

    /**
     * Appends the default value to the description using the given formatter.
     *
     * @param formatter the formatter, or null to disable
     * @return this option
     */
    public ConfigOption<T> appendDefault(@Nullable DefaultFormatter formatter) {
        this.defaultFormatter = formatter;
        return this;
    }

    /**
     * Checks if this option is hidden.
     *
     * @return true if hidden
     */
    public boolean hidden() {
        return hidden;
    }

    /**
     * Marks this option as hidden (loaded normally, but omitted when saving default values).
     *
     * @param hidden whether this option is hidden
     * @return this option
     */
    public ConfigOption<T> hidden(boolean hidden) {
        this.hidden = hidden;
        return this;
    }

    /**
     * Gets the path of this option within the config tree.
     *
     * @return the config path
     */
    public @NotNull ConfigPath configPath() {
        return path;
    }

    /**
     * Gets the local key within its parent section.
     *
     * @return the local key
     */
    public @NotNull String key() {
        return Objects.requireNonNull(path.key());
    }

    /**
     * Gets the full dot-separated key path (e.g. {@code "database.port"}).
     *
     * @return the full key path
     */
    public @NotNull String fullKey() {
        return Objects.requireNonNull(path.fullKey());
    }

    /**
     * Gets the default value of this option.
     *
     * @return the default value
     */
    public @NotNull T defaultValue() {
        return defaultValue;
    }

    /**
     * Adds an alternative key for backward compatibility.
     *
     * @param key the alternative key
     * @return this option
     */
    public ConfigOption<T> alternativeKey(@NotNull String key) {
        alternativeKeys.add(Objects.requireNonNull(key, "key must not be null"));
        return this;
    }

    /**
     * Adds multiple alternative keys for backward compatibility.
     *
     * @param keys the alternative keys
     * @return this option
     */
    public ConfigOption<T> alternativeKeys(@NotNull Collection<String> keys) {
        Objects.requireNonNull(keys, "keys must not be null");
        for (var alt : keys) {
            alternativeKey(alt);
        }
        return this;
    }

    /**
     * Gets the primary and alternative local keys.
     *
     * @return the keys
     */
    public @NotNull Keys keys() {
        return new Keys(key(), List.copyOf(alternativeKeys));
    }

    /**
     * Registers an event handler for the specified event type.
     *
     * @param event   the event type
     * @param handler the event handler
     * @return this option
     */
    public ConfigOption<T> on(@NotNull ConfigEventType event, @NotNull ConfigEventHandler<T> handler) {
        Objects.requireNonNull(event, "event must not be null");
        Objects.requireNonNull(handler, "handler must not be null");
        if (eventBus == null) {
            Configured.LOGGER.warning("ConfigOption '" + path + "' is not attached to a Config. Cannot add event handler.");
            return this;
        }
        eventBus.registerHandler(this, handler, event);
        return this;
    }

    /**
     * Registers a handler for when this option is loaded.
     *
     * @param handler the event handler
     * @return this option
     */
    public ConfigOption<T> onLoad(@NotNull ConfigEventHandler<T> handler) {
        return on(ConfigEventType.LOAD, handler);
    }

    /**
     * Registers a handler for when this option changes (including load and reset).
     *
     * @param handler the event handler
     * @return this option
     */
    public ConfigOption<T> onChange(@NotNull ConfigEventHandler<T> handler) {
        return on(ConfigEventType.CHANGE, handler);
    }

    /**
     * Registers a handler for when this option is saved.
     *
     * @param handler the event handler
     * @return this option
     */
    public ConfigOption<T> onSave(@NotNull ConfigEventHandler<T> handler) {
        return on(ConfigEventType.SAVE, handler);
    }

    /**
     * Registers a handler for when this option is reset.
     *
     * @param handler the event handler
     * @return this option
     */
    public ConfigOption<T> onReset(@NotNull ConfigEventHandler<T> handler) {
        return on(ConfigEventType.RESET, handler);
    }

    /**
     * Loads and decodes this option's value from {@code rawMap}, trying the primary key and then
     * any alternative/generated keys. Resets to default if missing or invalid.
     *
     * @return the key that matched in {@code rawMap}, or null if none matched
     */
    @Nullable String loadFrom(@NotNull Map<String, Object> rawMap, @NotNull KeyGenerator keyGenerator) {
        this.value = null;
        var generatedKeys = keyGenerator.generateKeys(keys());
        for (var candidate : generatedKeys) {
            if (!rawMap.containsKey(candidate)) continue;
            var isPrimary = candidate.equals(generatedKeys.primary());
            var rawValue = rawMap.get(candidate);
            if (rawValue == null) {
                if (isPrimary) {
                    Configured.LOGGER.log(
                        Level.WARNING,
                        "Invalid value for option \"" + path + "\" (value is null), using default value!"
                    );
                    return candidate;
                }
                continue;
            }
            try {
                var decoded = codec.decode(rawValue);
                if (!isPrimary) {
                    Configured.LOGGER.info("Loading from alternative key \"" + candidate + "\" for option '" + path + "'");
                }
                this.value = decoded;
                return candidate;
            } catch (CodecException e) {
                if (isPrimary) {
                    Configured.LOGGER.log(
                        Level.WARNING,
                        "Invalid value for option \"" + path + "\" (" + e.getMessage() + "), using default value!"
                    );
                    return candidate;
                }
            }
        }
        return null;
    }

    /**
     * Returns whether this option should be included when saving under {@code policies}.
     * Hidden options are omitted while equal to their default unless {@link SavePolicy#SAVE_HIDDEN} is active.
     */
    boolean shouldSave(@NotNull Set<SavePolicy> policies) {
        if (!hidden || policies.contains(SavePolicy.SAVE_HIDDEN)) {
            return true;
        }
        var current = value;
        return current != null && !Objects.equals(current, defaultValue);
    }

    /**
     * Encodes this option's current value and attaches formatted comments as a {@link WriteNode.Value}.
     */
    @NotNull WriteNode.Value toWriteNode() {
        var formattedDescription = defaultFormatter == null
            ? description
            : defaultFormatter.format(description != null
                ? description
                : "", formatDefaultValue(defaultValue));
        var comments = new CommentMeta(header(), formattedDescription, footer());
        return new WriteNode.Value(codec.encode(get()), comments);
    }

    @Override
    public int hashCode() {
        return path.hashCode();
    }

    @Override
    public boolean equals(Object obj) {
        return obj instanceof ConfigOption<?> other && this.path.equals(other.path);
    }

    @Override
    public String toString() {
        return path.toString();
    }
}
