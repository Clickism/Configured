/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.json;

import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.ConfigFormatProvider;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Config format provider for JSON and JSONC.
 */
public class JsonFormatProvider extends ConfigFormatProvider {
    @Override
    public @Nullable ConfigFormat getFormatFor(@Nullable String extension) {
        if (extension == null) return null;
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "json" -> JsonFormat.json();
            case "jsonc" -> JsonFormat.jsonc();
            default -> null;
        };
    }
}
