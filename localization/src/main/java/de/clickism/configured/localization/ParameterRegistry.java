/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe registry caching parameter names declared via {@link Parameters} on enum {@link LocalizationKey}s.
 */
public final class ParameterRegistry {
    private static final String[] EMPTY = new String[0];
    private static final ConcurrentHashMap<Class<?>, Map<LocalizationKey, String[]>> CACHE = new ConcurrentHashMap<>();

    private ParameterRegistry() {}

    /**
     * Returns the parameter names declared via {@link Parameters} for the given key,
     * or an empty array if the key is not an annotated enum constant.
     *
     * @param key the localization key
     * @return a copy of the key's parameter names, or an empty array
     */
    public static @NotNull String[] getParameters(@Nullable LocalizationKey key) {
        if (!(key instanceof Enum<?> enumKey)) {
            return EMPTY;
        }
        var paramsByKey = CACHE.computeIfAbsent(enumKey.getDeclaringClass(), ParameterRegistry::scanEnumClass);
        var params = paramsByKey.get(key);
        return params == null || params.length == 0 ? EMPTY : params.clone();
    }

    /**
     * Scans all enum constants in {@code enumClass} for {@link Parameters} annotations
     * and returns an immutable lookup map.
     */
    private static Map<LocalizationKey, String[]> scanEnumClass(Class<?> enumClass) {
        var result = new HashMap<LocalizationKey, String[]>();
        for (var field : enumClass.getDeclaredFields()) {
            if (!field.isEnumConstant() || !field.isAnnotationPresent(Parameters.class)) {
                continue;
            }
            field.setAccessible(true);
            try {
                if (field.get(null) instanceof LocalizationKey key) {
                    var names = field.getAnnotation(Parameters.class).value();
                    if (names.length > 0) {
                        result.put(key, names.clone());
                    }
                }
            } catch (IllegalAccessException ignored) {
                // Skip inaccessible enum constant
            }
        }
        return Map.copyOf(result);
    }
}
