/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import org.jetbrains.annotations.NotNull;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Objects;

/**
 * Abstract base class for configuration file formats (e.g., Properties, YAML, JSON, JSONC).
 * <p>
 * Subclasses implement {@link #read(Reader)} and {@link #write(Writer, WriteNode.Section)}.
 * UTF-8 file and stream handling is provided by this base class.
 */
public abstract class ConfigFormat {
    /**
     * Whether to separate config options with blank lines.
     */
    protected boolean separateConfigOptions = true;

    /**
     * Whether to write comments (headers, descriptions, footers).
     */
    protected boolean writeComments = true;

    /**
     * Number of spaces per indentation level.
     */
    protected int indentSize = 2;

    /**
     * Reads configuration data from a character reader and returns it as a map.
     *
     * @param reader the reader to read from
     * @return the parsed data map (empty map if input is empty)
     * @throws Exception if an error occurs while parsing
     */
    public abstract @NotNull Map<String, Object> read(
        @NotNull Reader reader
    ) throws Exception;

    /**
     * Writes a document tree to a character writer.
     *
     * @param writer the writer to write to
     * @param root   the root section node to serialize
     * @throws Exception if an error occurs while serializing
     */
    public abstract void write(
        @NotNull Writer writer,
        @NotNull WriteNode.Section root
    ) throws Exception;

    /**
     * Reads configuration data from a UTF-8 file.
     *
     * @param file the file to read
     * @return the parsed data map
     * @throws Exception if an error occurs while reading or parsing
     */
    public @NotNull Map<String, Object> read(@NotNull File file) throws Exception {
        Objects.requireNonNull(file, "file must not be null");
        return read(file.toPath());
    }

    /**
     * Reads configuration data from a UTF-8 path.
     *
     * @param path the path to read
     * @return the parsed data map
     * @throws Exception if an error occurs while reading or parsing
     */
    public @NotNull Map<String, Object> read(@NotNull Path path) throws Exception {
        Objects.requireNonNull(path, "path must not be null");
        try (var reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return read(reader);
        }
    }

    /**
     * Reads configuration data from a UTF-8 input stream.
     * The caller remains responsible for closing the input stream.
     *
     * @param inputStream the input stream to read from
     * @return the parsed data map
     * @throws Exception if an error occurs while reading or parsing
     */
    public @NotNull Map<String, Object> read(@NotNull InputStream inputStream) throws Exception {
        Objects.requireNonNull(inputStream, "inputStream must not be null");
        return read(new InputStreamReader(inputStream, StandardCharsets.UTF_8));
    }

    /**
     * Writes a document tree to a UTF-8 file.
     *
     * @param file the file to write to
     * @param root the root section node to serialize
     * @throws Exception if an error occurs while writing
     */
    public void write(@NotNull File file, @NotNull WriteNode.Section root) throws Exception {
        Objects.requireNonNull(file, "file must not be null");
        write(file.toPath(), root);
    }

    /**
     * Writes a document tree to a UTF-8 path.
     *
     * @param path the path to write to
     * @param root the root section node to serialize
     * @throws Exception if an error occurs while writing
     */
    public void write(@NotNull Path path, @NotNull WriteNode.Section root) throws Exception {
        Objects.requireNonNull(path, "path must not be null");
        Objects.requireNonNull(root, "root must not be null");
        try (var writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8)) {
            write(writer, root);
        }
    }

    /**
     * Serializes a document tree to a {@link String}.
     *
     * @param root the root section node to serialize
     * @return the serialized string
     * @throws Exception if an error occurs while serializing
     */
    public @NotNull String writeToString(@NotNull WriteNode.Section root) throws Exception {
        Objects.requireNonNull(root, "root must not be null");
        var writer = new StringWriter();
        write(writer, root);
        return writer.toString();
    }

    /**
     * Gets whether config options are separated by blank lines.
     *
     * @return true if config options are separated by blank lines
     */
    public boolean separateConfigOptions() {
        return separateConfigOptions;
    }

    /**
     * Sets whether to separate config options with blank lines.
     *
     * @param separateConfigOptions true to separate config options with blank lines, false otherwise
     */
    public void separateConfigOptions(boolean separateConfigOptions) {
        this.separateConfigOptions = separateConfigOptions;
    }

    /**
     * Gets whether comments (headers, descriptions, footers) are written.
     *
     * @return true if comments are written
     */
    public boolean writeComments() {
        return writeComments;
    }

    /**
     * Sets whether to write comments (headers, descriptions, footers) in the config file.
     *
     * @param writeComments true to write comments, false otherwise
     */
    public void writeComments(boolean writeComments) {
        this.writeComments = writeComments;
    }

    /**
     * Gets the number of spaces per indentation level.
     *
     * @return the indentation size in spaces
     */
    public int indent() {
        return indentSize;
    }

    /**
     * Sets the number of spaces per indentation level (must be at least 1).
     *
     * @param spaces number of spaces per indentation level
     */
    public void indent(int spaces) {
        if (spaces < 1) {
            throw new IllegalArgumentException("Indent size must be at least 1, got: " + spaces);
        }
        this.indentSize = spaces;
    }

    /**
     * Returns the indentation string for the given nesting depth.
     *
     * @param level nesting level (0 for root)
     * @return spaces string of length {@code level * indentSize}
     */
    protected String indentString(int level) {
        return " ".repeat(Math.max(0, level) * indentSize);
    }
}
