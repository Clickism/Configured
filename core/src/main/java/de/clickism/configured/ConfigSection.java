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
import de.clickism.configured.format.CommentMeta;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.*;
import java.util.logging.Level;

/**
 * Represents a section of a configuration tree (either the root {@link Config} or a nested section).
 * <p>
 * Supports both structured, strongly-typed {@link ConfigOption}s / nested sections and
 * flexible dynamic reads directly from the loaded raw file data via string keys
 * (including dot-separated paths).
 */
public class ConfigSection extends HeaderFooter<ConfigSection> {
    private final ConfigPath path;
    private final @Nullable ConfigSection parent;
    private final ConfigEventBus eventBus;
    private final boolean readOnly;
    private final Set<String> alternativeKeys = new LinkedHashSet<>();

    private final Map<String, ConfigOption<?>> options = new LinkedHashMap<>();
    private final Map<String, ConfigSection> sections = new LinkedHashMap<>();
    private final List<String> entryOrder = new ArrayList<>();

    private volatile Map<String, Object> rawData = Map.of();
    private volatile Set<String> migratedKeys = Set.of();

    private @Nullable String description;
    private @Nullable DefaultFormatter defaultFormatter;
    private boolean defaultFormatterSet;

    /**
     * Creates a root section (used by {@link Config}).
     *
     * @param eventBus the event bus for options in this tree
     */
    protected ConfigSection(@NotNull ConfigEventBus eventBus) {
        this.path = ConfigPath.ROOT;
        this.parent = null;
        this.eventBus = Objects.requireNonNull(eventBus, "eventBus must not be null");
        this.readOnly = false;
    }

    /**
     * Creates a nested registered child section under {@code parent}.
     */
    private ConfigSection(@NotNull String key, @NotNull ConfigSection parent, boolean readOnly) {
        this.parent = Objects.requireNonNull(parent, "parent must not be null");
        this.path = parent.path.child(Objects.requireNonNull(key, "key must not be null"));
        this.eventBus = parent.eventBus;
        this.readOnly = readOnly;
    }

    /**
     * Creates a read-only dynamic section view backed by an already-loaded raw map.
     */
    private ConfigSection(@NotNull String key, @NotNull ConfigSection parent, @NotNull Map<String, Object> rawData) {
        this(key, parent, true);
        this.rawData = Collections.unmodifiableMap(new LinkedHashMap<>(rawData));
    }

    private void requireMutable() {
        if (readOnly) {
            throw new UnsupportedOperationException(
                "Section \"" + path + "\" is a read-only view; register it with section(...) to modify it"
            );
        }
    }

    /**
     * Resolves a child section from {@code parentRaw} trying its primary key and any
     * alternative/generated keys whose value is a map.
     *
     * @return the key that matched in {@code parentRaw}, or null if no map entry matched
     */
    private static @Nullable String loadChildSection(
        ConfigSection child,
        Map<String, Object> parentRaw,
        KeyGenerator keyGenerator
    ) {
        var primary = Objects.requireNonNull(child.key());
        var candidates = keyGenerator.generateKeys(new Keys(primary, List.copyOf(child.alternativeKeys)));
        for (var candidate : candidates) {
            if (!parentRaw.containsKey(candidate)) continue;
            var rawVal = parentRaw.get(candidate);
            if (rawVal instanceof Map<?, ?> map) {
                if (!candidate.equals(candidates.primary())) {
                    Configured.LOGGER.info("Loading section '" + child.path + "' from alternative key \"" + candidate + "\"");
                }
                child.loadFrom(ConfigIO.normalizeMap(map), keyGenerator);
                return candidate;
            }
        }
        child.loadFrom(Map.of(), keyGenerator);
        return null;
    }

    /**
     * Creates and registers an option with an automatically inferred {@link Codec}.
     *
     * @param key          the key of the option within this section
     * @param defaultValue the non-null default value
     * @param <T>          the value type
     * @return the created option
     */
    public <T> ConfigOption<T> option(@NotNull String key, @NotNull T defaultValue) {
        return option(key, defaultValue, Codecs.inferredFrom(defaultValue));
    }

    /**
     * Creates and registers an option with an explicit {@link Codec}.
     *
     * @param key          the key of the option within this section
     * @param defaultValue the non-null default value
     * @param codec        the codec used to decode and encode values
     * @param <T>          the value type
     * @return the created option
     */
    public <T> @NotNull ConfigOption<T> option(@NotNull String key, @NotNull T defaultValue, @NotNull Codec<T> codec) {
        requireMutable();
        var option = new ConfigOption<>(path.child(key), defaultValue, codec, eventBus);
        var formatter = effectiveDefaultFormatter();
        if (formatter != null) {
            option.appendDefault(formatter);
        }
        register(option);
        return option;
    }

    /**
     * Creates and registers a {@link List} option.
     *
     * @param key          the option key
     * @param elementType  the element class
     * @param defaultValue the default list
     * @param <E>          the element type
     * @return the created option
     */
    public <E> ConfigOption<List<E>> listOption(
        @NotNull String key,
        @NotNull Class<E> elementType,
        @NotNull List<E> defaultValue
    ) {
        return option(key, defaultValue, Codecs.listOf(elementType));
    }

    /**
     * Creates and registers a {@link List} option using an explicit element codec.
     *
     * @param key          the option key
     * @param elementCodec the element codec
     * @param defaultValue the default list
     * @param <E>          the element type
     * @return the created option
     */
    public <E> ConfigOption<List<E>> listOption(
        @NotNull String key,
        @NotNull Codec<E> elementCodec,
        @NotNull List<E> defaultValue
    ) {
        return option(key, defaultValue, Codecs.listOf(elementCodec));
    }

    /**
     * Creates and registers a {@link Set} option.
     *
     * @param key          the option key
     * @param elementType  the element class
     * @param defaultValue the default set
     * @param <E>          the element type
     * @return the created option
     */
    public <E> ConfigOption<Set<E>> setOption(
        @NotNull String key,
        @NotNull Class<E> elementType,
        @NotNull Set<E> defaultValue
    ) {
        return option(key, defaultValue, Codecs.setOf(elementType));
    }

    /**
     * Creates and registers a {@link Set} option using an explicit element codec.
     *
     * @param key          the option key
     * @param elementCodec the element codec
     * @param defaultValue the default set
     * @param <E>          the element type
     * @return the created option
     */
    public <E> ConfigOption<Set<E>> setOption(
        @NotNull String key,
        @NotNull Codec<E> elementCodec,
        @NotNull Set<E> defaultValue
    ) {
        return option(key, defaultValue, Codecs.setOf(elementCodec));
    }

    /**
     * Creates and registers a {@link Map} option.
     *
     * @param key          the option key
     * @param keyType      the map key class
     * @param valueType    the map value class
     * @param defaultValue the default map
     * @param <K>          the map key type
     * @param <V>          the map value type
     * @return the created option
     */
    public <K, V> ConfigOption<Map<K, V>> mapOption(
        @NotNull String key,
        @NotNull Class<K> keyType,
        @NotNull Class<V> valueType,
        @NotNull Map<K, V> defaultValue
    ) {
        return option(key, defaultValue, Codecs.mapOf(keyType, valueType));
    }

    /**
     * Creates and registers a {@link Map} option using explicit key and value codecs.
     *
     * @param key          the option key
     * @param keyCodec     the map key codec
     * @param valueCodec   the map value codec
     * @param defaultValue the default map
     * @param <K>          the map key type
     * @param <V>          the map value type
     * @return the created option
     */
    public <K, V> ConfigOption<Map<K, V>> mapOption(
        @NotNull String key,
        @NotNull Codec<K> keyCodec,
        @NotNull Codec<V> valueCodec,
        @NotNull Map<K, V> defaultValue
    ) {
        return option(key, defaultValue, Codecs.mapOf(keyCodec, valueCodec));
    }

    /**
     * Registers an option in this section, rejecting duplicate keys across options and subsections.
     */
    private <T> void register(@NotNull ConfigOption<T> option) {
        var key = option.key();
        if (options.containsKey(key) || sections.containsKey(key)) {
            throw new IllegalArgumentException("Entry with key \"" + path.child(key) + "\" already exists");
        }
        options.put(key, option);
        entryOrder.add(key);
    }

    /**
     * Gets or creates a nested child section with the given key.
     *
     * @param key the section key
     * @return the child section
     */
    public @NotNull ConfigSection section(@NotNull String key) {
        requireMutable();
        Objects.requireNonNull(key, "key must not be null");
        var existing = sections.get(key);
        if (existing != null) {
            return existing;
        }
        if (options.containsKey(key)) {
            throw new IllegalArgumentException("Option with key \"" + path.child(key) + "\" already exists");
        }
        var child = new ConfigSection(key, this, false);
        sections.put(key, child);
        entryOrder.add(key);
        return child;
    }

    /**
     * Returns all registered options in this section and its subsections (in declaration order).
     *
     * @return unmodifiable set of all registered options
     */
    public @NotNull Set<ConfigOption<?>> registeredOptions() {
        return collectRegisteredOptions();
    }

    /**
     * Finds a registered option by its full dot-separated key path (e.g. {@code "database.port"}).
     *
     * @param fullKey the full key path
     * @return the matching option, or empty if not found
     */
    public @NotNull Optional<ConfigOption<?>> findOption(@NotNull String fullKey) {
        Objects.requireNonNull(fullKey, "fullKey must not be null");
        for (var option : registeredOptions()) {
            if (option.fullKey().equals(fullKey)) {
                return Optional.of(option);
            }
        }
        return Optional.empty();
    }

    /**
     * Reads and decodes a required value using the given codec.
     * Supports both direct keys and dot-separated paths (e.g. {@code "database.port"}).
     *
     * @param key   the key or dot-path
     * @param codec the codec to decode with
     * @param <T>   the target type
     * @return the decoded value
     * @throws NoSuchElementException if the key is missing or null
     * @throws CodecException         if the value cannot be decoded
     */
    public <T> @NotNull T get(@NotNull String key, @NotNull Codec<T> codec) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(codec, "codec must not be null");
        var raw = resolveRaw(key);
        if (raw == null) {
            throw new NoSuchElementException("Missing config key: \"" + path.child(key) + "\"");
        }
        return codec.decode(raw);
    }

    /**
     * Reads and decodes a required value using the built-in codec for {@code type}.
     *
     * @param key  the key or dot-path
     * @param type the target class
     * @param <T>  the target type
     * @return the decoded value
     * @throws NoSuchElementException if the key is missing or null
     * @throws CodecException         if the value cannot be decoded
     */
    public <T> @NotNull T get(@NotNull String key, @NotNull Class<T> type) {
        return get(key, Codecs.of(type));
    }

    /**
     * Reads a required {@link String} value.
     *
     * @param key the key or dot-path
     * @return the string value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public @NotNull String getString(@NotNull String key) {
        return get(key, Codecs.STRING);
    }

    /**
     * Reads a required {@code int} value.
     *
     * @param key the key or dot-path
     * @return the int value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public int getInt(@NotNull String key) {
        return get(key, Codecs.INT);
    }

    /**
     * Reads a required {@code long} value.
     *
     * @param key the key or dot-path
     * @return the long value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public long getLong(@NotNull String key) {
        return get(key, Codecs.LONG);
    }

    /**
     * Reads a required {@code float} value.
     *
     * @param key the key or dot-path
     * @return the float value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public float getFloat(@NotNull String key) {
        return get(key, Codecs.FLOAT);
    }

    /**
     * Reads a required {@code double} value.
     *
     * @param key the key or dot-path
     * @return the double value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public double getDouble(@NotNull String key) {
        return get(key, Codecs.DOUBLE);
    }

    /**
     * Reads a required {@code boolean} value.
     *
     * @param key the key or dot-path
     * @return the boolean value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public boolean getBoolean(@NotNull String key) {
        return get(key, Codecs.BOOLEAN);
    }

    /**
     * Reads a required {@link List} value.
     *
     * @param key         the key or dot-path
     * @param elementType the element class
     * @param <E>         the element type
     * @return the list value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <E> @NotNull List<E> getList(@NotNull String key, @NotNull Class<E> elementType) {
        return get(key, Codecs.listOf(elementType));
    }

    /**
     * Reads a required {@link List} value using an explicit element codec.
     *
     * @param key          the key or dot-path
     * @param elementCodec the element codec
     * @param <E>          the element type
     * @return the list value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <E> @NotNull List<E> getList(@NotNull String key, @NotNull Codec<E> elementCodec) {
        return get(key, Codecs.listOf(elementCodec));
    }

    /**
     * Reads a required {@link Set} value.
     *
     * @param key         the key or dot-path
     * @param elementType the element class
     * @param <E>         the element type
     * @return the set value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <E> @NotNull Set<E> getSet(@NotNull String key, @NotNull Class<E> elementType) {
        return get(key, Codecs.setOf(elementType));
    }

    /**
     * Reads a required {@link Set} value using an explicit element codec.
     *
     * @param key          the key or dot-path
     * @param elementCodec the element codec
     * @param <E>          the element type
     * @return the set value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <E> @NotNull Set<E> getSet(@NotNull String key, @NotNull Codec<E> elementCodec) {
        return get(key, Codecs.setOf(elementCodec));
    }

    /**
     * Reads a required {@link Map} value.
     *
     * @param key       the key or dot-path
     * @param keyType   the map key class
     * @param valueType the map value class
     * @param <K>       the map key type
     * @param <V>       the map value type
     * @return the map value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <K, V> @NotNull Map<K, V> getMap(
        @NotNull String key,
        @NotNull Class<K> keyType,
        @NotNull Class<V> valueType
    ) {
        return get(key, Codecs.mapOf(keyType, valueType));
    }

    /**
     * Reads a required {@link Map} value using explicit key and value codecs.
     *
     * @param key        the key or dot-path
     * @param keyCodec   the map key codec
     * @param valueCodec the map value codec
     * @param <K>        the map key type
     * @param <V>        the map value type
     * @return the map value
     * @throws NoSuchElementException if missing
     * @throws CodecException         if invalid
     */
    public <K, V> @NotNull Map<K, V> getMap(
        @NotNull String key,
        @NotNull Codec<K> keyCodec,
        @NotNull Codec<V> valueCodec
    ) {
        return get(key, Codecs.mapOf(keyCodec, valueCodec));
    }

    /**
     * Reads a value using a codec inferred from {@code defaultValue}, returning {@code defaultValue}
     * if the key is missing or cannot be decoded.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @param <T>          the value type
     * @return the decoded value, or {@code defaultValue}
     */
    public <T> @NotNull T getOrDefault(@NotNull String key, @NotNull T defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.inferredFrom(defaultValue));
    }

    /**
     * Reads a value using the given codec, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @param codec        the codec to decode with
     * @param <T>          the value type
     * @return the decoded value, or {@code defaultValue}
     */
    public <T> @NotNull T getOrDefault(@NotNull String key, @NotNull T defaultValue, @NotNull Codec<T> codec) {
        Objects.requireNonNull(defaultValue, "defaultValue must not be null");
        var value = getOrNull(key, codec);
        return value != null
            ? value
            : defaultValue;
    }

    /**
     * Reads a {@link String} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the string value or default
     */
    public @NotNull String getString(@NotNull String key, @NotNull String defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.STRING);
    }

    /**
     * Reads an {@code int} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the int value or default
     */
    public int getInt(@NotNull String key, int defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.INT);
    }

    /**
     * Reads a {@code long} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the long value or default
     */
    public long getLong(@NotNull String key, long defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.LONG);
    }

    /**
     * Reads a {@code float} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the float value or default
     */
    public float getFloat(@NotNull String key, float defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.FLOAT);
    }

    /**
     * Reads a {@code double} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the double value or default
     */
    public double getDouble(@NotNull String key, double defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.DOUBLE);
    }

    /**
     * Reads a {@code boolean} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param defaultValue the fallback value
     * @return the boolean value or default
     */
    public boolean getBoolean(@NotNull String key, boolean defaultValue) {
        return getOrDefault(key, defaultValue, Codecs.BOOLEAN);
    }

    /**
     * Reads a {@link List} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param elementType  the element class
     * @param defaultValue the fallback list
     * @param <E>          the element type
     * @return the list value or default
     */
    public <E> @NotNull List<E> getList(
        @NotNull String key,
        @NotNull Class<E> elementType,
        @NotNull List<E> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.listOf(elementType));
    }

    /**
     * Reads a {@link List} value using an explicit element codec, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param elementCodec the element codec
     * @param defaultValue the fallback list
     * @param <E>          the element type
     * @return the list value or default
     */
    public <E> @NotNull List<E> getList(
        @NotNull String key,
        @NotNull Codec<E> elementCodec,
        @NotNull List<E> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.listOf(elementCodec));
    }

    /**
     * Reads a {@link Set} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param elementType  the element class
     * @param defaultValue the fallback set
     * @param <E>          the element type
     * @return the set value or default
     */
    public <E> @NotNull Set<E> getSet(
        @NotNull String key,
        @NotNull Class<E> elementType,
        @NotNull Set<E> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.setOf(elementType));
    }

    /**
     * Reads a {@link Set} value using an explicit element codec, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param elementCodec the element codec
     * @param defaultValue the fallback set
     * @param <E>          the element type
     * @return the set value or default
     */
    public <E> @NotNull Set<E> getSet(
        @NotNull String key,
        @NotNull Codec<E> elementCodec,
        @NotNull Set<E> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.setOf(elementCodec));
    }

    /**
     * Reads a {@link Map} value, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param keyType      the map key class
     * @param valueType    the map value class
     * @param defaultValue the fallback map
     * @param <K>          the map key type
     * @param <V>          the map value type
     * @return the map value or default
     */
    public <K, V> @NotNull Map<K, V> getMap(
        @NotNull String key,
        @NotNull Class<K> keyType,
        @NotNull Class<V> valueType,
        @NotNull Map<K, V> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.mapOf(keyType, valueType));
    }

    /**
     * Reads a {@link Map} value using explicit codecs, returning {@code defaultValue} if missing or invalid.
     *
     * @param key          the key or dot-path
     * @param keyCodec     the map key codec
     * @param valueCodec   the map value codec
     * @param defaultValue the fallback map
     * @param <K>          the map key type
     * @param <V>          the map value type
     * @return the map value or default
     */
    public <K, V> @NotNull Map<K, V> getMap(
        @NotNull String key,
        @NotNull Codec<K> keyCodec,
        @NotNull Codec<V> valueCodec,
        @NotNull Map<K, V> defaultValue
    ) {
        return getOrDefault(key, defaultValue, Codecs.mapOf(keyCodec, valueCodec));
    }

    /**
     * Reads and decodes a value using the given codec, returning null if missing or invalid.
     *
     * @param key   the key or dot-path
     * @param codec the codec to decode with
     * @param <T>   the target type
     * @return the decoded value, or null
     */
    public <T> @Nullable T getOrNull(@NotNull String key, @NotNull Codec<T> codec) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(codec, "codec must not be null");
        var raw = resolveRaw(key);
        if (raw == null) return null;
        try {
            return codec.decode(raw);
        } catch (CodecException e) {
            return null;
        }
    }

    /**
     * Reads and decodes a value using the built-in codec for {@code type}, returning null if missing or invalid.
     *
     * @param key  the key or dot-path
     * @param type the target class
     * @param <T>  the target type
     * @return the decoded value, or null
     */
    public <T> @Nullable T getOrNull(@NotNull String key, @NotNull Class<T> type) {
        return getOrNull(key, Codecs.of(type));
    }

    /**
     * Reads and decodes a value using the given codec, returning empty if missing or invalid.
     *
     * @param key   the key or dot-path
     * @param codec the codec to decode with
     * @param <T>   the target type
     * @return the decoded value, or empty
     */
    public <T> Optional<T> getOptional(@NotNull String key, @NotNull Codec<T> codec) {
        return Optional.ofNullable(getOrNull(key, codec));
    }

    /**
     * Reads and decodes a value using the built-in codec for {@code type}, returning empty if missing or invalid.
     *
     * @param key  the key or dot-path
     * @param type the target class
     * @param <T>  the target type
     * @return the decoded value, or empty
     */
    public <T> Optional<T> getOptional(@NotNull String key, @NotNull Class<T> type) {
        return Optional.ofNullable(getOrNull(key, type));
    }

    /**
     * Gets a child section by key or dot-path. Returns the registered section if one exists,
     * or a read-only view over a nested map in the loaded data. Trying to register options or
     * change settings on a read-only view throws {@link UnsupportedOperationException}.
     *
     * @param key the section key or dot-path
     * @return the child section, or empty if not found
     */
    public @NotNull Optional<ConfigSection> getSection(@NotNull String key) {
        Objects.requireNonNull(key, "key must not be null");
        var registered = sections.get(key);
        if (registered != null) {
            return Optional.of(registered);
        }
        var raw = rawData.get(key);
        if (raw instanceof Map<?, ?> map) {
            return Optional.of(new ConfigSection(key, this, ConfigIO.normalizeMap(map)));
        }
        if (key.contains(".")) {
            var current = this;
            for (var segment : key.split("\\.", -1)) {
                var next = current.getSection(segment);
                if (next.isEmpty()) return Optional.empty();
                current = next.get();
            }
            return Optional.of(current);
        }
        return Optional.empty();
    }

    /**
     * Checks if the loaded data contains a non-null value for the given key or dot-path.
     *
     * @param key the key or dot-path to check
     * @return true if present in loaded data
     */
    public boolean contains(@NotNull String key) {
        Objects.requireNonNull(key, "key must not be null");
        return resolveRaw(key) != null;
    }

    /**
     * Returns all keys present directly in this section's loaded data.
     *
     * @return unmodifiable set of loaded keys
     */
    public @NotNull Set<String> keys() {
        return rawData.keySet();
    }

    /**
     * Decodes all entries in this section's loaded data into a map in file order.
     * At the root config level, internal metadata keys ({@link Config#VERSION_KEY} and
     * {@link Config#SOURCE_HASH_KEY}) are skipped. Entries that fail to decode are logged and skipped.
     *
     * @param valueCodec the codec for values
     * @param <V>        the value type
     * @return map of decoded entries
     */
    public <V> @NotNull Map<String, V> asMap(@NotNull Codec<V> valueCodec) {
        Objects.requireNonNull(valueCodec, "valueCodec must not be null");
        var result = new LinkedHashMap<String, V>();
        var isRoot = path.isRoot();
        for (var entry : rawData.entrySet()) {
            var entryKey = entry.getKey();
            if (isRoot && Versioning.isMetadataKey(entryKey)) continue;
            var raw = entry.getValue();
            if (raw == null) continue;
            try {
                result.put(entryKey, valueCodec.decode(raw));
            } catch (CodecException e) {
                Configured.LOGGER.log(
                    Level.WARNING,
                    "Skipping invalid entry \"" + path.child(entryKey) + "\": " + e.getMessage()
                );
            }
        }
        return result;
    }

    /**
     * Decodes all entries in this section's loaded data into a map in file order
     * using the built-in codec for {@code valueType}.
     *
     * @param valueType the value class
     * @param <V>       the value type
     * @return map of decoded entries
     */
    public <V> @NotNull Map<String, V> asMap(@NotNull Class<V> valueType) {
        return asMap(Codecs.of(valueType));
    }

    /**
     * Gets the path of this section within the config tree ({@link ConfigPath#ROOT} for the root {@link Config}).
     *
     * @return the config path
     */
    public @NotNull ConfigPath configPath() {
        return path;
    }

    /**
     * Gets the local key of this section, or null if this is the root {@link Config}.
     *
     * @return the section key, or null for root
     */
    public @Nullable String key() {
        return path.key();
    }

    /**
     * Gets the full dot-separated key path of this section, or null if this is the root {@link Config}.
     *
     * @return the full key path, or null for root
     */
    public @Nullable String fullKey() {
        return path.fullKey();
    }

    /**
     * Adds an alternative key for this section (for migrating renamed sections).
     *
     * @param key the alternative key
     * @return this section
     */
    public @NotNull ConfigSection alternativeKey(@NotNull String key) {
        requireMutable();
        if (path.isRoot()) {
            throw new IllegalStateException("Root config cannot have alternative keys");
        }
        alternativeKeys.add(Objects.requireNonNull(key, "key must not be null"));
        return this;
    }

    /**
     * Adds multiple alternative keys for this section.
     *
     * @param keys the alternative keys
     * @return this section
     */
    public @NotNull ConfigSection alternativeKeys(@NotNull Collection<String> keys) {
        Objects.requireNonNull(keys, "keys must not be null");
        for (var alt : keys) {
            alternativeKey(alt);
        }
        return this;
    }

    /**
     * Gets the description comment for this section.
     *
     * @return the description, or null
     */
    public @Nullable String description() {
        return description;
    }

    /**
     * Sets the description comment for this section.
     *
     * @param description the description
     * @return this section
     */
    public @NotNull ConfigSection description(@Nullable String description) {
        requireMutable();
        this.description = description != null
            ? description.trim()
            : null;
        return this;
    }

    @Override
    public ConfigSection header(@Nullable String header) {
        requireMutable();
        return super.header(header);
    }

    @Override
    public ConfigSection footer(@Nullable String footer) {
        requireMutable();
        return super.footer(footer);
    }

    /**
     * Appends default values to options created in this section (and its subsections) using block style.
     *
     * @return this section
     */
    public @NotNull ConfigSection appendDefaults() {
        return appendDefaults(DefaultFormatter.block());
    }

    /**
     * Appends default values to options created in this section (and its subsections) using the given formatter.
     * Pass {@code null} to turn off default value comments for this section and its subsections,
     * even if a parent section has them enabled.
     *
     * @param formatter the formatter, or null to disable
     * @return this section
     */
    public @NotNull ConfigSection appendDefaults(@Nullable DefaultFormatter formatter) {
        requireMutable();
        this.defaultFormatter = formatter;
        this.defaultFormatterSet = true;
        return this;
    }

    /**
     * Looks up a raw value by exact key first (supporting literal dotted keys), falling back
     * to walking nested maps segment-by-segment when {@code key} contains dots.
     */
    private @Nullable Object resolveRaw(@NotNull String key) {
        var snapshot = rawData;
        if (snapshot.containsKey(key)) {
            return snapshot.get(key);
        }
        if (!key.contains(".")) {
            return null;
        }
        Object current = snapshot;
        for (var segment : key.split("\\.", -1)) {
            if (!(current instanceof Map<?, ?> map) || !map.containsKey(segment)) {
                return null;
            }
            current = map.get(segment);
        }
        return current;
    }

    /**
     * Returns the active {@link DefaultFormatter} for options in this section, inheriting from
     * parent sections unless explicitly set (including set to null to disable) on this section.
     */
    private @Nullable DefaultFormatter effectiveDefaultFormatter() {
        if (defaultFormatterSet) return defaultFormatter;
        return parent != null
            ? parent.effectiveDefaultFormatter()
            : null;
    }

    /**
     * Returns the shared event bus for this section tree.
     */
    ConfigEventBus sectionEventBus() {
        return eventBus;
    }

    /**
     * Returns true if at least one option or subsection is registered in this section.
     */
    boolean hasRegisteredEntries() {
        return !entryOrder.isEmpty();
    }

    /**
     * Collects all registered options in this section and its subsections in declaration order,
     * without triggering {@link Config}'s lazy section class initialization.
     */
    Set<ConfigOption<?>> collectRegisteredOptions() {
        var result = new LinkedHashSet<ConfigOption<?>>();
        collectOptionsInto(result);
        return Collections.unmodifiableSet(result);
    }

    /**
     * Recursively appends registered options into {@code out} following {@code entryOrder}.
     */
    private void collectOptionsInto(Set<ConfigOption<?>> out) {
        for (var entryKey : entryOrder) {
            var option = options.get(entryKey);
            if (option != null) {
                out.add(option);
                continue;
            }
            var child = sections.get(entryKey);
            if (child != null) {
                child.collectOptionsInto(out);
            }
        }
    }

    /**
     * Populates this section's raw data, loads all registered options and child sections
     * using {@code keyGenerator}, and tracks any migrated alternative keys so they are not
     * re-saved as unregistered entries.
     */
    void loadFrom(@NotNull Map<String, Object> raw, @NotNull KeyGenerator keyGenerator) {
        var normalized = ConfigIO.normalizeMap(raw);
        this.rawData = Collections.unmodifiableMap(normalized);

        var migrated = new HashSet<String>();
        for (var option : options.values()) {
            var matchedKey = option.loadFrom(normalized, keyGenerator);
            if (matchedKey != null && !matchedKey.equals(option.key())) {
                migrated.add(matchedKey);
            }
        }

        for (var child : sections.values()) {
            var matchedKey = loadChildSection(child, normalized, keyGenerator);
            if (matchedKey != null && !matchedKey.equals(child.key())) {
                migrated.add(matchedKey);
            }
        }
        this.migratedKeys = Collections.unmodifiableSet(migrated);
    }

    /**
     * Converts this section and its children into a {@link WriteNode.Section} for serialization,
     * recording every written option in {@code savedOptionsOut} for save-event dispatch.
     */
    WriteNode.Section toWriteNode(@NotNull Set<SavePolicy> policies, @NotNull List<ConfigOption<?>> savedOptionsOut) {
        var entries = new LinkedHashMap<String, WriteNode>();

        for (var entryKey : entryOrder) {
            var option = options.get(entryKey);
            if (option != null) {
                if (option.shouldSave(policies)) {
                    entries.put(entryKey, option.toWriteNode());
                    savedOptionsOut.add(option);
                }
                continue;
            }
            var child = sections.get(entryKey);
            if (child != null) {
                entries.put(entryKey, child.toWriteNode(policies, savedOptionsOut));
            }
        }

        if (!policies.contains(SavePolicy.IGNORE_UNREGISTERED)) {
            appendUnregisteredEntries(entries);
        }

        var comments = new CommentMeta(header(), description, footer());
        return new WriteNode.Section(entries, comments);
    }

    /**
     * Appends unregistered non-null entries from {@code rawData} into {@code entries}, skipping
     * root metadata keys, registered entries, and migrated alternative keys.
     */
    private void appendUnregisteredEntries(Map<String, WriteNode> entries) {
        var currentMigrated = migratedKeys;
        var isRoot = path.isRoot();
        for (var entry : rawData.entrySet()) {
            var entryKey = entry.getKey();
            var value = entry.getValue();
            if (value == null) continue;
            if (isRoot && Versioning.isMetadataKey(entryKey)) continue;
            if (options.containsKey(entryKey) || sections.containsKey(entryKey)) continue;
            if (currentMigrated.contains(entryKey)) continue;
            var node = ConfigIO.rawToWriteNode(value);
            if (node != null) {
                entries.put(entryKey, node);
            }
        }
    }
}
