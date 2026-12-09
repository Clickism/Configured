/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import org.jetbrains.annotations.Nullable;

/**
 * Immutable comment metadata attached to a configuration section or option when writing.
 *
 * @param header      optional header comment written above the node
 * @param description optional description comment written directly above the node
 * @param footer      optional footer comment written below the node
 */
public record CommentMeta(
    @Nullable String header,
    @Nullable String description,
    @Nullable String footer
) {
    /**
     * Empty comment metadata with no header, description, or footer.
     */
    public static final CommentMeta EMPTY = new CommentMeta(null, null, null);

    /**
     * Checks whether all comment fields are null.
     *
     * @return true if no header, description, or footer is set
     */
    public boolean isEmpty() {
        return header == null && description == null && footer == null;
    }
}
