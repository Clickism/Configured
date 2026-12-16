/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format.properties;

import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.ConfigFormatProvider;
import org.jetbrains.annotations.Nullable;

/**
 * Built-in {@link ConfigFormatProvider} for {@code .properties} and {@code .kv} files.
 */
public class PropertiesFormatProvider extends ConfigFormatProvider {
    @Override
    public @Nullable ConfigFormat getFormatFor(String extension) {
        return switch (extension) {
            case "properties", "kv" -> PropertiesFormat.properties();
            default -> null;
        };
    }
}
