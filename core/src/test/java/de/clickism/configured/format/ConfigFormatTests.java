/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigFormatTests {

    @Test
    public void testUtf8ReadWriteAndStream(@TempDir Path tempDir) throws Exception {
        var format = new TestKeyValueFormat();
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
    public void testIndentConfiguration() {
        var format = new TestKeyValueFormat();
        assertEquals(2, format.indent());
        assertEquals("", format.indentString(0));
        assertEquals("  ", format.indentString(1));
        assertEquals("    ", format.indentString(2));

        format.indent(4);
        assertEquals(4, format.indent());
        assertEquals("    ", format.indentString(1));
        assertEquals("        ", format.indentString(2));

        assertThrows(IllegalArgumentException.class, () -> format.indent(0));
        assertThrows(IllegalArgumentException.class, () -> format.indent(-2));
    }

    @Test
    public void testWriteNodeImmutabilityAndComments() {
        Map<String, WriteNode> mutable = new LinkedHashMap<>();
        mutable.put("a", WriteNode.Value.of(1));
        var section = new WriteNode.Section(mutable, new CommentMeta("H", "D", "F"));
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
