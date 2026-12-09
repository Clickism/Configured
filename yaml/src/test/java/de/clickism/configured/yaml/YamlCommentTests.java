/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.yaml;

import de.clickism.configured.Config;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.comments.DefaultFormatter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class YamlCommentTests {
    @Test
    public void testHeader(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.yml");
        var config = Config.of(path);
        config.header("""
            HEADER
            ------
            This is a header comment
            """);
        config.save();

        assertEquals("""
            # HEADER
            # ------
            # This is a header comment

            """, Files.readString(path));
    }

    @Test
    public void testFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.yml");
        var config = Config.of(path);
        config.footer("""
            FOOTER
            ------
            This is a footer comment
            """);
        config.save();

        assertEquals("""

            # FOOTER
            # ------
            # This is a footer comment
            """, Files.readString(path));
    }

    @Test
    public void testHeaderAndFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.yml");
        var config = Config.of(path);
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
            .description("Test value")
            .appendDefault();
        config.save();

        assertEquals("""
            # HEADER
            # ------
            # This is a header comment

            # Test value
            # Default: 5
            test: 5

            # FOOTER
            # ------
            # This is a footer comment
            """, Files.readString(path));
    }

    @Test
    public void testOptionHeaderAndFooter(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.yml");
        var config = Config.of(path);
        config.option("name", "Hello")
            .description("Name of the player");
        config.option("test", 5)
            .header("Test header")
            .description("Test value\nDefault: 5")
            .footer("Test footer");
        config.option("enabled", true);
        config.save();

        assertEquals("""
            # Name of the player
            name: Hello

            # Test header

            # Test value
            # Default: 5
            test: 5

            # Test footer

            enabled: true
            """, Files.readString(path));
    }

    @Test
    public void testNestedSectionComments(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("nested.yml");
        var config = Config.of(path)
            .version(1)
            .appendDefaults()
            .header("Main config");

        var db = config.section("database")
            .description("Database connection settings");
        db.option("host", "localhost")
            .description("Hostname");
        db.option("port", 3306)
            .description("Port");

        var pool = db.section("pool")
            .description("Connection pool");
        pool.option("max_size", 10)
            .description("Max connections");

        config.save();

        assertEquals("""
            # Main config

            _version: 1

            # Database connection settings
            database:
              # Hostname
              # Default: localhost
              host: localhost

              # Port
              # Default: 3306
              port: 3306

              # Connection pool
              pool:
                # Max connections
                # Default: 10
                max_size: 10
            """, Files.readString(path));
    }

    @Test
    public void testAppendDefaultValue(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("config.yml");
        var config = Config.of(path);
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
            # Test value
            # Default: 5
            test: 5

            # Default: Player
            name: Player

            # Boolean value. Default: true
            enabled: true

            # Pi constant (Default: 3.14)
            pi: 3.14

            # Default: [a, b, c]
            list:
            - a
            - b
            - c

            # Test Description
            map:
              key: value
            """, Files.readString(path));
    }

    @Test
    public void testCustomIndent(@TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("indent4.yml");
        var config = Config.of(path)
            .configureFormat(f -> f.indent(4));

        var db = config.section("database")
            .description("DB section");
        var host = db.option("host", "localhost")
            .description("Host");
        var pool = db.section("pool");
        var maxSize = pool.option("max_size", 10);
        var sword = new LinkedHashMap<String, Object>();
        sword.put("name", "sword");
        sword.put("damage", 10);
        var items = db.option(
            "items",
            List.of(sword),
            Codecs.listOf(Codecs.mapOf(String.class, Object.class))
        );

        config.save();

        assertEquals("""
            # DB section
            database:
                # Host
                host: localhost

                pool:
                    max_size: 10

                items:
                - name: sword
                  damage: 10
            """, Files.readString(path));

        // Verify 4-space YAML with list-of-maps round-trips cleanly
        host.set("changed");
        maxSize.set(99);
        config.load();
        assertEquals("localhost", host.get());
        assertEquals(10, maxSize.get());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 8})
    public void testVariousIndentSizes(int spaces, @TempDir Path tempDir) throws IOException {
        var path = tempDir.resolve("indent_" + spaces + ".yml");
        var config = Config.of(path)
            .configureFormat(f -> f.indent(spaces));

        var db = config.section("database")
            .description("DB settings");
        var host = db.option("host", "localhost")
            .description("Host");
        var pool = db.section("pool")
            .description("Pool");
        var max = pool.option("max", 16);
        var props = db.mapOption("props", String.class, String.class, Map.of("ssl", "true"));
        var note = db.option("note", "line1\nline2");

        config.save();

        var i1 = " ".repeat(spaces);
        var i2 = " ".repeat(spaces * 2);
        var expected = "# DB settings\n"
            + "database:\n"
            + i1 + "# Host\n"
            + i1 + "host: localhost\n"
            + "\n"
            + i1 + "# Pool\n"
            + i1 + "pool:\n"
            + i2 + "max: 16\n"
            + "\n"
            + i1 + "props:\n"
            + i2 + "ssl: 'true'\n"
            + "\n"
            + i1 + "note: |-\n"
            + i1 + "  line1\n"
            + i1 + "  line2\n";
        assertEquals(expected, Files.readString(path));

        // Verify every indent size parses cleanly back into the exact values
        host.set("changed");
        max.set(0);
        props.set(Map.of());
        note.set("");
        config.load();

        assertEquals("localhost", host.get());
        assertEquals(16, max.get());
        assertEquals(Map.of("ssl", "true"), props.get());
        assertEquals("line1\nline2", note.get());
    }
}
