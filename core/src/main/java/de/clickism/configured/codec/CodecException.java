/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

/**
 * Exception thrown when encoding or decoding a configuration value fails.
 */
public class CodecException extends RuntimeException {
    /**
     * Creates a new CodecException with the specified message.
     *
     * @param message the detail message
     */
    public CodecException(String message) {
        super(message);
    }

    /**
     * Creates a new CodecException with the specified message and cause.
     *
     * @param message the detail message
     * @param cause   the underlying cause
     */
    public CodecException(String message, Throwable cause) {
        super(message, cause);
    }
}
