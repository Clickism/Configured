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
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.BaseConstructor;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Array;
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

    /**
     * Creates a SnakeYAML reader backed by {@link SafeConstructor}, falling back to SnakeYAML 1.x's
     * no-arg constructor if needed at runtime.
     */
    private static Yaml createSafeReaderYaml() {
        BaseConstructor constructor;
        try {
            constructor = new SafeConstructor(new LoaderOptions());
        } catch (LinkageError e) {
            try {
                constructor = SafeConstructor.class.getDeclaredConstructor().newInstance();
            } catch (ReflectiveOperationException ex) {
                throw new IllegalStateException("Failed to initialize SafeConstructor", ex);
            }
        }
        return new Yaml(constructor);
    }

    /**
     * Creates a SnakeYAML dumper configured for block-style scalar/key output.
     */
    private static Yaml createDumperYaml() {
        var options = new DumperOptions();
        options.setDefaultFlowStyle(DumperOptions.FlowStyle.BLOCK);
        options.setPrettyFlow(true);
        options.setSplitLines(false);
        return new Yaml(options);
    }

    @Override
    public @NotNull Map<String, Object> read(@NotNull Reader reader) throws IOException {
        Objects.requireNonNull(reader, "reader must not be null");
        try {
            var loaded = createSafeReaderYaml().load(reader);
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
        Objects.requireNonNull(writer, "writer must not be null");
        Objects.requireNonNull(root, "root must not be null");
        var dumper = createDumperYaml();
        var sb = new StringBuilder();
        writeHeader(sb, root.comments().header(), 0);
        writeDescription(sb, root.comments().description(), 0);
        writeEntries(sb, root.entries(), 0, dumper);
        writeFooter(sb, root.comments().footer(), 0);
        writer.write(sb.toString());
    }

    /**
     * Recursively serializes section entries and their comments at the given column offset in spaces.
     */
    private void writeEntries(StringBuilder sb, Map<String, WriteNode> entries, int spaces, Yaml dumper) {
        var it = entries.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var key = formatKey(entry.getKey(), dumper);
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
                    writeEntries(sb, section.entries(), spaces + indentSize, dumper);
                }
            } else if (node instanceof WriteNode.Value valueNode) {
                writeValue(sb, valueNode.encodedValue(), spaces, dumper);
            }

            writeFooter(sb, node.comments().footer(), spaces);
            if (hasNext && separateConfigOptions) {
                sb.append('\n');
            }
        }
    }

    /**
     * Writes an encoded value (sequence, array, map, or scalar) immediately following a {@code key:}.
     */
    private void writeValue(StringBuilder sb, @Nullable Object value, int spaces, Yaml dumper) {
        if (value instanceof Collection<?> collection) {
            if (collection.isEmpty()) {
                sb.append(" []\n");
                return;
            }
            sb.append('\n');
            writeSequence(sb, collection, spaces, dumper);
        } else if (value != null && value.getClass().isArray()) {
            var items = arrayToList(value);
            if (items.isEmpty()) {
                sb.append(" []\n");
                return;
            }
            sb.append('\n');
            writeSequence(sb, items, spaces, dumper);
        } else if (value instanceof Map<?, ?> map) {
            if (map.isEmpty()) {
                sb.append(" {}\n");
                return;
            }
            sb.append('\n');
            writeMap(sb, map, spaces + indentSize, dumper);
        } else {
            writeScalar(sb, value, spaces, dumper);
        }
    }

    /**
     * Writes a YAML block sequence at {@code spaces}. For map elements, aligns subsequent keys
     * at {@code spaces + 2} to match the 2-character {@code "- "} prefix regardless of {@code indentSize}.
     */
    private void writeSequence(StringBuilder sb, Collection<?> collection, int spaces, Yaml dumper) {
        for (var item : collection) {
            appendSpaces(sb, spaces).append('-');
            if (item instanceof Collection<?> nestedList) {
                if (nestedList.isEmpty()) {
                    sb.append(" []\n");
                } else {
                    sb.append('\n');
                    writeSequence(sb, nestedList, spaces + indentSize, dumper);
                }
            } else if (item != null && item.getClass().isArray()) {
                var nestedItems = arrayToList(item);
                if (nestedItems.isEmpty()) {
                    sb.append(" []\n");
                } else {
                    sb.append('\n');
                    writeSequence(sb, nestedItems, spaces + indentSize, dumper);
                }
            } else if (item instanceof Map<?, ?> nestedMap) {
                if (nestedMap.isEmpty()) {
                    sb.append(" {}\n");
                } else {
                    var entrySpaces = spaces + 2;
                    var mapIt = nestedMap.entrySet().iterator();
                    var first = mapIt.next();
                    sb.append(' ').append(formatKey(String.valueOf(first.getKey()), dumper)).append(':');
                    writeValue(sb, first.getValue(), entrySpaces, dumper);
                    while (mapIt.hasNext()) {
                        var next = mapIt.next();
                        appendSpaces(sb, entrySpaces)
                            .append(formatKey(String.valueOf(next.getKey()), dumper))
                            .append(':');
                        writeValue(sb, next.getValue(), entrySpaces, dumper);
                    }
                }
            } else {
                writeScalar(sb, item, spaces + 2, dumper);
            }
        }
    }

    /**
     * Writes a nested YAML mapping whose entries start at column {@code spaces}.
     */
    private void writeMap(StringBuilder sb, Map<?, ?> map, int spaces, Yaml dumper) {
        for (var entry : map.entrySet()) {
            appendSpaces(sb, spaces)
                .append(formatKey(String.valueOf(entry.getKey()), dumper))
                .append(':');
            writeValue(sb, entry.getValue(), spaces, dumper);
        }
    }

    /**
     * Dumps a scalar via SnakeYAML and pads continuation lines of multiline block scalars
     * by {@code spaces} (leaving blank lines free of trailing spaces).
     */
    private void writeScalar(StringBuilder sb, @Nullable Object value, int spaces, Yaml dumper) {
        var dumped = dumper.dump(value);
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
     * containing YAML syntax characters, reserved keywords, control characters, or line breaks.
     */
    private String formatKey(String key, Yaml dumper) {
        if (SAFE_PLAIN_KEY.matcher(key).matches() && !RESERVED_KEYWORDS.contains(key.toLowerCase(Locale.ROOT))) {
            return key;
        }
        if (containsControlOrLineBreak(key)) {
            return quoteYamlDouble(key);
        }
        return dumper.dump(key).stripTrailing();
    }

    private static boolean containsControlOrLineBreak(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 0x20 || (c >= 0x7F && c <= 0x9F) || c == '\u2028' || c == '\u2029') {
                return true;
            }
        }
        return false;
    }

    private static String quoteYamlDouble(String s) {
        var sb = new StringBuilder(s.length() + 4);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"' -> sb.append("\\\"");
                case '\0' -> sb.append("\\0");
                case '\b' -> sb.append("\\b");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\f' -> sb.append("\\f");
                case '\r' -> sb.append("\\r");
                case '\u0085' -> sb.append("\\N");
                case '\u2028' -> sb.append("\\L");
                case '\u2029' -> sb.append("\\P");
                default -> {
                    if (c < 0x20 || (c >= 0x7F && c <= 0x9F)) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static List<Object> arrayToList(Object array) {
        int length = Array.getLength(array);
        var list = new ArrayList<Object>(length);
        for (int i = 0; i < length; i++) {
            list.add(Array.get(array, i));
        }
        return list;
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
     * Recursively normalizes SnakeYAML's raw maps (including maps inside lists)
     * into insertion-ordered string-keyed maps.
     */
    private static Map<String, Object> toStringKeyMap(Map<?, ?> raw) {
        var result = new LinkedHashMap<String, Object>(raw.size());
        for (var entry : raw.entrySet()) {
            result.put(String.valueOf(entry.getKey()), normalizeValue(entry.getValue()));
        }
        return result;
    }

    private static @Nullable Object normalizeValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> nested) {
            return toStringKeyMap(nested);
        }
        if (value instanceof List<?> list) {
            var normalized = new ArrayList<Object>(list.size());
            for (var item : list) {
                normalized.add(normalizeValue(item));
            }
            return normalized;
        }
        return value;
    }
}
