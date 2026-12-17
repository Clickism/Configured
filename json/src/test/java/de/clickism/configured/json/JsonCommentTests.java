/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.json;

import de.clickism.configured.Config;
import de.clickism.configured.comments.DefaultFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class JsonCommentTests {
    @Test
    public void testHeader(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.jsonc");
        var config = Config.of(path);
        config.header("""
            HEADER
            ------
            This is a header comment
            """);
        config.save();

        assertEquals("""
            {
              // HEADER
              // ------
              // This is a header comment

            }""".trim(), Files.readString(path));
    }

    @Test
    public void testFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.jsonc");
        var config = Config.of(path, JsonFormat.jsonc());
        config.footer("""
            FOOTER
            ------
            This is a footer comment
            """);
        config.save();

        assertEquals("""
            {

              // FOOTER
              // ------
              // This is a footer comment
            }""".trim(), Files.readString(path));
    }

    @Test
    public void testHeaderAndFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.jsonc");
        var config = Config.of(path, JsonFormat.jsonc());
        config.header("""
            HEADER
            ------
            This is a header comment
            """);
        config.footer("""
            FOOTER
            ------
            This is a footer comment
            """);
        config.option("test", 5)
            .description("Test value\nDefault: 5");
        config.save();

        assertEquals("""
            {
              // HEADER
              // ------
              // This is a header comment

              // Test value
              // Default: 5
              "test": 5

              // FOOTER
              // ------
              // This is a footer comment
            }""".trim(), Files.readString(path));
    }

    @Test
    public void testOptionHeaderAndFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.jsonc");
        var config = Config.of(path, JsonFormat.jsonc());
        config.option("name", "Hello")
            .description("Name of the player");
        config.option("test", 5)
            .header("Test header")
            .description("Test value\nDefault: 5")
            .footer("Test footer");
        config.option("enabled", true);
        config.save();

        assertEquals("""
            {
              // Name of the player
              "name": "Hello",

              // Test header

              // Test value
              // Default: 5
              "test": 5,

              // Test footer

              "enabled": true
            }""".trim(), Files.readString(path));
    }

    @Test
    public void testNestedSectionCommentsAndRoundTrip(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("nested.jsonc");
        var config = Config.of(path)
            .version(1)
            .appendDefaults()
            .header("Main config");

        var db = config.section("database")
            .description("Database connection settings");
        var host = db.option("host", "localhost")
            .description("Hostname");
        var port = db.option("port", 3306)
            .description("Port");

        config.save();

        assertEquals("""
            {
              // Main config

              "_version": 1,

              // Database connection settings
              "database": {
                // Hostname
                // Default: localhost
                "host": "localhost",

                // Port
                // Default: 3306
                "port": 3306
              }
            }""".trim(), Files.readString(path));

        // Verify JSONC with nested comments parses cleanly back!
        host.set("changed");
        port.set(1234);
        config.load();
        assertEquals("localhost", host.get());
        assertEquals(3306, port.get());
    }

    @Test
    public void testAppendDefaultValue(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.jsonc");
        var config = Config.of(path, JsonFormat.jsonc());
        config.option("test", 5)
            .description("Test value")
            .appendDefault();
        config.option("name", "Player")
            .appendDefault();
        config.option("enabled", true)
            .description("""
                Boolean value.
                """)
            .appendDefault(DefaultFormatter.inline(false));
        config.option("pi", 3.14)
            .description("Pi constant")
            .appendDefault(DefaultFormatter.inline(true));
        config.listOption("list", String.class, List.of("a", "b", "c"))
            .appendDefault();
        config.mapOption("map", String.class, String.class, Map.of("key", "value"))
            .description("Test Description");
        config.save();

        assertEquals("""
            {
              // Test value
              // Default: 5
              "test": 5,

              // Default: Player
              "name": "Player",

              // Boolean value. Default: true
              "enabled": true,

              // Pi constant (Default: 3.14)
              "pi": 3.14,

              // Default: [a, b, c]
              "list": [
                "a",
                "b",
                "c"
              ],

              // Test Description
              "map": {
                "key": "value"
              }
            }""".trim(), Files.readString(path));
    }

    @Test
    public void testCustomIndent(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("indent4.jsonc");
        var config = Config.of(path)
            .configureFormat(f -> f.indent(4));

        var db = config.section("database")
            .description("DB section");
        var host = db.option("host", "localhost")
            .description("Host");
        var tags = db.listOption("tags", String.class, List.of("a", "b"));
        var meta = db.mapOption("meta", String.class, String.class, Map.of("k", "v"));

        config.save();

        assertEquals("""
            {
                // DB section
                "database": {
                    // Host
                    "host": "localhost",

                    "tags": [
                        "a",
                        "b"
                    ],

                    "meta": {
                        "k": "v"
                    }
                }
            }""".trim(), Files.readString(path));

        // Verify 4-space JSONC parses cleanly back
        host.set("changed");
        tags.set(List.of());
        meta.set(Map.of());
        config.load();
        assertEquals("localhost", host.get());
        assertEquals(List.of("a", "b"), tags.get());
        assertEquals(Map.of("k", "v"), meta.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 8})
    public void testVariousIndentSizes(int spaces, @TempDir Path tempDir) throws IOException {
        var i1 = " ".repeat(spaces);
        var i2 = " ".repeat(spaces * 2);
        var i3 = " ".repeat(spaces * 3);

        // JSONC (with comments & blank-line separation)
        var jsoncPath = tempDir.resolve("indent_" + spaces + ".jsonc");
        var jsonc = Config.of(jsoncPath)
            .configureFormat(f -> f.indent(spaces));
        var db = jsonc.section("database").description("DB");
        var host = db.option("host", "localhost").description("Host");
        var tags = db.listOption("tags", String.class, List.of("a", "b"));
        var meta = db.mapOption("meta", String.class, String.class, Map.of("k", "v"));
        jsonc.save();

        var expectedJsonc = "{\n"
            + i1 + "// DB\n"
            + i1 + "\"database\": {\n"
            + i2 + "// Host\n"
            + i2 + "\"host\": \"localhost\",\n"
            + "\n"
            + i2 + "\"tags\": [\n"
            + i3 + "\"a\",\n"
            + i3 + "\"b\"\n"
            + i2 + "],\n"
            + "\n"
            + i2 + "\"meta\": {\n"
            + i3 + "\"k\": \"v\"\n"
            + i2 + "}\n"
            + i1 + "}\n"
            + "}";
        assertEquals(expectedJsonc, Files.readString(jsoncPath));

        host.set("x");
        tags.set(List.of());
        meta.set(Map.of());
        jsonc.load();
        assertEquals("localhost", host.get());
        assertEquals(List.of("a", "b"), tags.get());
        assertEquals(Map.of("k", "v"), meta.get());

        // Strict JSON (no comments, compact spacing between entries)
        var jsonPath = tempDir.resolve("indent_" + spaces + ".json");
        var json = Config.of(jsonPath)
            .configureFormat(f -> f.indent(spaces));
        var jDb = json.section("database").description("ignored in json");
        var jHost = jDb.option("host", "localhost");
        var jTags = jDb.listOption("tags", String.class, List.of("a", "b"));
        json.save();

        var expectedJson = "{\n"
            + i1 + "\"database\": {\n"
            + i2 + "\"host\": \"localhost\",\n"
            + i2 + "\"tags\": [\n"
            + i3 + "\"a\",\n"
            + i3 + "\"b\"\n"
            + i2 + "]\n"
            + i1 + "}\n"
            + "}";
        assertEquals(expectedJson, Files.readString(jsonPath));

        jHost.set("x");
        jTags.set(List.of());
        json.load();
        assertEquals("localhost", jHost.get());
        assertEquals(List.of("a", "b"), jTags.get());
    }
}
