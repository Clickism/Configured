/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single-pass placeholder formatter supporting named parameters, positional parameters,
 * and capitalization via a {@code ^} prefix (e.g. {@code {^user}}).
 */
final class MessageFormatter {
    private MessageFormatter() {}

    /**
     * Formats {@code template} using {@code paramNames} mapped positionally to {@code args}.
     * When {@code paramNames} is empty, arguments are bound to numeric indices ({@code "0"}, {@code "1"}, ...).
     */
    static @NotNull String format(
        @NotNull String template,
        @NotNull String parameterFormat,
        @Nullable String[] paramNames,
        @Nullable Object... args
    ) {
        if (args == null || args.length == 0 || template.isEmpty()) {
            return template;
        }
        var params = new LinkedHashMap<String, Object>();
        if (paramNames != null && paramNames.length > 0) {
            int count = Math.min(paramNames.length, args.length);
            for (int i = 0; i < count; i++) {
                var name = paramNames[i];
                if (name != null && !name.isEmpty()) {
                    params.putIfAbsent(name, args[i]);
                }
            }
        } else {
            for (int i = 0; i < args.length; i++) {
                params.put(String.valueOf(i), args[i]);
            }
        }
        return format(template, parameterFormat, params);
    }

    /**
     * Formats {@code template} in a single left-to-right pass using the provided named parameters.
     * Supports both plain ({@code {name}}) and capitalized ({@code {^name}}) placeholders without
     * double-substituting placeholders that appear inside parameter values.
     */
    static @NotNull String format(
        @NotNull String template,
        @NotNull String parameterFormat,
        @Nullable Map<String, ?> params
    ) {
        if (params == null || params.isEmpty() || template.isEmpty()) {
            return template;
        }
        var replacements = new ArrayList<Replacement>(params.size() * 2);
        for (var entry : params.entrySet()) {
            var name = entry.getKey();
            if (name == null || name.isEmpty()) continue;
            var value = String.valueOf(entry.getValue());

            var plainToken = String.format(parameterFormat, name);
            if (!plainToken.isEmpty() && template.contains(plainToken)) {
                replacements.add(new Replacement(plainToken, value));
            }
            var capToken = String.format(parameterFormat, "^" + name);
            if (!capToken.isEmpty() && template.contains(capToken)) {
                replacements.add(new Replacement(capToken, capitalize(value)));
            }
        }
        if (replacements.isEmpty()) {
            return template;
        }

        var result = new StringBuilder(template.length());
        int cursor = 0;
        while (cursor < template.length()) {
            int bestIdx = -1;
            Replacement best = null;
            for (var replacement : replacements) {
                int idx = template.indexOf(replacement.token(), cursor);
                if (idx < 0) continue;
                if (bestIdx < 0 || idx < bestIdx
                    || (idx == bestIdx && replacement.token().length() > best.token().length())) {
                    bestIdx = idx;
                    best = replacement;
                }
            }
            if (best == null) {
                result.append(template, cursor, template.length());
                break;
            }
            result.append(template, cursor, bestIdx);
            result.append(best.value());
            cursor = bestIdx + best.token().length();
        }
        return result.toString();
    }

    /**
     * Capitalizes the first Unicode code point of {@code value} using title case.
     */
    static @NotNull String capitalize(@NotNull String value) {
        if (value.isEmpty()) return value;
        int first = value.codePointAt(0);
        int titled = Character.toTitleCase(first);
        if (titled == first) return value;
        int charCount = Character.charCount(first);
        var sb = new StringBuilder(value.length());
        sb.appendCodePoint(titled);
        sb.append(value, charCount, value.length());
        return sb.toString();
    }

    private record Replacement(String token, String value) {}
}
