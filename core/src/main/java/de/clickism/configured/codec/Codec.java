/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Bidirectional converter between raw configuration values (primitives, strings, lists, maps)
 * and typed Java values.
 *
 * @param <T> the target Java type
 */
public interface Codec<T> {
    /**
     * Creates a codec from decode and encode functions.
     *
     * @param decode function to decode a raw object into {@code T}
     * @param encode function to encode {@code T} into a raw object
     * @param <T>    the target type
     * @throws CodecException if decoding or encoding fails
     * @return a new codec
     */
    static <T> Codec<T> of(
        @NotNull Function<Object, T> decode,
        @NotNull Function<T, Object> encode
    ) {
        return new Codec<>() {
            @Override
            public @NotNull T decode(Object raw) throws CodecException {
                if (raw == null) {
                    throw new CodecException("Cannot decode null value");
                }
                try {
                    var result = decode.apply(raw);
                    if (result == null) {
                        throw new CodecException("Decoded value must not be null");
                    }
                    return result;
                } catch (CodecException e) {
                    throw e;
                } catch (Exception e) {
                    throw new CodecException("Decoding failed: " + e.getMessage(), e);
                }
            }

            @Override
            public @NotNull Object encode(@NotNull T value) throws CodecException {
                try {
                    var result = encode.apply(value);
                    if (result == null) {
                        throw new CodecException("Encoded value must not be null");
                    }
                    return result;
                } catch (CodecException e) {
                    throw e;
                } catch (Exception e) {
                    throw new CodecException("Encoding failed: " + e.getMessage(), e);
                }
            }
        };
    }

    /**
     * Decodes a raw object into the target type.
     *
     * @param raw the raw object to decode
     * @return the decoded value of type T
     * @throws CodecException if decoding fails
     */
    @NotNull T decode(Object raw) throws CodecException;

    /**
     * Encodes a value of type T into a format-safe raw object
     * (primitive, String, List, or Map).
     *
     * @param value the value to encode
     * @return the encoded raw object
     * @throws CodecException if encoding fails
     */
    @NotNull Object encode(@NotNull T value) throws CodecException;

    /**
     * Maps this codec to another type using bidirectional conversion functions.
     *
     * @param to   function converting decoded values from {@code T} to {@code R}
     * @param from function converting values from {@code R} back to {@code T} for encoding
     * @param <R>  the mapped type
     * @return a new codec for type {@code R}
     */
    default <R> Codec<R> map(
        @NotNull Function<T, R> to,
        @NotNull Function<R, T> from
    ) {
        return new Codec<>() {
            @Override
            public @NotNull R decode(Object raw) throws CodecException {
                var decoded = Codec.this.decode(raw);
                try {
                    var mapped = to.apply(decoded);
                    if (mapped == null) {
                        throw new CodecException("Mapped value must not be null");
                    }
                    return mapped;
                } catch (CodecException e) {
                    throw e;
                } catch (Exception e) {
                    throw new CodecException("Failed to map value '" + decoded + "': " + e.getMessage(), e);
                }
            }

            @Override
            public @NotNull Object encode(@NotNull R value) throws CodecException {
                try {
                    var original = from.apply(value);
                    if (original == null) {
                        throw new CodecException("Cannot encode null value");
                    }
                    return Codec.this.encode(original);
                } catch (CodecException e) {
                    throw e;
                } catch (Exception e) {
                    throw new CodecException("Failed to encode value '" + value + "': " + e.getMessage(), e);
                }
            }
        };
    }

    /**
     * Creates a codec for a {@link List} of elements encoded/decoded with this codec.
     *
     * @return a list codec
     */
    default Codec<List<T>> listOf() {
        return Codecs.listOf(this);
    }

    /**
     * Creates a codec for a {@link Set} of elements encoded/decoded with this codec.
     *
     * @return a set codec
     */
    default Codec<Set<T>> setOf() {
        return Codecs.setOf(this);
    }
}
