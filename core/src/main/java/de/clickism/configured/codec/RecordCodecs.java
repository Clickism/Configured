/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.*;
import java.util.*;

/**
 * Reflective codec builder for Java {@code record} types.
 * <p>
 * Resolves component types recursively (built-in scalars/enums, {@link List}, {@link Set},
 * {@link Map}, {@link Optional}, and nested records), supports {@link SerializedName} and
 * {@link FieldNaming}, and handles self-/mutually-recursive records via lazy delegation.
 */
final class RecordCodecs {
    /**
     * Per-class caches for built-in {@link FieldNaming} strategies.
     */
    private static final ClassValue<Codec<?>> IDENTITY_CACHE = cacheFor(FieldNaming.IDENTITY);
    private static final ClassValue<Codec<?>> SNAKE_CASE_CACHE = cacheFor(FieldNaming.SNAKE_CASE);
    private static final ClassValue<Codec<?>> KEBAB_CASE_CACHE = cacheFor(FieldNaming.KEBAB_CASE);

    private RecordCodecs() {
        // Prevent instantiation
    }

    private static ClassValue<Codec<?>> cacheFor(FieldNaming naming) {
        return new ClassValue<>() {
            @Override
            protected Codec<?> computeValue(@NotNull Class<?> type) {
                return build(type, naming, new HashMap<>());
            }
        };
    }

    /**
     * Returns a codec for {@code recordClass} using {@code fieldNaming}.
     * <p>
     * Built-in {@link FieldNaming} strategies are cached per class via {@link ClassValue}.
     */
    @SuppressWarnings("unchecked")
    static <R extends Record> Codec<R> recordOf(@NotNull Class<R> recordClass, @NotNull FieldNaming fieldNaming) {
        Objects.requireNonNull(recordClass, "recordClass must not be null");
        Objects.requireNonNull(fieldNaming, "fieldNaming must not be null");
        if (!recordClass.isRecord()) {
            throw new IllegalArgumentException("Expected a record class, got: " + recordClass.getName());
        }
        rejectCollectionOrMap(recordClass);
        // Check cache
        if (fieldNaming == FieldNaming.IDENTITY) {
            return (Codec<R>) IDENTITY_CACHE.get(recordClass);
        }
        if (fieldNaming == FieldNaming.SNAKE_CASE) {
            return (Codec<R>) SNAKE_CASE_CACHE.get(recordClass);
        }
        if (fieldNaming == FieldNaming.KEBAB_CASE) {
            return (Codec<R>) KEBAB_CASE_CACHE.get(recordClass);
        }
        // Build codec
        return (Codec<R>) build(recordClass, fieldNaming, new HashMap<>());
    }

    private static void rejectCollectionOrMap(Class<?> recordClass) {
        if (Collection.class.isAssignableFrom(recordClass) || Map.class.isAssignableFrom(recordClass)) {
            throw new IllegalArgumentException(
                "Collection and Map types are not supported by recordOf: " + recordClass.getName()
            );
        }
    }

    /**
     * Builds a codec for {@code recordClass}, registering a {@link LazyCodec} placeholder in
     * {@code inProgress} first so self-referential and mutually recursive records resolve safely.
     */
    private static Codec<?> build(Class<?> recordClass, FieldNaming naming, Map<Class<?>, Codec<?>> inProgress) {
        rejectCollectionOrMap(recordClass);
        var existing = inProgress.get(recordClass);
        if (existing != null) {
            // Use existing codec if already built
            return existing;
        }

        // Build new codec
        var placeholder = new LazyCodec<Object>();
        inProgress.put(recordClass, placeholder);

        var components = recordClass.getRecordComponents();
        var paramTypes = Arrays.stream(components)
            .map(RecordComponent::getType)
            .toArray(Class<?>[]::new);
        Constructor<?> constructor;
        try {
            constructor = recordClass.getDeclaredConstructor(paramTypes);
            makeAccessible(constructor, "canonical constructor of " + recordClass.getName());
        } catch (NoSuchMethodException e) {
            throw new IllegalArgumentException("Could not find canonical constructor for " + recordClass.getName(), e);
        }

        // Create a list of component bindings
        var bindings = new ArrayList<ComponentBinding>(components.length);
        var usedKeys = new HashSet<String>();
        for (var component : components) {
            bindings.add(bindComponent(component, recordClass, naming, inProgress, usedKeys));
        }

        // Create codec
        Codec<Object> codec = Codec.of(
            raw -> decode(recordClass, constructor, bindings, raw),
            value -> encode(recordClass, bindings, value)
        );
        // Set the delegate of the placeholder to the actual codec and return it
        placeholder.setDelegate(codec);
        inProgress.put(recordClass, codec);
        return codec;
    }

    /**
     * Binds a single {@link RecordComponent}: makes its accessor accessible, resolves its primary
     * and alternate config keys (rejecting duplicates), unwraps {@link Optional}, and resolves its codec.
     */
    private static ComponentBinding bindComponent(
        RecordComponent component,
        Class<?> recordClass,
        FieldNaming naming,
        Map<Class<?>, Codec<?>> inProgress,
        Set<String> usedKeys
    ) {
        var javaName = component.getName();
        var accessor = component.getAccessor();
        makeAccessible(accessor, "accessor '" + javaName + "' of " + recordClass.getName());

        var annotation = component.getAnnotation(SerializedName.class);
        String primaryKey;
        List<String> alternates;
        if (annotation != null) {
            primaryKey = requireNonEmpty(annotation.value(), "@SerializedName", javaName, recordClass);
            var altList = new ArrayList<String>(annotation.alternates().length);
            for (var alt : annotation.alternates()) {
                requireNonEmpty(alt, "@SerializedName alternate", javaName, recordClass);
                if (!alt.equals(primaryKey) && !altList.contains(alt)) {
                    altList.add(alt);
                }
            }
            alternates = List.copyOf(altList);
        } else {
            primaryKey = requireNonEmpty(naming.translate(javaName), "FieldNaming result", javaName, recordClass);
            alternates = List.of();
        }

        if (!usedKeys.add(primaryKey)) {
            throw new IllegalArgumentException("Duplicate config key '" + primaryKey + "' in " + recordClass.getName());
        }
        for (var alt : alternates) {
            if (!usedKeys.add(alt)) {
                throw new IllegalArgumentException("Duplicate config key '" + alt + "' in " + recordClass.getName());
            }
        }

        try {
            var genericType = component.getGenericType();
            boolean optional = false;
            Type targetType = genericType;
            if (genericType instanceof ParameterizedType pt && pt.getRawType() == Optional.class) {
                optional = true;
                targetType = pt.getActualTypeArguments()[0];
            }
            var codec = resolveType(targetType, naming, inProgress);
            return new ComponentBinding(primaryKey, alternates, accessor, optional, codec);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                "Cannot create codec for component '" + javaName + "' in " + recordClass.getName()
                + ": " + e.getMessage(),
                e
            );
        }
    }

    /**
     * Resolves a {@link Codec} for a component or collection type argument, supporting
     * {@link List}, {@link Set}, {@link Map}, nested records (propagating {@code naming}),
     * and all built-in scalar/enum codecs via {@link Codecs#of(Class)}.
     */
    @SuppressWarnings("unchecked")
    private static Codec<Object> resolveType(Type type, FieldNaming naming, Map<Class<?>, Codec<?>> inProgress) {
        if (type instanceof ParameterizedType pt) {
            var raw = pt.getRawType();
            var args = pt.getActualTypeArguments();
            if (raw == List.class)
                return (Codec<Object>) (Codec<?>) Codecs.listOf(resolveType(args[0], naming, inProgress));
            if (raw == Set.class)
                return (Codec<Object>) (Codec<?>) Codecs.setOf(resolveType(args[0], naming, inProgress));
            if (raw == Map.class) {
                return (Codec<Object>) (Codec<?>) Codecs.mapOf(
                    resolveType(args[0], naming, inProgress),
                    resolveType(args[1], naming, inProgress)
                );
            }
            throw new IllegalArgumentException(
                "Unsupported parameterized type: " + type.getTypeName()
                + " (only List<E>, Set<E>, Map<K, V>, and component-level Optional<T> are supported)"
            );
        }
        if (type instanceof Class<?> clazz) {
            if (clazz.isRecord()) return (Codec<Object>) build(clazz, naming, inProgress);
            return (Codec<Object>) Codecs.of(clazz);
        }
        throw new IllegalArgumentException("Unsupported type: " + type.getTypeName());
    }

    /**
     * Decodes a raw map into an instance of {@code recordClass} via its canonical constructor.
     * Missing or {@code null} entries become {@link Optional#empty()} for optional components
     * and throw {@link CodecException} for required components.
     */
    private static Object decode(
        Class<?> recordClass,
        Constructor<?> constructor,
        List<ComponentBinding> bindings,
        Object raw
    ) {
        if (recordClass.isInstance(raw)) return raw;
        if (!(raw instanceof Map<?, ?> map)) {
            var actual = raw == null
                ? "null"
                : raw.getClass().getSimpleName();
            throw new CodecException("Expected " + recordClass.getSimpleName() + " (Map), got " + actual + " (" + raw + ")");
        }

        var args = new Object[bindings.size()];
        for (int i = 0; i < bindings.size(); i++) {
            var binding = bindings.get(i);
            var key = findKey(map, binding);
            var rawValue = key != null
                ? map.get(key)
                : null;
            if (rawValue == null) {
                if (binding.optional()) {
                    args[i] = Optional.empty();
                    continue;
                }
                throw new CodecException(
                    "Missing required field '" + binding.primaryKey() + "' for " + recordClass.getSimpleName()
                );
            }
            try {
                var decoded = binding.codec().decode(rawValue);
                args[i] = binding.optional()
                    ? Optional.of(decoded)
                    : decoded;
            } catch (CodecException e) {
                throw new CodecException(
                    "Invalid field '" + binding.primaryKey() + "' in " + recordClass.getSimpleName()
                    + ": " + e.getMessage(),
                    e
                );
            }
        }

        try {
            return constructor.newInstance(args);
        } catch (InvocationTargetException e) {
            var cause = e.getCause() != null ? e.getCause() : e;
            throw new CodecException("Failed to construct " + recordClass.getSimpleName() + ": " + cause.getMessage(), cause);
        } catch (ReflectiveOperationException e) {
            throw new CodecException("Failed to construct " + recordClass.getSimpleName() + ": " + e.getMessage(), e);
        }
    }

    /**
     * Encodes a record instance into an insertion-ordered map keyed by its configured field names.
     * Empty {@link Optional} components are omitted; {@code null} required components throw {@link CodecException}.
     */
    private static Map<String, Object> encode(
        Class<?> recordClass,
        List<ComponentBinding> bindings,
        Object value
    ) {
        var encoded = new LinkedHashMap<String, Object>(bindings.size());
        for (var binding : bindings) {
            Object componentValue;
            try {
                componentValue = binding.accessor().invoke(value);
            } catch (InvocationTargetException e) {
                var cause = e.getCause() != null ? e.getCause() : e;
                throw new CodecException(
                    "Failed to read field '" + binding.primaryKey() + "' from " + recordClass.getSimpleName()
                    + ": " + cause.getMessage(),
                    cause
                );
            } catch (IllegalAccessException e) {
                throw new CodecException(
                    "Cannot access field '" + binding.primaryKey() + "' on " + recordClass.getSimpleName(), e
                );
            }

            if (binding.optional()) {
                if (componentValue instanceof Optional<?> opt && opt.isPresent()) {
                    encoded.put(binding.primaryKey(), encodeValue(binding, opt.get(), recordClass));
                }
                continue;
            }
            if (componentValue == null) {
                throw new CodecException(
                    "Field '" + binding.primaryKey() + "' in " + recordClass.getSimpleName()
                    + " must not be null (use Optional<T> for optional fields)"
                );
            }
            encoded.put(binding.primaryKey(), encodeValue(binding, componentValue, recordClass));
        }
        return encoded;
    }

    /**
     * Encodes a single component value, wrapping any {@link CodecException} with field and record context.
     */
    private static Object encodeValue(ComponentBinding binding, Object value, Class<?> recordClass) {
        try {
            return binding.codec().encode(value);
        } catch (CodecException e) {
            throw new CodecException(
                "Failed to encode field '" + binding.primaryKey() + "' in " + recordClass.getSimpleName()
                + ": " + e.getMessage(),
                e
            );
        }
    }

    /**
     * Returns the first key present in {@code map} matching {@code binding}'s primary key or
     * any of its alternate keys in order, or {@code null} if none exist.
     */
    private static @Nullable String findKey(Map<?, ?> map, ComponentBinding binding) {
        if (map.containsKey(binding.primaryKey())) return binding.primaryKey();
        for (var alt : binding.alternates()) {
            if (map.containsKey(alt)) return alt;
        }
        return null;
    }

    /**
     * Validates that a resolved key name is non-null and non-empty.
     */
    private static String requireNonEmpty(@Nullable String key, String source, String javaName, Class<?> ownerClass) {
        if (key == null || key.isEmpty()) {
            throw new IllegalArgumentException(
                source + " for component '" + javaName + "' in " + ownerClass.getName() + " must not be empty"
            );
        }
        return key;
    }

    /**
     * Enables reflective access on {@code accessible}.
     *
     * @throws IllegalArgumentException if access cannot be granted.
     */
    private static void makeAccessible(AccessibleObject accessible, String description) {
        try {
            accessible.setAccessible(true);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("Cannot reflectively access " + description + ": " + e.getMessage(), e);
        }
    }

    /**
     * Precomputed metadata and codec for a single {@link RecordComponent}.
     */
    private record ComponentBinding(
        String primaryKey,
        List<String> alternates,
        Method accessor,
        boolean optional,
        Codec<Object> codec
    ) {}

    /**
     * Lazy delegating placeholder used while building self-referential or mutually recursive record codecs.
     */
    private static final class LazyCodec<T> implements Codec<T> {
        private volatile @Nullable Codec<T> delegate;

        void setDelegate(@Nullable Codec<T> delegate) {
            this.delegate = delegate;
        }

        private Codec<T> delegate() {
            var d = delegate;
            if (d == null) {
                throw new IllegalStateException("Recursive codec accessed before initialization completed");
            }
            return d;
        }

        @Override
        public @NotNull T decode(@NotNull Object raw) throws CodecException {
            return delegate().decode(raw);
        }

        @Override
        public @NotNull Object encode(@NotNull T value) throws CodecException {
            return delegate().encode(value);
        }
    }
}
