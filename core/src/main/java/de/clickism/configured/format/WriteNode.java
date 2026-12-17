/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import org.jetbrains.annotations.NotNull;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Format-independent tree representation passed to {@link ConfigFormat} when writing configuration files.
 * <p>
 * Every leaf {@link Value} already holds a format-safe encoded value produced
 * by a {@link de.clickism.configured.codec.Codec Codec} and is ready to be written by the format.
 */
public sealed interface WriteNode permits WriteNode.Section, WriteNode.Value {
    /**
     * Gets the comment metadata attached to this node.
     *
     * @return the comment metadata (never null)
     */
    @NotNull CommentMeta comments();

    /**
     * A section node containing ordered child entries (options or nested sections).
     *
     * @param entries  ordered map of entry keys to child nodes
     * @param comments comment metadata for this section
     */
    record Section(
        @NotNull Map<String, WriteNode> entries,
        @NotNull CommentMeta comments
    ) implements WriteNode {
        /**
         * Creates a section node, defensively copying entries into an unmodifiable insertion-ordered map.
         *
         * @param entries  ordered map of entry keys to child nodes
         * @param comments comment metadata for this section
         */
        public Section {
            Objects.requireNonNull(entries, "entries must not be null");
            Objects.requireNonNull(comments, "comments must not be null");
            entries = Collections.unmodifiableMap(new LinkedHashMap<>(entries));
        }

        /**
         * Creates a section node with empty comments.
         *
         * @param entries ordered map of entry keys to child nodes
         * @return a new section node
         */
        public static Section of(@NotNull Map<String, WriteNode> entries) {
            return new Section(entries, CommentMeta.EMPTY);
        }
    }

    /**
     * A leaf value node holding an already codec-encoded value.
     *
     * @param encodedValue the format-safe encoded value
     * @param comments     comment metadata for this value
     */
    record Value(
        @NotNull Object encodedValue,
        @NotNull CommentMeta comments
    ) implements WriteNode {
        /**
         * Creates a value node, verifying that both value and comments are non-null.
         *
         * @param encodedValue the format-safe encoded value
         * @param comments     comment metadata for this value
         */
        public Value {
            Objects.requireNonNull(encodedValue, "encodedValue must not be null");
            Objects.requireNonNull(comments, "comments must not be null");
        }
        /**
         * Creates a value node with empty comments.
         *
         * @param encodedValue the format-safe encoded value
         * @return a new value node
         */
        public static Value of(@NotNull Object encodedValue) {
            return new Value(encodedValue, CommentMeta.EMPTY);
        }
    }
}
