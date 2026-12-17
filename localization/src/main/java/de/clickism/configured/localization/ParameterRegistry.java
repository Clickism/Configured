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

/**
 * Thread-safe cache of parameter names declared via {@link Parameters} on enum {@link LocalizationKey}s.
 */
public final class ParameterRegistry {
    private static final String[] EMPTY = new String[0];
    private static final ClassValue<Map<LocalizationKey, String[]>> CACHE = new ClassValue<>() {
        @Override
        protected Map<LocalizationKey, String[]> computeValue(@NotNull Class<?> type) {
            return scanEnumClass(type);
        }
    };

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
        var paramsByKey = CACHE.get(enumKey.getDeclaringClass());
        var params = paramsByKey.get(key);
        return params == null || params.length == 0 ? EMPTY : params.clone();
    }

    /**
     * Scans all enum constants in {@code enumClass} for {@link Parameters} annotations
     * without calling {@code setAccessible(true)}, avoiding module access errors on Java 17+.
     */
    private static Map<LocalizationKey, String[]> scanEnumClass(Class<?> enumClass) {
        var constants = enumClass.getEnumConstants();
        if (constants == null || constants.length == 0) {
            return Map.of();
        }
        var constantsByName = new HashMap<String, LocalizationKey>(constants.length);
        for (var constant : constants) {
            if (constant instanceof Enum<?> enumConstant && constant instanceof LocalizationKey key) {
                constantsByName.put(enumConstant.name(), key);
            }
        }
        if (constantsByName.isEmpty()) {
            return Map.of();
        }
        var result = new HashMap<LocalizationKey, String[]>();
        for (var field : enumClass.getDeclaredFields()) {
            if (!field.isEnumConstant()) {
                continue;
            }
            var annotation = field.getAnnotation(Parameters.class);
            if (annotation == null) {
                continue;
            }
            var key = constantsByName.get(field.getName());
            var names = annotation.value();
            if (key != null && names.length > 0) {
                result.put(key, names.clone());
            }
        }
        return Map.copyOf(result);
    }
}
