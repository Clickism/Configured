/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import java.lang.annotation.*;

/**
 * Overrides the configuration key name for a record component
 * when serialized by {@link Codecs#recordOf}.
 * <p>
 * When present, {@link #value()} takes precedence over any {@link FieldNaming} strategy.
 * Optional {@link #alternates()} keys are checked on decode if the primary key is absent.
 * <p>
 * Example:
 * <blockquote><pre>
 * record ServerConfig(
 *     {@literal @}SerializedName(value = "max_players", alternates = {"maxPlayers"})
 *     int maxPlayers
 * ) {}
 * </pre></blockquote>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.RECORD_COMPONENT)
public @interface SerializedName {
    /**
     * The primary configuration key name used when encoding and decoding.
     *
     * @return the primary key name
     */
    String value();

    /**
     * Alternative key names accepted on decode if the primary key is absent.
     *
     * @return alternative key names
     */
    String[] alternates() default {};
}
