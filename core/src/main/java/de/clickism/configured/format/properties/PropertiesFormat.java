/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format.properties;

import de.clickism.configured.format.CommentMeta;
import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Built-in, zero-dependency {@link ConfigFormat} compliant with the Java {@code .properties}
 * specification (also usable for {@code .kv} key-value files).
 * <p>
 * Preserves insertion order on read, writes clean UTF-8 without forced timestamp comments,
 * supports {@code #} comments ({@link CommentMeta}), and flattens/expands nested sections
 * and maps using dot-separated keys (e.g. {@code database.port=5432}).
 */
public class PropertiesFormat extends ConfigFormat {
    private static final Pattern INTEGER_PATTERN = Pattern.compile("-?(?:0|[1-9][0-9]*)");
    private static final Pattern FLOAT_PATTERN = Pattern.compile(
        "-?(?:0|[1-9][0-9]*)(?:\\.[0-9]+(?:[eE][+-]?[0-9]+)?|[eE][+-]?[0-9]+)"
    );

    private String separator = "=";
    private boolean inferTypes = true;
    private boolean expandNestedKeys = true;
    private boolean escapeUnicode = false;

    /**
     * Creates a new PropertiesFormat with default settings.
     */
    protected PropertiesFormat() {}

    /**
     * Creates a new PropertiesFormat instance.
     *
     * @return a new PropertiesFormat
     */
    public static PropertiesFormat properties() {
        return new PropertiesFormat();
    }

    /**
     * Reads all characters from {@code reader} into a {@link String}.
     */
    private static String readAll(Reader reader) throws IOException {
        var sb = new StringBuilder();
        var buf = new char[1024];
        int n;
        while ((n = reader.read(buf)) != -1) {
            sb.append(buf, 0, n);
        }
        return sb.toString();
    }

    /**
     * Splits raw {@code .properties} text into logical key-value lines according to the
     * {@link java.util.Properties#load(Reader)} grammar: ignores blank and {@code #}/{@code !}
     * comment lines, and joins lines ending with an odd number of trailing backslashes.
     */
    private static List<String> readLogicalLines(String content) {
        var logicalLines = new ArrayList<String>();
        var current = new StringBuilder();
        int len = content.length();
        int pos = 0;
        boolean continuing = false;

        while (pos < len) {
            int lineStart = pos;
            while (pos < len && content.charAt(pos) != '\n' && content.charAt(pos) != '\r') {
                pos++;
            }
            int lineEnd = pos;
            if (pos < len) {
                if (content.charAt(pos) == '\r' && pos + 1 < len && content.charAt(pos + 1) == '\n') {
                    pos += 2;
                } else {
                    pos++;
                }
            }

            int start = skipPropWhitespace(content, lineStart, lineEnd);
            if (!continuing) {
                if (start >= lineEnd) continue;
                char first = content.charAt(start);
                if (first == '#' || first == '!') continue;
            }

            int trailingBackslashes = countTrailingBackslashes(content, start, lineEnd);
            boolean hasContinuation = (trailingBackslashes & 1) == 1;
            int appendEnd = hasContinuation
                ? lineEnd - 1
                : lineEnd;
            current.append(content, start, appendEnd);

            if (hasContinuation) {
                continuing = true;
            } else {
                logicalLines.add(current.toString());
                current.setLength(0);
                continuing = false;
            }
        }

        if (continuing) {
            logicalLines.add(current.toString());
        }
        return logicalLines;
    }

    /**
     * Parses a single logical line into its unescaped key and value.
     */
    private static RawEntry parseLogicalLine(String line) throws IOException {
        int len = line.length();
        int keyEnd = 0;
        while (keyEnd < len) {
            char c = line.charAt(keyEnd);
            if (c == '\\') {
                keyEnd += (keyEnd + 1 < len)
                    ? 2
                    : 1;
                continue;
            }
            if (c == '=' || c == ':' || isPropWhitespace(c)) {
                break;
            }
            keyEnd++;
        }

        int valueStart = skipPropWhitespace(line, keyEnd, len);
        if (valueStart < len && (line.charAt(valueStart) == '=' || line.charAt(valueStart) == ':')) {
            valueStart = skipPropWhitespace(line, valueStart + 1, len);
        }

        var key = unescape(line.substring(0, keyEnd));
        var value = unescape(line.substring(valueStart));
        return new RawEntry(key, value);
    }

    /**
     * Decodes {@code .properties} escape sequences ({@code \t}, {@code \n}, {@code \r}, {@code \f},
     * Unicode escapes, and escaped literal characters).
     */
    private static String unescape(String raw) throws IOException {
        if (raw.indexOf('\\') < 0) return raw;
        var sb = new StringBuilder(raw.length());
        int len = raw.length();
        for (int i = 0; i < len; i++) {
            char c = raw.charAt(i);
            if (c != '\\') {
                sb.append(c);
                continue;
            }
            if (i + 1 >= len) break;
            char next = raw.charAt(++i);
            switch (next) {
                case 't' -> sb.append('\t');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                case 'f' -> sb.append('\f');
                case 'u' -> {
                    if (i + 4 >= len) {
                        throw new IOException("Malformed \\uxxxx escape in properties: " + raw);
                    }
                    sb.append(parseUnicodeEscape(raw, i + 1));
                    i += 4;
                }
                default -> sb.append(next);
            }
        }
        return sb.toString();
    }

    /**
     * Parses four hex digits starting at {@code offset} into a UTF-16 code unit.
     */
    private static char parseUnicodeEscape(String raw, int offset) throws IOException {
        int value = 0;
        for (int j = 0; j < 4; j++) {
            int digit = Character.digit(raw.charAt(offset + j), 16);
            if (digit < 0) {
                throw new IOException("Malformed \\uxxxx escape in properties: " + raw.substring(offset - 2, offset + 4));
            }
            value = (value << 4) | digit;
        }
        return (char) value;
    }

    /**
     * Parses a property value as {@link Boolean}, {@link Long}, or finite {@link Double} when it matches
     * an unambiguous scalar literal (integers with leading zeros stay {@link String}); otherwise returns {@code raw}.
     */
    private static Object parseScalar(String raw) {
        if (raw.isEmpty()) return raw;
        if (raw.equals("true")) return Boolean.TRUE;
        if (raw.equals("false")) return Boolean.FALSE;
        if (INTEGER_PATTERN.matcher(raw).matches()) {
            try {
                return Long.parseLong(raw);
            } catch (NumberFormatException ignored) {
                return raw;
            }
        }
        if (FLOAT_PATTERN.matcher(raw).matches()) {
            try {
                var d = Double.parseDouble(raw);
                return Double.isFinite(d)
                    ? d
                    : raw;
            } catch (NumberFormatException ignored) {
                return raw;
            }
        }
        return raw;
    }

    /**
     * Inserts {@code value} into {@code root} by expanding dot-separated segments into nested maps.
     * Falls back cleanly to flat dotted keys without data loss when a key conflicts with an existing
     * scalar/map prefix (for example, both {@code menu} and {@code menu.title} present in the same file).
     */
    @SuppressWarnings("unchecked")
    private static void putExpanded(Map<String, Object> root, String key, Object value) {
        if (!key.contains(".") || key.startsWith(".") || key.endsWith(".") || key.contains("..")) {
            putFlatPreservingNested(root, key, value);
            return;
        }
        var parts = key.split("\\.", -1);
        var current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            var segment = parts[i];
            var existing = current.get(segment);
            if (existing == null) {
                var child = new LinkedHashMap<String, Object>();
                current.put(segment, child);
                current = child;
            } else if (existing instanceof Map<?, ?> map) {
                current = (Map<String, Object>) map;
            } else {
                // Prefix already holds a scalar value; store remainder as a literal dotted key
                var remainder = String.join(".", Arrays.copyOfRange(parts, i, parts.length));
                current.put(remainder, value);
                return;
            }
        }
        putFlatPreservingNested(current, parts[parts.length - 1], value);
    }

    /**
     * Stores {@code value} at {@code key} inside {@code target}. If {@code target.get(key)} is already
     * a nested map, flattens that map's entries into literal dotted keys under {@code target} so no
     * previously read child entries are lost.
     */
    private static void putFlatPreservingNested(Map<String, Object> target, String key, Object value) {
        var existing = target.get(key);
        if (existing instanceof Map<?, ?> map) {
            target.put(key, value);
            flattenInto(target, key, map);
        } else {
            target.put(key, value);
        }
    }

    /**
     * Recursively copies entries from {@code nested} into {@code target} under {@code prefix + "."}.
     */
    private static void flattenInto(Map<String, Object> target, String prefix, Map<?, ?> nested) {
        for (var entry : nested.entrySet()) {
            var fullKey = prefix + "." + entry.getKey();
            if (entry.getValue() instanceof Map<?, ?> sub) {
                flattenInto(target, fullKey, sub);
            } else {
                target.put(fullKey, entry.getValue());
            }
        }
    }

    private static String formatComment(String comment) {
        var normalized = comment.replace("\r\n", "\n").replace("\r", "\n");
        var lines = normalized.split("\n", -1);
        var sb = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines[i].isEmpty()
                ? "#"
                : "# " + lines[i]);
        }
        return sb.toString();
    }

    private static int skipPropWhitespace(String s, int start, int end) {
        int i = start;
        while (i < end && isPropWhitespace(s.charAt(i))) {
            i++;
        }
        return i;
    }

    private static boolean isPropWhitespace(char c) {
        return c == ' ' || c == '\t' || c == '\f';
    }

    private static int countTrailingBackslashes(String s, int start, int end) {
        int count = 0;
        for (int i = end - 1; i >= start && s.charAt(i) == '\\'; i--) {
            count++;
        }
        return count;
    }

    /**
     * Sets the key-value separator written between keys and values (default {@code "="}).
     * Must be {@code '='} or {@code ':'} with optional spaces or tabs around it (e.g. {@code " = "}, {@code ": "}).
     *
     * @param separator the separator string
     * @return this PropertiesFormat instance
     */
    public PropertiesFormat separator(@NotNull String separator) {
        Objects.requireNonNull(separator, "separator must not be null");
        int start = 0;
        int end = separator.length();
        while (start < end && (separator.charAt(start) == ' ' || separator.charAt(start) == '\t')) {
            start++;
        }
        while (end > start && (separator.charAt(end - 1) == ' ' || separator.charAt(end - 1) == '\t')) {
            end--;
        }
        var core = separator.substring(start, end);
        if (!core.equals("=") && !core.equals(":")) {
            throw new IllegalArgumentException(
                "Separator must be '=' or ':' with optional spaces or tabs, got: \"" + separator + "\""
            );
        }
        this.separator = separator;
        return this;
    }

    /**
     * Gets the key-value separator written between keys and values.
     *
     * @return the separator string
     */
    public @NotNull String separator() {
        return separator;
    }

    /**
     * Sets whether scalar values ({@code true}/{@code false}, integers, floating-point numbers)
     * are parsed into typed Java values on read (default {@code true}).
     * Disable to return all values as raw {@link String}s like {@link java.util.Properties}.
     *
     * @param inferTypes true to infer scalar types, false to keep all values as strings
     * @return this PropertiesFormat instance
     */
    public PropertiesFormat inferTypes(boolean inferTypes) {
        this.inferTypes = inferTypes;
        return this;
    }

    /**
     * Gets whether scalar types are inferred on read.
     *
     * @return true if scalar types are inferred
     */
    public boolean inferTypes() {
        return inferTypes;
    }

    /**
     * Sets whether dot-separated keys (e.g. {@code database.port}) are expanded into nested maps
     * on read so {@link de.clickism.configured.ConfigSection} and map options work seamlessly (default {@code true}).
     *
     * @param expandNestedKeys true to expand dotted keys into nested maps, false to keep keys flat
     * @return this PropertiesFormat instance
     */
    public PropertiesFormat expandNestedKeys(boolean expandNestedKeys) {
        this.expandNestedKeys = expandNestedKeys;
        return this;
    }

    /**
     * Gets whether dot-separated keys are expanded into nested maps on read.
     *
     * @return true if nested key expansion is enabled
     */
    public boolean expandNestedKeys() {
        return expandNestedKeys;
    }

    /**
     * Sets whether non-ASCII characters are escaped as <code>&#92;uXXXX</code> on write (default {@code false}).
     * Enable for legacy ISO-8859-1 {@link java.util.Properties#load(java.io.InputStream)} compatibility.
     *
     * @param escapeUnicode true to escape non-ASCII characters as Unicode escapes
     * @return this PropertiesFormat instance
     */
    public PropertiesFormat escapeUnicode(boolean escapeUnicode) {
        this.escapeUnicode = escapeUnicode;
        return this;
    }

    /**
     * Gets whether non-ASCII characters are escaped as <code>&#92;uXXXX</code> on write.
     *
     * @return true if unicode escaping is enabled
     */
    public boolean escapeUnicode() {
        return escapeUnicode;
    }

    @Override
    public @NotNull Map<String, Object> read(@NotNull Reader reader) throws IOException {
        var content = readAll(reader);
        var root = new LinkedHashMap<String, Object>();
        for (var logicalLine : readLogicalLines(content)) {
            var entry = parseLogicalLine(logicalLine);
            var value = inferTypes
                ? parseScalar(entry.value())
                : entry.value();
            if (expandNestedKeys) {
                putExpanded(root, entry.key(), value);
            } else {
                root.put(entry.key(), value);
            }
        }
        return root;
    }

    @Override
    public void write(@NotNull Writer writer, @NotNull WriteNode.Section root) throws IOException {
        var sb = new StringBuilder();
        writeHeader(sb, root.comments().header());
        writeDescription(sb, root.comments().description());
        writeEntries(sb, "", root.entries());
        writeFooter(sb, root.comments().footer());
        writer.write(sb.toString());
    }

    /**
     * Recursively writes section entries as flattened dot-separated key-value lines with comments.
     */
    private void writeEntries(StringBuilder sb, String prefix, Map<String, WriteNode> entries) throws IOException {
        var it = entries.entrySet().iterator();
        while (it.hasNext()) {
            var entry = it.next();
            var fullKey = prefix.isEmpty()
                ? entry.getKey()
                : prefix + "." + entry.getKey();
            var node = entry.getValue();
            var hasNext = it.hasNext();
            var startLen = sb.length();

            writeHeader(sb, node.comments().header());
            writeDescription(sb, node.comments().description());

            if (node instanceof WriteNode.Section section) {
                writeEntries(sb, fullKey, section.entries());
            } else if (node instanceof WriteNode.Value valueNode) {
                writeValue(sb, fullKey, valueNode.encodedValue());
            }

            writeFooter(sb, node.comments().footer());
            if (hasNext && separateConfigOptions && sb.length() > startLen) {
                sb.append('\n');
            }
        }
    }

    /**
     * Writes a single encoded value, flattening nested maps with dot-separated keys and rejecting collections.
     */
    private void writeValue(StringBuilder sb, String fullKey, Object value) throws IOException {
        if (value instanceof Map<?, ?> map) {
            for (var entry : map.entrySet()) {
                var childKey = fullKey + "." + entry.getKey();
                if (entry.getValue() != null) {
                    writeValue(sb, childKey, entry.getValue());
                }
            }
            return;
        }
        if (value instanceof Collection<?> || value.getClass().isArray()) {
            throw new IOException(
                "PropertiesFormat does not support list or array values (key: '" + fullKey + "'); use YAML or JSON instead."
            );
        }
        sb.append(escapeKey(fullKey))
            .append(separator)
            .append(escapeValue(String.valueOf(value)))
            .append('\n');
    }

    /**
     * Escapes a property key according to the {@code .properties} specification.
     */
    private String escapeKey(String key) {
        var sb = new StringBuilder(key.length());
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\f' -> sb.append("\\f");
                case ' ', '=', ':', '#', '!' -> sb.append('\\').append(c);
                default -> appendChar(sb, c);
            }
        }
        return sb.toString();
    }

    /**
     * Escapes a property value according to the {@code .properties} specification, escaping
     * leading spaces, backslashes, and control characters while leaving inner/trailing spaces readable.
     */
    private String escapeValue(String value) {
        var sb = new StringBuilder(value.length());
        boolean leading = true;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == ' ' && leading) {
                sb.append("\\ ");
                continue;
            }
            leading = false;
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\f' -> sb.append("\\f");
                default -> appendChar(sb, c);
            }
        }
        return sb.toString();
    }

    /**
     * Appends {@code c}, optionally escaping non-ASCII or control characters as Unicode escapes.
     */
    private void appendChar(StringBuilder sb, char c) {
        if (escapeUnicode && (c < 0x20 || c > 0x7E)) {
            sb.append(String.format("\\u%04x", (int) c));
        } else {
            sb.append(c);
        }
    }

    private void writeHeader(StringBuilder sb, @Nullable String header) {
        if (!writeComments || header == null) return;
        sb.append(formatComment(header)).append("\n\n");
    }

    private void writeDescription(StringBuilder sb, @Nullable String description) {
        if (!writeComments || description == null) return;
        sb.append(formatComment(description)).append('\n');
    }

    private void writeFooter(StringBuilder sb, @Nullable String footer) {
        if (!writeComments || footer == null) return;
        sb.append('\n').append(formatComment(footer)).append('\n');
    }

    private record RawEntry(String key, String value) {}
}
