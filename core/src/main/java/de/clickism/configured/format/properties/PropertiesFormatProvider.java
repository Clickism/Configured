/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format.properties;

import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.ConfigFormatProvider;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Built-in {@link ConfigFormatProvider} for {@code .properties} and {@code .kv} files.
 */
public class PropertiesFormatProvider extends ConfigFormatProvider {
    @Override
    public @Nullable ConfigFormat getFormatFor(@Nullable String extension) {
        if (extension == null) return null;
        return switch (extension.toLowerCase(Locale.ROOT)) {
            case "properties", "kv" -> PropertiesFormat.properties();
            default -> null;
        };
    }
}
