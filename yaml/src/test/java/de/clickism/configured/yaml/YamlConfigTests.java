/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.yaml;

import de.clickism.configured.Config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class YamlConfigTests {

    @Test
    public void testDefaultSave(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("config.yml");
        var config = Config.of(file);
        config.option("enabled", true);
        config.listOption("list", String.class, List.of("a", "b", "c"));
        config.save();

        assertTrue(Files.exists(file), "Config file should exist after saving");
        assertEquals("""
            enabled: true

            list:
            - a
            - b
            - c
            """, Files.readString(file));
    }

    @Test
    public void testSave(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("config.yml");
        var config = Config.of(file);
        var enabled = config.option("enabled", true);
        var list = config.listOption("list", String.class, List.of("a", "b", "c"));
        config.set(enabled, false);
        config.set(list, List.of("d", "e", "f"));
        config.save();

        assertEquals("""
            enabled: false

            list:
            - d
            - e
            - f
            """, Files.readString(file));
    }

    @Test
    public void testLoad(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("config.yml");
        Files.write(file, List.of(
            "enabled: true",
            "",
            "list:",
            "  - a",
            "  - b",
            "  - c"
        ));

        var config = Config.of(file);
        var enabled = config.option("enabled", false);
        var list = config.listOption("list", String.class, List.of("x", "y", "z"));

        config.load();

        assertTrue(config.get(enabled), "Enabled should be true");
        assertEquals(List.of("a", "b", "c"), config.get(list), "List should match loaded values");
    }
}
