/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.yaml;

import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.yaml.snakeyaml.DumperOptions;
import org.yaml.snakeyaml.Yaml;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * YAML format for configuration files.
 * <p>
 * Supports nested sections, nested comments, arbitrary nested maps/lists,
 * configurable indentation, and thread-safe reading/writing across SnakeYAML versions.
 */
public class YamlFormat extends ConfigFormat {
    private static final Pattern SAFE_PLAIN_KEY = Pattern.compile("^[A-Za-z_][A-Za-z0-9_.-]*$");
    private static final Set<String> RESERVED_KEYWORDS = Set.of(
        "true", "false", "null", "yes", "no", "on", "off", "y", "n"
    );

    /**
     * Thread-local SnakeYAML instance (SnakeYAML's {@link Yaml} is not thread-safe).
     */
    private static final ThreadLocal<Yaml> YAML = ThreadLocal.withInitial(() -> {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        options.setSplitLines(false);
        return new Yaml(options);
    });

    /**
     * Creates a new YamlFormat instance.
     */
    protected YamlFormat() {}

    /**
     * Creates a new YamlFormat instance.
     *
     * @return a new YamlFormat
     */
    public static YamlFormat yaml() {
        return new YamlFormat();
    }

    @Override
    public @NotNull Map<String, Object> read(@NotNull Reader reader) throws IOException {
        try {
            var loaded = YAML.get().load(reader);
            if (loaded == null) {
                return new LinkedHashMap<>();
            }
            if (!(loaded instanceof Map<?, ?> map)) {
                throw new IOException("Expected YAML mapping at root, got: " + loaded.getClass().getSimpleName());
            }
            return toStringKeyMap(map);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to read YAML config: " + e.getMessage(), e);
        }
    }

    @Override
    public void write(@NotNull Writer writer, @NotNull WriteNode.Section root) throws IOException {
        var sb = new StringBuilder();
        writeHeader(sb, root.comments().header(), 0);
        writeDescription(sb, root.comments().description(), 0);
        writeEntries(sb, root.entries(), 0);
        writeFooter(sb, root.comments().footer(), 0);
        writer.write(sb.toString());
    }

    /**
     * Recursively serializes section entries and their comments at the given column offset in spaces.
     */
    private void writeEntries(StringBuilder sb, Map<String, WriteNode> entries, int spaces) {
        var it = entries.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var key = formatKey(entry.getKey());
            var node = entry.getValue();
            var hasNext = it.hasNext();

            writeHeader(sb, node.comments().header(), spaces);
            writeDescription(sb, node.comments().description(), spaces);

            appendSpaces(sb, spaces).append(key).append(':');
            if (node instanceof WriteNode.Section section) {
                if (section.entries().isEmpty()) {
                    sb.append(" {}\n");
                } else {
                    sb.append('\n');
                    writeEntries(sb, section.entries(), spaces + indentSize);
                }
            } else if (node instanceof WriteNode.Value valueNode) {
                writeValue(sb, valueNode.encodedValue(), spaces);
            }

            writeFooter(sb, node.comments().footer(), spaces);
            if (hasNext && separateConfigOptions) {
                sb.append('\n');
            }
        }
    }

    /**
     * Writes an encoded value (sequence, map, or scalar) immediately following a {@code key:}.
     */
    private void writeValue(StringBuilder sb, Object value, int spaces) {
        if (value instanceof Collection<?> collection) {
            if (collection.isEmpty()) {
                sb.append(" []\n");
                return;
            }
            sb.append('\n');
            writeSequence(sb, collection, spaces);
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                sb.append(" {}\n");
                return;
            }
            sb.append('\n');
            writeMap(sb, map, spaces + indentSize);
        } else {
            writeScalar(sb, value, spaces);
        }
    }

    /**
     * Writes a YAML block sequence at {@code spaces}. For map elements, aligns subsequent keys
     * at {@code spaces + 2} to match the 2-character {@code "- "} prefix regardless of {@code indentSize}.
     */
    private void writeSequence(StringBuilder sb, Collection<?> collection, int spaces) {
        for (var item : collection) {
            appendSpaces(sb, spaces).append('-');
            if (item instanceof Collection<?> nestedList) {
                if (nestedList.isEmpty()) {
                    sb.append(" []\n");
                } else {
                    sb.append('\n');
                    writeSequence(sb, nestedList, spaces + indentSize);
                }
            } else if (item instanceof Map<?, ?> nestedMap) {
                if (nestedMap.isEmpty()) {
                    sb.append(" {}\n");
                } else {
                    var entrySpaces = spaces + 2;
                    var mapIt = nestedMap.entrySet().iterator();
                    var first = mapIt.next();
                    sb.append(' ').append(formatKey(String.valueOf(first.getKey()))).append(':');
                    writeValue(sb, first.getValue(), entrySpaces);
                    while (mapIt.hasNext()) {
                        var next = mapIt.next();
                        appendSpaces(sb, entrySpaces)
                            .append(formatKey(String.valueOf(next.getKey())))
                            .append(':');
                        writeValue(sb, next.getValue(), entrySpaces);
                    }
                }
            } else {
                writeScalar(sb, item, spaces + 2);
            }
        }
    }

    /**
     * Writes a nested YAML mapping whose entries start at column {@code spaces}.
     */
    private void writeMap(StringBuilder sb, Map<?, ?> map, int spaces) {
        for (var entry : map.entrySet()) {
            appendSpaces(sb, spaces)
                .append(formatKey(String.valueOf(entry.getKey())))
                .append(':');
            writeValue(sb, entry.getValue(), spaces);
        }
    }

    /**
     * Dumps a scalar via SnakeYAML and pads continuation lines of multiline block scalars
     * by {@code spaces} (leaving blank lines free of trailing spaces).
     */
    private void writeScalar(StringBuilder sb, Object value, int spaces) {
        var dumped = YAML.get().dump(value);
        if (spaces > 0 && dumped.indexOf('\n') < dumped.length() - 1) {
            var pad = " ".repeat(spaces);
            var lines = dumped.substring(0, dumped.length() - 1).split("\n", -1);
            sb.append(' ').append(lines[0]);
            for (int i = 1; i < lines.length; i++) {
                sb.append('\n');
                if (!lines[i].isEmpty()) {
                    sb.append(pad).append(lines[i]);
                }
            }
            sb.append('\n');
            return;
        }
        sb.append(' ').append(dumped);
    }

    /**
     * Formats a YAML mapping key, leaving safe plain identifiers unquoted and quoting keys
     * containing YAML syntax characters, reserved keywords, or line breaks.
     */
    private String formatKey(String key) {
        if (SAFE_PLAIN_KEY.matcher(key).matches() && !RESERVED_KEYWORDS.contains(key.toLowerCase(Locale.ROOT))) {
            return key;
        }
        if (key.indexOf('\n') >= 0 || key.indexOf('\r') >= 0) {
            var escaped = key
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r");
            return "\"" + escaped + "\"";
        }
        return YAML.get().dump(key).stripTrailing();
    }

    private void writeHeader(StringBuilder sb, @Nullable String header, int spaces) {
        if (!writeComments || header == null) return;
        sb.append(formatComment(header, spaces)).append("\n\n");
    }

    private void writeDescription(StringBuilder sb, @Nullable String description, int spaces) {
        if (!writeComments || description == null) return;
        sb.append(formatComment(description, spaces)).append('\n');
    }

    private void writeFooter(StringBuilder sb, @Nullable String footer, int spaces) {
        if (!writeComments || footer == null) return;
        sb.append('\n').append(formatComment(footer, spaces)).append('\n');
    }

    /**
     * Formats a possibly multiline comment string with {@code # } prefixes at column {@code spaces}.
     */
    private static String formatComment(String comment, int spaces) {
        var pad = " ".repeat(spaces);
        var normalized = comment.replace("\r\n", "\n").replace("\r", "\n");
        var lines = normalized.split("\n", -1);
        var sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(pad).append(lines[i].isEmpty()
                ? "#"
                : "# " + lines[i]);
        }
        return sb.toString();
    }

    private static StringBuilder appendSpaces(StringBuilder sb, int spaces) {
        return sb.append(" ".repeat(Math.max(0, spaces)));
    }

    /**
     * Recursively normalizes SnakeYAML's raw maps to insertion-ordered string-keyed maps.
     */
    private static Map<String, Object> toStringKeyMap(Map<?, ?> raw) {
        var result = new LinkedHashMap<String, Object>(raw.size());
        for (var entry : raw.entrySet()) {
            var value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                result.put(String.valueOf(entry.getKey()), toStringKeyMap(nested));
            } else {
                result.put(String.valueOf(entry.getKey()), value);
            }
        }
        return result;
    }
}
