/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import java.lang.annotation.*;

/**
 * Declares placeholder parameter names for an enum constant implementing {@link LocalizationKey}.
 * <p>
 * Only inspected on enum constants; for non-enum keys use {@link LocalizationKey#of(String, String...)}.
 * <p>
 * Example:
 * <blockquote><pre>
 * enum Keys implements LocalizationKey {
 *    {@literal @}Parameters({"user", "attempts"})
 *     WARN_LOGIN_ATTEMPTS,
 *    {@literal @}Parameters("username")
 *     USER_NOT_FOUND
 * }</pre></blockquote>
 * In translations, placeholders match the configured parameter format (default {@code {name}},
 * or {@code {^name}} to capitalize the value).
 */
@Documented
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
public @interface Parameters {
    /**
     * Parameter names in the order arguments are passed to {@link Localization#get(LocalizationKey, Object...)}.
     *
     * @return the parameter names
     */
    String[] value() default {};
}
