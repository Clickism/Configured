/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigFormatTests {

    private static class SimpleKeyValueFormat extends ConfigFormat {
        @Override
        public Map<String, Object> read(Reader reader) throws Exception {
            var sb = new StringBuilder();
            var buf = new char[256];
            int n;
            while ((n = reader.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            Map<String, Object> map = new LinkedHashMap<>();
            for (var line : sb.toString().split("\n")) {
                if (line.isBlank()) continue;
                int eq = line.indexOf('=');
                if (eq > 0) {
                    map.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            return map;
        }

        @Override
        public void write(Writer writer, WriteNode.Section root) throws Exception {
            for (var entry : root.entries().entrySet()) {
                if (entry.getValue() instanceof WriteNode.Value val) {
                    writer.write(entry.getKey() + "=" + val.encodedValue() + "\n");
                }
            }
        }
    }

    @Test
    public void testUtf8ReadWriteAndStream(@TempDir Path tempDir) throws Exception {
        var format = new SimpleKeyValueFormat();
        var file = tempDir.resolve("unicode.kv");

        var entries = new LinkedHashMap<String, WriteNode>();
        entries.put("greeting", WriteNode.Value.of("Grüße §aÜmlaut"));
        var root = WriteNode.Section.of(entries);

        format.write(file, root);
        assertEquals("greeting=Grüße §aÜmlaut\n", format.writeToString(root));

        var fromFile = format.read(file);
        assertEquals("Grüße §aÜmlaut", fromFile.get("greeting"));

        var utf8Bytes = Files.readAllBytes(file);
        var fromStream = format.read(new ByteArrayInputStream(utf8Bytes));
        assertEquals("Grüße §aÜmlaut", fromStream.get("greeting"));
        assertEquals("greeting=Grüße §aÜmlaut\n", new String(utf8Bytes, StandardCharsets.UTF_8));
    }

    @Test
    public void testWriteNodeImmutabilityAndComments() {
        Map<String, WriteNode> mutable = new LinkedHashMap<>();
        mutable.put("a", WriteNode.Value.of(1));
        WriteNode.Section section = new WriteNode.Section(mutable, new CommentMeta("H", "D", "F"));
        mutable.put("b", WriteNode.Value.of(2));

        assertEquals(1, section.entries().size());
        assertThrows(UnsupportedOperationException.class, () -> section.entries().put("c", WriteNode.Value.of(3)));
        assertFalse(section.comments().isEmpty());
        assertTrue(CommentMeta.EMPTY.isEmpty());
    }

    @Test
    public void testExtractExtension() {
        assertEquals("yml", ConfigFormatProvider.extractExtension("config.yml"));
        assertEquals("jsonc", ConfigFormatProvider.extractExtension("dir/sub.dir/config.JSONC"));
        assertEquals("json", ConfigFormatProvider.extractExtension("C:\\plugins\\v1.2\\textures.JSON"));
        assertNull(ConfigFormatProvider.extractExtension("./my.dir/config"));
        assertNull(ConfigFormatProvider.extractExtension("config."));
        assertNull(ConfigFormatProvider.extractExtension("no_extension"));
        assertNull(ConfigFormatProvider.extractExtension(""));
    }
}
