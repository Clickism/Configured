/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.json;

import de.clickism.configured.Config;
import de.clickism.configured.DeployPolicy;
import de.clickism.configured.LoadPolicy;
import de.clickism.configured.codec.Codecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class JsonSaveLoadTests {

    enum Mode { FAST, BALANCED, SLOW }

    @Test
    public void testJsonSaveAndLoad(@TempDir Path tempDir) {
        testSaveAndLoad(tempDir.resolve("config.json").toFile());
        testSaveAndLoad(tempDir.resolve("config.jsonc").toFile());
    }

    public void testSaveAndLoad(File file) {
        var config = Config.of(file.getPath());
        var stringValue = config.option("stringValue", "Test String")
            .description("Test Description");
        var integerValue = config.option("integerValue", 5)
            .description("Test Description");
        var booleanValue = config.option("booleanValue", true)
            .description("Test Description");
        var doubleValue = config.option("doubleValue", 1.23)
            .description("Test Description");
        var floatValue = config.option("floatValue", 4.56f)
            .description("Test Description");
        var longValue = config.option("longValue", 123456789L)
            .description("Test Description");
        var shortValue = config.option("shortValue", (short) 42)
            .description("Test Description");
        var byteValue = config.option("byteValue", (byte) 7)
            .description("Test Description");
        var charValue = config.option("charValue", 'A')
            .description("Test Description");
        var enumValue = config.option("enumValue", Mode.FAST);
        var uuidValue = config.option("uuidValue", UUID.fromString("00000000-0000-0000-0000-000000000001"));
        var map = config.mapOption("map", String.class, String.class, Map.of("key", "value"))
            .description("Test Description");
        var list = config.listOption("list", String.class, List.of("a", "b", "c"))
            .description("Test Description");
        var set = config.setOption("set", Integer.class, Set.of(1, 2, 3))
            .description("Test Description");

        config.load();
        var updatedUuid = UUID.randomUUID();
        config.set(stringValue, "Jane Doe")
            .set(integerValue, 10)
            .set(booleanValue, false)
            .set(doubleValue, 9.87)
            .set(floatValue, 6.54f)
            .set(longValue, 987654321L)
            .set(shortValue, (short) 24)
            .set(byteValue, (byte) 3)
            .set(charValue, 'Z')
            .set(enumValue, Mode.BALANCED)
            .set(uuidValue, updatedUuid)
            .set(map, Map.of("key", "value", "key2", "value2"))
            .set(list, List.of("x", "y", "z"))
            .set(set, Set.of(4, 5, 6));

        config.save();
        config.load();

        assertEquals("Jane Doe", config.get(stringValue));
        assertEquals(10, config.get(integerValue));
        assertEquals(false, config.get(booleanValue));
        assertEquals(9.87, config.get(doubleValue));
        assertEquals(6.54f, config.get(floatValue));
        assertEquals(987654321L, config.get(longValue));
        assertEquals((short) 24, config.get(shortValue));
        assertEquals((byte) 3, config.get(byteValue));
        assertEquals('Z', config.get(charValue));
        assertEquals(Mode.BALANCED, config.get(enumValue));
        assertEquals(updatedUuid, config.get(uuidValue));
        assertEquals(Map.of("key", "value", "key2", "value2"), config.get(map));
        assertIterableEquals(List.of("x", "y", "z"), config.get(list));
        assertEquals(Set.of(4, 5, 6), config.get(set));
    }

    @Test
    public void testConfigSavedVersion(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("config.json");
        Files.writeString(file, """
            {
                "hello": "world"
            }
            """);
        var config = Config.of(file).version(2);
        // With IGNORE_VERSION_MISMATCH, missing _version stays empty
        config.load(LoadPolicy.IGNORE_VERSION_MISMATCH);
        assertTrue(config.savedVersion().isEmpty());

        // Without IGNORE_VERSION_MISMATCH, missing _version is treated as mismatch and saved with v2
        config.load();
        assertEquals(Optional.of(2), config.savedVersion());
    }

    @Test
    public void testNestedMapsEscapedKeysAndUtf8(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("nested.json");
        var nestedCodec = Codecs.mapOf(
            Codecs.STRING,
            Codecs.mapOf(Codecs.STRING, Codecs.enumOf(Mode.class).listOf())
        );

        var config = Config.of(file);
        var nested = config.option("nested", Map.of(), nestedCodec);
        var escaped = config.option("key\"with\\escapes", "Grüße §aÜmlaut");

        var expected = Map.of("world", Map.of("modes", List.of(Mode.FAST, Mode.SLOW)));
        nested.set(expected);
        config.save();

        var reloaded = Config.of(file);
        var reloadedNested = reloaded.option("nested", Map.of(), nestedCodec);
        var reloadedEscaped = reloaded.option("key\"with\\escapes", "");
        reloaded.load();

        assertEquals(expected, reloadedNested.get());
        assertEquals("Grüße §aÜmlaut", reloadedEscaped.get());
    }

    @Test
    public void testEmptyJsonFile(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("empty.json");
        Files.writeString(file, "");

        var config = Config.of(file);
        var opt = config.option("name", "default");
        config.load();

        assertEquals("default", opt.get());
        assertTrue(config.keys().isEmpty());
    }

    @Test
    public void testDeployFromJsonDataLoader(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("textures.json");
        var textures = Config.of(file)
            .deployFrom(JsonSaveLoadTests.class, "/textures.json", DeployPolicy.MERGE_ON_UPDATE)
            .load();

        assertEquals("tex_villager", textures.getString("villager"));
        assertEquals("tex_zombie", textures.getString("zombie"));
        assertEquals(
            Map.of("villager", "tex_villager", "zombie", "tex_zombie"),
            textures.asMap(Codecs.STRING)
        );

        // User edits villager and older hash is missing zombie -> reload merges zombie back while keeping override
        Files.writeString(file, """
            {
              "_source_hash": "0000000000000000",
              "villager": "custom_villager"
            }
            """);

        textures.load();
        assertEquals("custom_villager", textures.getString("villager"));
        assertEquals("tex_zombie", textures.getString("zombie"));
    }

    @Test
    public void testEmptyCollectionsAndIntMapKeys(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("edge_collections.json");
        var config = Config.of(file);
        config.listOption("empty_list", String.class, List.of());
        config.mapOption("empty_map", String.class, String.class, Map.of());
        config.mapOption("levels", Integer.class, String.class, Map.of(1, "Easy", 2, "Hard"));
        config.save();

        var reloaded = Config.of(file);
        var rEmptyList = reloaded.listOption("empty_list", String.class, List.of("default"));
        var rEmptyMap = reloaded.mapOption("empty_map", String.class, String.class, Map.of("x", "y"));
        var rIntMap = reloaded.mapOption("levels", Integer.class, String.class, Map.of());
        reloaded.load();

        assertEquals(List.of(), rEmptyList.get());
        assertEquals(Map.of(), rEmptyMap.get());
        assertEquals(Map.of(1, "Easy", 2, "Hard"), rIntMap.get());
    }

    record ServerEntry(String host, int port, Mode mode, Optional<String> label) {}

    @Test
    public void testRecordsRoundTrip(@TempDir Path tempDir) {
        var file = tempDir.resolve("records.jsonc");
        var defaultServer = new ServerEntry("localhost", 25565, Mode.FAST, Optional.empty());
        var config = Config.of(file);
        config.option("primary", defaultServer);
        var servers = config.listOption("servers", ServerEntry.class, List.of(
            new ServerEntry("eu.example.com", 25565, Mode.BALANCED, Optional.of("EU")),
            new ServerEntry("us.example.com", 25566, Mode.SLOW, Optional.empty())
        ));

        config.save();

        var reloaded = Config.of(file);
        var rPrimary = reloaded.option("primary", new ServerEntry("x", 1, Mode.SLOW, Optional.of("x")));
        var rServers = reloaded.listOption("servers", ServerEntry.class, List.of());
        reloaded.load();

        assertEquals(defaultServer, rPrimary.get());
        assertEquals(servers.get(), rServers.get());
    }

    @Test
    public void testHtmlCharsNotEscapedTrailingGarbageAndArrays(@TempDir Path tempDir) throws Exception {
        var json = JsonFormat.json();
        var entries = new java.util.LinkedHashMap<String, de.clickism.configured.format.WriteNode>();
        entries.put("msg", de.clickism.configured.format.WriteNode.Value.of("<green>a & b = 'c'</green>"));
        entries.put("arr", de.clickism.configured.format.WriteNode.Value.of(new String[]{"x", "y"}));
        var output = json.writeToString(de.clickism.configured.format.WriteNode.Section.of(entries));
        assertTrue(output.contains("<green>a & b = 'c'</green>"), output);
        assertTrue(output.contains("[\n    \"x\",\n    \"y\"\n  ]"), output);

        assertThrows(java.io.IOException.class, () -> json.read(new java.io.StringReader("{\"a\": 1} trailing")));
        assertThrows(java.io.IOException.class, () -> json.read(new java.io.StringReader("null")));
        assertThrows(java.io.IOException.class, () -> json.read(new java.io.StringReader("[1, 2, 3]")));

        // JSONC still allows trailing comments after the root object
        var jsonc = JsonFormat.jsonc();
        var parsed = jsonc.read(new java.io.StringReader("{\"a\": 1}\n// trailing comment\n"));
        assertEquals(1L, parsed.get("a"));
    }
}
