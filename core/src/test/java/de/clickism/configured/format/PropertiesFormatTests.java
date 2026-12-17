/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.format;

import de.clickism.configured.Config;
import de.clickism.configured.DeployPolicy;
import de.clickism.configured.format.properties.PropertiesFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class PropertiesFormatTests {

    enum Mode { FAST, SAFE }

    @Test
    public void testExactParityWithJavaUtilProperties() throws Exception {
        var input = """
            # Hash comment with trailing backslash \\
            ! Exclamation comment
                # Indented comment
            
            equals_delim = hello world
            colon_delim: value with : and = inside
            space_delim   space separated value
            key_only
            empty_value =
            double_delim = = keep second equals
            colon_then_eq : = keep equals
            =empty_key_value
            escaped\\ key\\=1\\:2 = line1\\nline2\\tindented\\r\\f\\\\end
            unicode_escape = \\u0048\\u0065\\u006c\\u006c\\u006f \\u00fc\\u2603
            multiline = first \\
                second \\
                # not a comment because continued
            even_backslashes = C:\\\\Users\\\\
            after_even = still separate
            leading_and_trailing = \\   kept leading and trailing  \s
            """.replace("\n", "\r\n");

        var expected = new Properties();
        expected.load(new StringReader(input));

        var format = PropertiesFormat.properties()
            .inferTypes(false)
            .expandNestedKeys(false);
        var actual = format.read(new StringReader(input));

        assertEquals(expected.size(), actual.size());
        for (var name : expected.stringPropertyNames()) {
            assertEquals(expected.getProperty(name), actual.get(name), "Mismatch for key: " + name);
        }

        // Verify insertion order is preserved (unlike java.util.Properties)
        var keys = new ArrayList<>(actual.keySet());
        assertEquals("equals_delim", keys.get(0));
        assertEquals("colon_delim", keys.get(1));
        assertEquals("space_delim", keys.get(2));
        assertEquals("leading_and_trailing", keys.get(keys.size() - 1));
    }

    @Test
    public void testWrittenOutputReadableByJavaUtilProperties() throws Exception {
        var entries = new LinkedHashMap<String, WriteNode>();
        entries.put("simple", WriteNode.Value.of("plain value"));
        entries.put("key with = : # ! spaces", WriteNode.Value.of("  leading and trailing  "));
        entries.put("multiline", WriteNode.Value.of("line 1\nline 2\ttab\\slash"));
        entries.put("url", WriteNode.Value.of("https://example.com:8080/path?a=1&b=2"));
        entries.put("unicode", WriteNode.Value.of("Grüße §aÜmlaut ☃"));
        var root = new WriteNode.Section(entries, new CommentMeta("File Header", "Root description", "File Footer"));

        // Default UTF-8 mode readable via Properties.load(Reader)
        var utf8Format = PropertiesFormat.properties();
        var serialized = utf8Format.writeToString(root);
        assertTrue(serialized.contains("# File Header"));
        assertTrue(serialized.contains("unicode=Grüße §aÜmlaut ☃"));

        var loaded = new Properties();
        loaded.load(new StringReader(serialized));
        assertEquals("plain value", loaded.getProperty("simple"));
        assertEquals("  leading and trailing  ", loaded.getProperty("key with = : # ! spaces"));
        assertEquals("line 1\nline 2\ttab\\slash", loaded.getProperty("multiline"));
        assertEquals("https://example.com:8080/path?a=1&b=2", loaded.getProperty("url"));
        assertEquals("Grüße §aÜmlaut ☃", loaded.getProperty("unicode"));

        // escapeUnicode(true) readable even via legacy ISO-8859-1 Properties.load(InputStream)
        var asciiFormat = PropertiesFormat.properties().escapeUnicode(true);
        var asciiSerialized = asciiFormat.writeToString(root);
        assertTrue(asciiSerialized.contains("\\u00fc"));
        var legacyProps = new Properties();
        legacyProps.load(new ByteArrayInputStream(asciiSerialized.getBytes(StandardCharsets.ISO_8859_1)));
        assertEquals("Grüße §aÜmlaut ☃", legacyProps.getProperty("unicode"));
    }

    @Test
    public void testAutoDetectionForPropertiesAndKv(@TempDir Path tempDir) {
        var propsConfig = Config.of(tempDir.resolve("server.properties"));
        var kvConfig = Config.of(tempDir.resolve("settings.kv"));

        assertInstanceOf(PropertiesFormat.class, propsConfig.format());
        assertInstanceOf(PropertiesFormat.class, kvConfig.format());
    }

    @Test
    public void testConfigRoundTripWithSectionsMapsTypesAndComments(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("app.properties");
        var id = UUID.randomUUID();

        var writerConfig = Config.of(file)
            .version(2)
            .header("App Config")
            .description("Main settings")
            .footer("End of file");

        var title = writerConfig.option("title", "My App").description("Application title");
        var enabled = writerConfig.option("enabled", true);
        var rate = writerConfig.option("rate", 2.5);
        var mode = writerConfig.option("mode", Mode.FAST);
        var uuid = writerConfig.option("id", id);

        var db = writerConfig.section("database")
            .header("Database")
            .description("Connection details");
        var host = db.option("host", "localhost");
        var port = db.option("port", 5432);
        var limits = writerConfig.mapOption("limits", String.class, Integer.class, Map.of("max", 100, "min", 1));

        writerConfig.load();

        var text = Files.readString(file);
        assertTrue(text.contains("# App Config"));
        assertTrue(text.contains("_version=2"));
        assertTrue(text.contains("database.host=localhost"));
        assertTrue(text.contains("database.port=5432"));
        assertTrue(text.contains("limits.max=100"));
        assertTrue(text.contains("# End of file"));

        // Edit values on disk and reload into a fresh Config
        Files.writeString(file, text
            .replace("My App", "Updated App")
            .replace("enabled=true", "enabled=false")
            .replace("rate=2.5", "rate=9.75")
            .replace("mode=FAST", "mode=SAFE")
            .replace("database.port=5432", "database.port=3306")
            .replace("limits.max=100", "limits.max=250"));

        var readerConfig = Config.of(file).version(2);
        var rTitle = readerConfig.option("title", "Default");
        var rEnabled = readerConfig.option("enabled", true);
        var rRate = readerConfig.option("rate", 1.0);
        var rMode = readerConfig.option("mode", Mode.FAST);
        var rUuid = readerConfig.option("id", UUID.randomUUID());
        var rDb = readerConfig.section("database");
        var rHost = rDb.option("host", "0.0.0.0");
        var rPort = rDb.option("port", 1234);
        var rLimits = readerConfig.mapOption("limits", String.class, Integer.class, Map.of());

        readerConfig.load();

        assertEquals(Optional.of(2), readerConfig.savedVersion());
        assertEquals("Updated App", rTitle.get());
        assertFalse(rEnabled.get());
        assertEquals(9.75, rRate.get());
        assertEquals(Mode.SAFE, rMode.get());
        assertEquals(id, rUuid.get());
        assertEquals("localhost", rHost.get());
        assertEquals(3306, rPort.get());
        assertEquals(Map.of("max", 250, "min", 1), rLimits.get());

        // Suppress unused warnings
        assertNotNull(title);
        assertNotNull(enabled);
        assertNotNull(rate);
        assertNotNull(mode);
        assertNotNull(uuid);
        assertNotNull(host);
        assertNotNull(port);
        assertNotNull(limits);
    }

    @Test
    public void testScalarInferenceEdgeCases() throws Exception {
        var input = """
            zero=0
            neg=-42
            big=9000000000000
            flt=3.14
            sci=1e5
            bool_t=true
            bool_f=false
            bool_cap=True
            word_no=no
            word_null=null
            leading_zero=01234
            semver=1.0.0
            empty=
            overflow=99999999999999999999999999999
            """;

        var map = PropertiesFormat.properties().read(new StringReader(input));
        assertEquals(0L, map.get("zero"));
        assertEquals(-42L, map.get("neg"));
        assertEquals(9000000000000L, map.get("big"));
        assertEquals(3.14d, map.get("flt"));
        assertEquals(1e5d, map.get("sci"));
        assertEquals(Boolean.TRUE, map.get("bool_t"));
        assertEquals(Boolean.FALSE, map.get("bool_f"));
        assertEquals("True", map.get("bool_cap"));
        assertEquals("no", map.get("word_no"));
        assertEquals("null", map.get("word_null"));
        assertEquals("01234", map.get("leading_zero"));
        assertEquals("1.0.0", map.get("semver"));
        assertEquals("", map.get("empty"));
        assertEquals("99999999999999999999999999999", map.get("overflow"));
    }

    @Test
    public void testNestedKeyConflictAndDotEdgeCases(@TempDir Path tempDir) throws Exception {
        // Both orders: scalar-before-child AND child-before-scalar preserve all entries without crashing
        var file = tempDir.resolve("conflict.properties");
        Files.writeString(file, """
            menu=Main
            menu.title=Submenu
            panel.header=Header
            panel=RootPanel
            .leading=dot
            trailing.=dot
            double..dot=val
            """);

        var config = Config.of(file).load();
        assertEquals("Main", config.getString("menu"));
        assertEquals("Submenu", config.getString("menu.title"));
        assertEquals("RootPanel", config.getString("panel"));
        assertEquals("Header", config.getString("panel.header"));
        assertEquals("dot", config.getString(".leading"));
        assertEquals("dot", config.getString("trailing."));
        assertEquals("val", config.getString("double..dot"));
    }

    @Test
    public void testSeparatorAndCommentOptions() throws Exception {
        var format = PropertiesFormat.properties().separator(" = ");
        format.writeComments(false);
        format.separateConfigOptions(false);

        var entries = new LinkedHashMap<String, WriteNode>();
        entries.put("a", new WriteNode.Value("1", new CommentMeta("H", "D", "F")));
        entries.put("b", WriteNode.Value.of("2"));
        var root = new WriteNode.Section(entries, new CommentMeta("RootH", "RootD", "RootF"));

        assertEquals("a = 1\nb = 2\n", format.writeToString(root));

        assertThrows(IllegalArgumentException.class, () -> PropertiesFormat.properties().separator("->"));
        assertThrows(IllegalArgumentException.class, () -> PropertiesFormat.properties().separator(""));
        assertThrows(IllegalArgumentException.class, () -> PropertiesFormat.properties().separator("\n=\n"));
        assertThrows(IllegalArgumentException.class, () -> PropertiesFormat.properties().separator("\r:\r"));
        assertThrows(IllegalArgumentException.class, () -> PropertiesFormat.properties().separator("\0="));
        assertDoesNotThrow(() -> PropertiesFormat.properties().separator("\t=\t"));
    }

    @Test
    public void testMalformedUnicodeAndUnsupportedListThrowIOException() {
        var format = PropertiesFormat.properties();
        assertThrows(IOException.class, () -> format.read(new StringReader("a=\\u123Z")));
        assertThrows(IOException.class, () -> format.read(new StringReader("a=\\u12")));

        var entries = new LinkedHashMap<String, WriteNode>();
        entries.put("items", WriteNode.Value.of(List.of("a", "b")));
        assertThrows(IOException.class, () -> format.writeToString(WriteNode.Section.of(entries)));

        var arrayEntries = new LinkedHashMap<String, WriteNode>();
        arrayEntries.put("arr", WriteNode.Value.of(new String[]{"a", "b"}));
        assertThrows(IOException.class, () -> format.writeToString(WriteNode.Section.of(arrayEntries)));
    }

    @Test
    public void testAutoDetectedKvDeployAndMerge(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("deployed.kv");
        Files.writeString(file, """
            _source_hash=0000000000000000
            title=Custom Title
            database.host=custom.host
            """);

        var config = Config.of(file)
            .deployFrom(PropertiesFormatTests.class, "/nested_defaults.kv", DeployPolicy.MERGE_ON_UPDATE)
            .load();

        assertEquals("Custom Title", config.getString("title"));
        assertEquals("custom.host", config.getString("database.host"));
        assertEquals(3306, config.getInt("database.port"));
        assertEquals(10, config.getInt("database.pool.max"));
        assertTrue(config.savedSourceHash().isPresent());
    }
}
