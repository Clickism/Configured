/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.ToNumberPolicy;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Array;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * JSON and JSONC (JSON with comments) format for configuration files.
 * <p>
 * Supports nested sections, nested comments (in JSONC), arbitrary nested maps/lists,
 * configurable indentation, and properly escaped JSON keys.
 */
public class JsonFormat extends ConfigFormat {
    private final JsonType type;
    private final Gson gson;

    /**
     * Creates a new JsonFormat instance with the specified JSON type.
     *
     * @param type the JSON flavor
     */
    public JsonFormat(@NotNull JsonType type) {
        this.type = Objects.requireNonNull(type, "type must not be null");
        if (type == JsonType.JSON) {
            writeComments(false);
            separateConfigOptions(false);
        }
        this.gson = new GsonBuilder()
            .disableHtmlEscaping()
            .setObjectToNumberStrategy(ToNumberPolicy.LONG_OR_DOUBLE)
            .create();
    }

    /**
     * Creates a new JsonFormat for standard JSON.
     *
     * @return a new JSON format
     */
    public static JsonFormat json() {
        return new JsonFormat(JsonType.JSON);
    }

    /**
     * Creates a new JsonFormat for JSONC (JSON with comments).
     *
     * @return a new JSONC format
     */
    public static JsonFormat jsonc() {
        return new JsonFormat(JsonType.JSONC);
    }

    @Override
    @SuppressWarnings("unchecked")
    public @NotNull Map<String, Object> read(@NotNull Reader reader) throws IOException {
        Objects.requireNonNull(reader, "reader must not be null");
        try {
            var jsonReader = new JsonReader(reader);
            jsonReader.setLenient(type == JsonType.JSONC);
            var token = jsonReader.peek();
            if (token == JsonToken.END_DOCUMENT) {
                return new LinkedHashMap<>();
            }
            if (token != JsonToken.BEGIN_OBJECT) {
                throw new IOException("Expected JSON object at root, got: " + token);
            }
            Map<String, Object> map = gson.fromJson(jsonReader, Map.class);
            var trailing = jsonReader.peek();
            if (trailing != JsonToken.END_DOCUMENT) {
                throw new IOException("Unexpected trailing content after root JSON object: " + trailing);
            }
            return map != null
                ? map
                : new LinkedHashMap<>();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(
                "Failed to read JSON config (expected " + type.name() + "): " + e.getMessage(),
                e
            );
        }
    }

    @Override
    public void write(@NotNull Writer writer, @NotNull WriteNode.Section root) throws IOException {
        Objects.requireNonNull(writer, "writer must not be null");
        Objects.requireNonNull(root, "root must not be null");
        var sb = new StringBuilder();
        sb.append("{\n");
        writeHeader(sb, root.comments().header(), 1);
        writeDescription(sb, root.comments().description(), 1);
        writeEntries(sb, root.entries(), 1);
        writeFooter(sb, root.comments().footer(), 1);
        sb.append('}');
        writer.write(sb.toString());
    }

    /**
     * Recursively serializes section entries and comments at the given nesting depth.
     */
    private void writeEntries(StringBuilder sb, Map<String, WriteNode> entries, int indent) {
        var pad = indentString(indent);
        var it = entries.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var encodedKey = gson.toJson(entry.getKey());
            var node = entry.getValue();
            var hasNext = it.hasNext();

            writeHeader(sb, node.comments().header(), indent);
            writeDescription(sb, node.comments().description(), indent);

            sb.append(pad).append(encodedKey).append(": ");
            if (node instanceof WriteNode.Section section) {
                if (section.entries().isEmpty()) {
                    sb.append("{}");
                } else {
                    sb.append("{\n");
                    writeEntries(sb, section.entries(), indent + 1);
                    sb.append(pad).append('}');
                }
            } else if (node instanceof WriteNode.Value valueNode) {
                writeJsonValue(sb, valueNode.encodedValue(), indent);
            }

            if (hasNext) {
                sb.append(',');
            }
            sb.append('\n');

            writeFooter(sb, node.comments().footer(), indent);
            if (hasNext && separateConfigOptions) {
                sb.append('\n');
            }
        }
    }

    /**
     * Recursively formats a JSON value (map, collection, or scalar) using the configured
     * {@link #indentString(int)} rather than Gson's hardcoded 2-space pretty printer.
     */
    private void writeJsonValue(StringBuilder sb, @Nullable Object value, int indent) {
        if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                sb.append("{}");
                return;
            }
            sb.append("{\n");
            var childPad = indentString(indent + 1);
            var it = map.entrySet().iterator();
            while (it.hasNext()) {
                var entry = it.next();
                sb.append(childPad).append(gson.toJson(String.valueOf(entry.getKey()))).append(": ");
                writeJsonValue(sb, entry.getValue(), indent + 1);
                if (it.hasNext()) sb.append(',');
                sb.append('\n');
            }
            sb.append(indentString(indent)).append('}');
        } else if (value instanceof Collection<?> collection) {
            if (collection.isEmpty()) {
                sb.append("[]");
                return;
            }
            sb.append("[\n");
            var childPad = indentString(indent + 1);
            var it = collection.iterator();
            while (it.hasNext()) {
                sb.append(childPad);
                writeJsonValue(sb, it.next(), indent + 1);
                if (it.hasNext()) sb.append(',');
                sb.append('\n');
            }
            sb.append(indentString(indent)).append(']');
        } else if (value != null && value.getClass().isArray()) {
            int length = Array.getLength(value);
            if (length == 0) {
                sb.append("[]");
                return;
            }
            sb.append("[\n");
            var childPad = indentString(indent + 1);
            for (int i = 0; i < length; i++) {
                sb.append(childPad);
                writeJsonValue(sb, Array.get(value, i), indent + 1);
                if (i + 1 < length) sb.append(',');
                sb.append('\n');
            }
            sb.append(indentString(indent)).append(']');
        } else {
            sb.append(gson.toJson(value));
        }
    }

    @Override
    public void writeComments(boolean writeComments) {
        super.writeComments(writeComments && type.allowsComments());
    }

    private void writeHeader(StringBuilder sb, @Nullable String header, int indent) {
        if (!writeComments || header == null) return;
        sb.append(formatComment(header, indent)).append("\n\n");
    }

    private void writeDescription(StringBuilder sb, @Nullable String description, int indent) {
        if (!writeComments || description == null) return;
        sb.append(formatComment(description, indent)).append('\n');
    }

    private void writeFooter(StringBuilder sb, @Nullable String footer, int indent) {
        if (!writeComments || footer == null) return;
        sb.append('\n').append(formatComment(footer, indent)).append('\n');
    }

    /**
     * Formats a possibly multiline comment string with {@code // } prefixes at the given nesting depth.
     */
    private String formatComment(String comment, int indent) {
        var pad = indentString(indent);
        var normalized = comment.replace("\r\n", "\n").replace("\r", "\n");
        var lines = normalized.split("\n", -1);
        var sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(pad).append(lines[i].isEmpty()
                ? "//"
                : "// " + lines[i]);
        }
        return sb.toString();
    }

    /**
     * Supported JSON flavors.
     */
    public enum JsonType {
        /**
         * Standard JSON format (no comments).
         */
        JSON,

        /**
         * JSON with comments (JSONC).
         */
        JSONC;

        private boolean allowsComments() {
            return this == JSONC;
        }
    }
}