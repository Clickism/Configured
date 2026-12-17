/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared key=value {@link ConfigFormat} used by core tests.
 * Supports dotted nested keys, basic scalars (int, boolean, null, string),
 * simple bracket lists (e.g. {@code [a,b,c]}), and {@code #} comments.
 */
public class TestKeyValueFormat extends ConfigFormat {
    private WriteNode.Section lastWritten;
    private int writeCount;

    public WriteNode.Section lastWritten() {
        return lastWritten;
    }

    public int writeCount() {
        return writeCount;
    }

    public void resetWriteCount() {
        writeCount = 0;
    }

    @Override
    public Map<String, Object> read(Reader reader) throws Exception {
        var sb = new StringBuilder();
        var buf = new char[256];
        int n;
        while ((n = reader.read(buf)) != -1) {
            sb.append(buf, 0, n);
        }
        var root = new LinkedHashMap<String, Object>();
        for (var line : sb.toString().split("\n")) {
            var trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) continue;
            var eq = trimmed.indexOf('=');
            if (eq <= 0) continue;
            var key = trimmed.substring(0, eq);
            var rawVal = trimmed.substring(eq + 1);
            putNested(root, key, parseValue(rawVal));
        }
        return root;
    }

    @Override
    public void write(Writer writer, WriteNode.Section root) throws Exception {
        this.lastWritten = root;
        this.writeCount++;
        writeSection(writer, "", root);
    }

    private void writeSection(Writer writer, String prefix, WriteNode.Section section) throws Exception {
        for (var entry : section.entries().entrySet()) {
            var fullKey = prefix.isEmpty() ? entry.getKey() : prefix + "." + entry.getKey();
            if (entry.getValue() instanceof WriteNode.Section child) {
                writeSection(writer, fullKey, child);
            } else if (entry.getValue() instanceof WriteNode.Value val) {
                writer.write(fullKey + "=" + val.encodedValue() + "\n");
            }
        }
    }

    private static Object parseValue(String raw) {
        if (raw.startsWith("[") && raw.endsWith("]")) {
            var inner = raw.substring(1, raw.length() - 1).trim();
            if (inner.isEmpty()) return List.of();
            var items = new ArrayList<>();
            for (var part : inner.split(",")) {
                items.add(parseScalar(part.trim()));
            }
            return items;
        }
        return parseScalar(raw);
    }

    private static Object parseScalar(String raw) {
        if (raw.equals("null")) return null;
        if (raw.equals("true")) return true;
        if (raw.equals("false")) return false;
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ignored) {
            return raw;
        }
    }

    @SuppressWarnings("unchecked")
    private static void putNested(Map<String, Object> root, String keyPath, Object value) {
        var parts = keyPath.split("\\.");
        var current = root;
        for (int i = 0; i < parts.length - 1; i++) {
            current = (Map<String, Object>) current.computeIfAbsent(parts[i], k -> new LinkedHashMap<>());
        }
        current.put(parts[parts.length - 1], value);
    }
}
