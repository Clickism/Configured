/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import org.jetbrains.annotations.NotNull;

/**
 * Translates Java field names into configuration keys.
 * <p>
 * Components annotated with {@link SerializedName} bypass this naming strategy
 * and always use their declared name.
 */
@FunctionalInterface
public interface FieldNaming {
    /**
     * Keeps the exact Java field or record component name
     * (e.g. {@code maxPlayers} -> {@code maxPlayers}).
     */
    FieldNaming IDENTITY = name -> name;

    /**
     * Converts camelCase names to lower {@code snake_case}
     * (e.g. {@code maxPlayers} -> {@code max_players}, {@code httpURL} -> {@code http_url}).
     */
    FieldNaming SNAKE_CASE = name -> separateCamelCase(name, '_');

    /**
     * Converts camelCase names to lower {@code kebab-case}
     * (e.g. {@code maxPlayers} -> {@code max-players}, {@code httpURL} -> {@code http-url}).
     */
    FieldNaming KEBAB_CASE = name -> separateCamelCase(name, '-');

    /**
     * Splits a camelCase or PascalCase identifier using {@code separator} and lowercases uppercase letters,
     * preserving acronym boundaries (e.g. {@code maxHTTPConnections} -> {@code max_http_connections}).
     */
    private static String separateCamelCase(String name, char separator) {
        var len = name.length();
        var sb = new StringBuilder(len + 4);
        for (int i = 0; i < len; i++) {
            var c = name.charAt(i);
            if (Character.isUpperCase(c)) {
                if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != separator) {
                    var prevIsUpper = Character.isUpperCase(name.charAt(i - 1));
                    var nextIsLower = i + 1 < len && Character.isLowerCase(name.charAt(i + 1));
                    if (!prevIsUpper || nextIsLower) {
                        sb.append(separator);
                    }
                }
                sb.append(Character.toLowerCase(c));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /**
     * Translates a Java field or record component name into its configuration key.
     *
     * @param fieldName the Java field or record component name
     * @return the translated configuration key
     */
    @NotNull String translate(@NotNull String fieldName);
}
