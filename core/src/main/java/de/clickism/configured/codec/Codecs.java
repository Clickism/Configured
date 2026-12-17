/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import org.jetbrains.annotations.NotNull;

import java.util.*;
import java.util.function.Function;

/**
 * Built-in {@link Codec} instances for common Java types.
 */
public interface Codecs {

    /**
     * Codec for {@link String} values.
     */
    Codec<String> STRING = Codec.of(
        raw -> {
            if (raw instanceof String s) {
                return s;
            }
            throw expected("String", raw);
        },
        value -> value
    );

    /**
     * Codec for {@link Boolean} values.
     */
    Codec<Boolean> BOOLEAN = Codec.of(
        raw -> {
            if (raw instanceof Boolean b) {
                return b;
            }
            throw expected("Boolean", raw);
        },
        value -> value
    );

    /**
     * Codec for {@link Byte} values.
     */
    Codec<Byte> BYTE = numberCodec("Byte", Number::byteValue);

    /**
     * Codec for {@link Short} values.
     */
    Codec<Short> SHORT = numberCodec("Short", Number::shortValue);

    /**
     * Codec for {@link Integer} values.
     */
    Codec<Integer> INT = numberCodec("Integer", Number::intValue);

    /**
     * Codec for {@link Long} values.
     */
    Codec<Long> LONG = numberCodec("Long", Number::longValue);

    /**
     * Codec for {@link Float} values.
     */
    Codec<Float> FLOAT = numberCodec("Float", Number::floatValue);

    /**
     * Codec for {@link Double} values.
     */
    Codec<Double> DOUBLE = numberCodec("Double", Number::doubleValue);

    /**
     * Codec for {@link Character} values (encoded as single-character strings).
     */
    Codec<Character> CHARACTER = Codec.of(
        raw -> {
            if (raw instanceof Character c) {
                return c;
            }
            if (raw instanceof String s) {
                if (s.length() != 1) {
                    throw new CodecException("Expected single-character string, got: " + s);
                }
                return s.charAt(0);
            }
            throw expected("Character", raw);
        },
        String::valueOf
    );

    /**
     * Codec for {@link UUID} values (encoded as strings).
     */
    Codec<UUID> UUID = STRING.map(
        java.util.UUID::fromString,
        java.util.UUID::toString
    );

    /**
     * Pass-through codec that accepts and returns raw format values unchanged.
     */
    Codec<Object> RAW = Codec.of(raw -> raw, value -> value);

    /**
     * Creates a codec for an {@link Enum} type.
     * Encodes constants as their {@link Enum#name()} and decodes strings case-insensitively.
     *
     * @param enumClass the enum class
     * @param <E>       the enum type
     * @return an enum codec
     */
    static <E extends Enum<E>> @NotNull Codec<E> enumOf(@NotNull Class<E> enumClass) {
        Objects.requireNonNull(enumClass, "enumClass must not be null");
        var constants = enumClass.getEnumConstants();
        if (constants == null) {
            throw new IllegalArgumentException("Expected an enum class, got: " + enumClass.getName());
        }
        return Codec.of(
            raw -> {
                if (enumClass.isInstance(raw)) {
                    return enumClass.cast(raw);
                }
                if (raw instanceof String name) {
                    for (E constant : constants) {
                        var constantName = constant.name();
                        if (constantName.equals(name) || constantName.equalsIgnoreCase(name)) {
                            return constant;
                        }
                    }
                    throw new CodecException(
                        "Invalid enum constant '" + name + "' for " + enumClass.getSimpleName()
                    );
                }
                throw expected(enumClass.getSimpleName(), raw);
            },
            Enum::name
        );
    }

    /**
     * Creates a codec for a {@link List} using the given element codec.
     *
     * @param elementCodec the codec for list elements
     * @param <E>          the element type
     * @return a list codec
     */
    static <E> @NotNull Codec<List<E>> listOf(@NotNull Codec<E> elementCodec) {
        Objects.requireNonNull(elementCodec, "elementCodec must not be null");
        return Codec.of(
            raw -> {
                if (!(raw instanceof Collection<?> collection)) {
                    throw expected("List", raw);
                }
                var result = new ArrayList<E>(collection.size());
                var index = 0;
                for (var element : collection) {
                    if (element == null) {
                        throw new CodecException("List element at index " + index + " must not be null");
                    }
                    try {
                        result.add(elementCodec.decode(element));
                    } catch (CodecException e) {
                        throw new CodecException(
                            "Invalid list element at index " + index + ": " + e.getMessage(), e
                        );
                    }
                    index++;
                }
                return result;
            },
            list -> {
                var encoded = new ArrayList<>(list.size());
                var index = 0;
                for (var element : list) {
                    if (element == null) {
                        throw new CodecException("List element at index " + index + " must not be null");
                    }
                    try {
                        encoded.add(elementCodec.encode(element));
                    } catch (CodecException e) {
                        throw new CodecException(
                            "Failed to encode list element at index " + index + ": " + e.getMessage(), e
                        );
                    }
                    index++;
                }
                return encoded;
            }
        );
    }

    /**
     * Creates a codec for a {@link List} using the built-in codec for the given element class.
     *
     * @param elementClass the element class
     * @param <E>          the element type
     * @return a list codec
     */
    static <E> Codec<List<E>> listOf(@NotNull Class<E> elementClass) {
        return listOf(of(elementClass));
    }

    /**
     * Creates a codec for an ordered {@link Set} using the given element codec.
     *
     * @param elementCodec the codec for set elements
     * @param <E>          the element type
     * @return a set codec
     */
    static <E> Codec<Set<E>> setOf(@NotNull Codec<E> elementCodec) {
        return listOf(elementCodec).map(
            LinkedHashSet::new,
            ArrayList::new
        );
    }

    /**
     * Creates a codec for a {@link Set} using the built-in codec for the given element class.
     *
     * @param elementClass the element class
     * @param <E>          the element type
     * @return a set codec
     */
    static <E> Codec<Set<E>> setOf(@NotNull Class<E> elementClass) {
        return setOf(of(elementClass));
    }

    /**
     * Creates a codec for an insertion-ordered {@link Map} using the given key and value codecs.
     * Supports arbitrary nesting (e.g. maps of maps, maps of lists).
     *
     * @param keyCodec   the codec for map keys
     * @param valueCodec the codec for map values
     * @param <K>        the key type
     * @param <V>        the value type
     * @return a map codec
     */
    static <K, V> Codec<Map<K, V>> mapOf(@NotNull Codec<K> keyCodec, @NotNull Codec<V> valueCodec) {
        Objects.requireNonNull(keyCodec, "Key codec must not be null");
        Objects.requireNonNull(valueCodec, "Value codec must not be null");
        return Codec.of(
            raw -> {
                if (!(raw instanceof Map<?, ?> map)) {
                    throw expected("Map", raw);
                }
                // Use LinkedHashMap to preserve insertion order
                var result = new LinkedHashMap<K, V>(map.size());
                for (var entry : map.entrySet()) {
                    var rawKey = entry.getKey();
                    var rawValue = entry.getValue();
                    if (rawKey == null) {
                        throw new CodecException("Map key must not be null");
                    }
                    if (rawValue == null) {
                        throw new CodecException("Map value for key '" + rawKey + "' must not be null");
                    }
                    // Decode key
                    K key;
                    try {
                        key = decodeMapKey(keyCodec, rawKey);
                    } catch (CodecException e) {
                        throw new CodecException("Invalid map key '" + rawKey + "': " + e.getMessage(), e);
                    }
                    // Decode value
                    V value;
                    try {
                        value = valueCodec.decode(rawValue);
                    } catch (CodecException e) {
                        throw new CodecException("Invalid map value for key '" + key + "': " + e.getMessage(), e);
                    }
                    result.put(key, value);
                }
                return result;
            },
            map -> {
                var encoded = new LinkedHashMap<>(map.size());
                for (var entry : map.entrySet()) {
                    var key = entry.getKey();
                    var value = entry.getValue();
                    if (key == null) {
                        throw new CodecException("Map key must not be null");
                    }
                    if (value == null) {
                        throw new CodecException("Map value for key '" + key + "' must not be null");
                    }
                    // Encode key
                    Object encodedKey;
                    try {
                        encodedKey = keyCodec.encode(key);
                    } catch (CodecException e) {
                        throw new CodecException("Failed to encode map key '" + key + "': " + e.getMessage(), e);
                    }
                    // Encode value
                    Object encodedValue;
                    try {
                        encodedValue = valueCodec.encode(value);
                    } catch (CodecException e) {
                        throw new CodecException("Failed to encode map value for key '" + key + "': " + e.getMessage(), e);
                    }
                    encoded.put(encodedKey, encodedValue);
                }
                return encoded;
            }
        );
    }

    /**
     * Creates a codec for a {@link Map} using the built-in codecs for the given key and value classes.
     *
     * @param keyClass   the key class
     * @param valueClass the value class
     * @param <K>        the key type
     * @param <V>        the value type
     * @return a map codec
     */
    static <K, V> Codec<Map<K, V>> mapOf(@NotNull Class<K> keyClass, @NotNull Class<V> valueClass) {
        Objects.requireNonNull(keyClass, "Key class must not be null");
        Objects.requireNonNull(valueClass, "Value class must not be null");
        return mapOf(of(keyClass), of(valueClass));
    }

    /**
     * Creates a reflective codec for a Java {@code record} type using exact component names.
     * <p>
     * Component types are resolved recursively, supporting primitives, strings, enums, UUIDs,
     * {@link List}, {@link Set}, {@link Map}, {@link Optional}, and nested records.
     * <p>
     * Individual components can override their key via {@link SerializedName}.
     *
     * @param recordClass the record class
     * @param <R>         the record type
     * @return a record codec
     * @throws IllegalArgumentException if {@code recordClass} is not a record or has unsupported component types
     */
    static <R extends Record> Codec<R> recordOf(@NotNull Class<R> recordClass) {
        return RecordCodecs.recordOf(recordClass, FieldNaming.IDENTITY);
    }

    /**
     * Creates a reflective codec for a Java {@code record} type using the given {@link FieldNaming} strategy.
     * <p>
     * The naming strategy propagates to nested records. Components annotated with
     * {@link SerializedName} always use their declared name.
     *
     * @param recordClass the record class
     * @param fieldNaming strategy to translate component names to config keys
     * @param <R>         the record type
     * @return a record codec
     * @throws IllegalArgumentException if {@code recordClass} is not a record or has unsupported component types
     */
    static <R extends Record> Codec<R> recordOf(@NotNull Class<R> recordClass, @NotNull FieldNaming fieldNaming) {
        return RecordCodecs.recordOf(recordClass, fieldNaming);
    }

    /**
     * Returns the built-in codec for the specified class (primitives, wrappers, {@link String},
     * {@link UUID}, {@link Enum}, and non-collection Java {@code record} types).
     *
     * @param clazz the target class
     * @param <T>   the target type
     * @return the matching codec
     * @throws IllegalArgumentException if no built-in codec exists for the given class
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static <T> @NotNull Codec<T> of(@NotNull Class<T> clazz) {
        Objects.requireNonNull(clazz, "clazz must not be null");
        // Handle primitive types and their wrappers
        if (clazz == String.class) return (Codec<T>) STRING;
        if (clazz == Boolean.class || clazz == boolean.class) return (Codec<T>) BOOLEAN;
        if (clazz == Byte.class || clazz == byte.class) return (Codec<T>) BYTE;
        if (clazz == Short.class || clazz == short.class) return (Codec<T>) SHORT;
        if (clazz == Integer.class || clazz == int.class) return (Codec<T>) INT;
        if (clazz == Long.class || clazz == long.class) return (Codec<T>) LONG;
        if (clazz == Float.class || clazz == float.class) return (Codec<T>) FLOAT;
        if (clazz == Double.class || clazz == double.class) return (Codec<T>) DOUBLE;
        if (clazz == Character.class || clazz == char.class) return (Codec<T>) CHARACTER;
        if (clazz == UUID.class) return (Codec<T>) UUID;
        if (clazz == Object.class) return (Codec<T>) RAW;

        // Handle enums
        if (clazz.isEnum()) return (Codec<T>) enumOf((Class<? extends Enum>) clazz);
        if (Enum.class.isAssignableFrom(clazz) && clazz.getSuperclass() != null && clazz.getSuperclass().isEnum()) {
            return (Codec<T>) enumOf((Class<? extends Enum>) clazz.getSuperclass());
        }

        // Handle collections
        if (List.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException("Cannot infer element type for List. Use Codecs.listOf(...) instead.");
        }
        if (Set.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException("Cannot infer element type for Set. Use Codecs.setOf(...) instead.");
        }
        if (Map.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException("Cannot infer key/value types for Map. Use Codecs.mapOf(...) instead.");
        }
        if (Collection.class.isAssignableFrom(clazz)) {
            throw new IllegalArgumentException("Cannot infer element type for Collection. Use Codecs.listOf(...) or Codecs.setOf(...) instead.");
        }
        if (clazz == Optional.class) {
            throw new IllegalArgumentException("Cannot infer value type for Optional.");
        }

        // Handle records
        if (clazz.isRecord()) {
            return (Codec<T>) recordOf((Class<? extends Record>) clazz);
        }
        throw new IllegalArgumentException("No built-in codec for type: " + clazz.getName());
    }

    /**
     * Infers a built-in codec from an example value (such as a config option's default value).
     *
     * @param example the non-null example value
     * @param <T>     the target type
     * @return the inferred codec
     * @throws NullPointerException     if {@code example} is null
     * @throws IllegalArgumentException if {@code example} has no built-in codec
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    static <T> @NotNull Codec<T> inferredFrom(@NotNull T example) {
        Objects.requireNonNull(example, "example must not be null");
        if (example instanceof Enum<?> enumValue) {
            return (Codec<T>) enumOf((Class<? extends Enum>) enumValue.getDeclaringClass());
        }
        return of((Class<T>) example.getClass());
    }

    /**
     * Creates a number codec for the specified type name and converter function.
     *
     * @param typeName  the name of the number type (for error messages)
     * @param converter the function to convert a Number to the target type
     * @param <N>       the target number type
     * @return a number codec
     */
    private static <N extends Number> Codec<N> numberCodec(
        String typeName,
        Function<Number, N> converter
    ) {
        return Codec.of(
            raw -> {
                if (raw instanceof Number number) {
                    return converter.apply(number);
                }
                throw expected(typeName, raw);
            },
            value -> value
        );
    }

    /**
     * Decodes a map key, falling back to parsing scalar string representations (boolean, integer,
     * floating-point) when the format serialized a non-string key as a JSON/YAML string.
     */
    private static <K> K decodeMapKey(Codec<K> keyCodec, Object rawKey) throws CodecException {
        try {
            return keyCodec.decode(rawKey);
        } catch (CodecException original) {
            if (!(rawKey instanceof String s)) {
                throw original;
            }
            var parsed = parseScalarKey(s);
            if (parsed == null) {
                throw original;
            }
            try {
                return keyCodec.decode(parsed);
            } catch (CodecException ignored) {
                throw original;
            }
        }
    }

    /**
     * Attempts to parse a stringified map key as a Boolean, Long, or Double, returning null if none match.
     */
    private static Object parseScalarKey(String s) {
        if ("true".equals(s)) return Boolean.TRUE;
        if ("false".equals(s)) return Boolean.FALSE;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException ignored) {
            // Try floating-point below
        }
        try {
            var d = Double.parseDouble(s);
            return Double.isFinite(d)
                ? d
                : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /**
     * Creates a CodecException with a message indicating the expected type and the actual value.
     *
     * @param expectedType the expected type as a string
     * @param actual       the actual value
     * @return a CodecException with a descriptive message
     */
    private static CodecException expected(String expectedType, Object actual) {
        String actualType = actual == null
            ? "null"
            : actual.getClass().getSimpleName();
        return new CodecException("Expected " + expectedType + ", got " + actualType + " (" + actual + ")");
    }
}
