/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.yaml;

import de.clickism.configured.Config;
import de.clickism.configured.codec.Codecs;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class YamlSaveLoadTests {

    enum Mode { FAST, BALANCED, SLOW }

    @Test
    public void testSaveAndLoad(@TempDir Path tempDir) {
        var config = Config.of(tempDir.resolve("config.yml"));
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
            .set(enumValue, Mode.SLOW)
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
        assertEquals(Mode.SLOW, config.get(enumValue));
        assertEquals(updatedUuid, config.get(uuidValue));
        assertEquals(Map.of("key", "value", "key2", "value2"), config.get(map));
        assertIterableEquals(List.of("x", "y", "z"), config.get(list));
        assertEquals(Set.of(4, 5, 6), config.get(set));
    }

    @Test
    public void testNestedMapsAndListsOfMapsRoundTrip(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("nested_maps.yml");
        var nestedCodec = Codecs.mapOf(
            Codecs.STRING,
            Codecs.mapOf(Codecs.STRING, Codecs.enumOf(Mode.class).setOf())
        );

        var config = Config.of(file);
        var nested = config.option("nested", Map.of(), nestedCodec);

        var expected = new LinkedHashMap<String, Map<String, Set<Mode>>>();
        expected.put("overworld", new LinkedHashMap<>(Map.of(
            "presets", new LinkedHashSet<>(List.of(Mode.FAST, Mode.BALANCED))
        )));
        expected.put("empty_world", Map.of());

        nested.set(expected);
        config.save();

        var raw = Files.readString(file);
        assertFalse(raw.contains("!!set"), "Sets must not serialize with !!set YAML tags:\n" + raw);

        var reloaded = Config.of(file);
        var reloadedNested = reloaded.option("nested", Map.of(), nestedCodec);
        reloaded.load();

        assertEquals(expected, reloadedNested.get());
    }

    @Test
    public void testSpecialKeysMultilineAndUtf8(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("edge_cases.yml");
        var config = Config.of(file);
        var specialMap = config.mapOption("special", String.class, String.class, Map.of());
        var db = config.section("database");
        var note = db.option("note", "line1\nline2\nGrüße §aÜmlaut");

        var entries = new LinkedHashMap<String, String>();
        entries.put("key: with colon", "val: 1");
        entries.put("true", "keyword-key");
        entries.put("123", "numeric-key");
        entries.put("normal_key", "Grüße §aÜmlaut");
        specialMap.set(entries);

        config.save();

        var reloaded = Config.of(file);
        var reloadedMap = reloaded.mapOption("special", String.class, String.class, Map.of());
        var reloadedNote = reloaded.section("database").option("note", "");
        reloaded.load();

        assertEquals(entries, reloadedMap.get());
        assertEquals("line1\nline2\nGrüße §aÜmlaut", reloadedNote.get());
    }

    @Test
    public void testEmptyYamlFile(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("empty.yml");
        Files.writeString(file, "");

        var config = Config.of(file);
        var opt = config.option("name", "fallback");
        config.load();

        assertEquals("fallback", opt.get());
        assertTrue(config.keys().isEmpty());
    }

    @Test
    public void testEmptyCollectionsLongStringsAndIntMapKeys(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("edge_collections.yml");
        var longUrl = "https://example.com/very/long/path/that/exceeds/eighty/characters/and/must/not/be/wrapped/by/snakeyaml";
        var withBlankLine = "first line\n\nthird line";

        var config = Config.of(file);
        var emptyList = config.listOption("empty_list", String.class, List.of());
        var emptyMap = config.mapOption("empty_map", String.class, String.class, Map.of());
        var intMap = config.mapOption("levels", Integer.class, String.class, Map.of(1, "Easy", 2, "Hard"));
        var db = config.section("nested");
        var url = db.option("url", longUrl);
        var note = db.option("note", withBlankLine);

        config.save();
        var raw = Files.readString(file);
        assertTrue(raw.contains("empty_list: []"), raw);
        assertTrue(raw.contains("empty_map: {}"), raw);
        assertTrue(raw.contains("url: " + longUrl), "Long string should not wrap:\n" + raw);
        assertFalse(raw.contains("  \n"), "Blank line inside multiline scalar should not have trailing spaces:\n" + raw);

        var reloaded = Config.of(file);
        var rEmptyList = reloaded.listOption("empty_list", String.class, List.of("default_should_be_overridden"));
        var rEmptyMap = reloaded.mapOption("empty_map", String.class, String.class, Map.of("x", "y"));
        var rIntMap = reloaded.mapOption("levels", Integer.class, String.class, Map.of());
        var rDb = reloaded.section("nested");
        var rUrl = rDb.option("url", "");
        var rNote = rDb.option("note", "");
        reloaded.load();

        assertEquals(List.of(), rEmptyList.get());
        assertEquals(Map.of(), rEmptyMap.get());
        assertEquals(Map.of(1, "Easy", 2, "Hard"), rIntMap.get());
        assertEquals(longUrl, rUrl.get());
        assertEquals(withBlankLine, rNote.get());
    }

    @Test
    public void testHashCharactersInYamlScalarsAndKeys(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("hashes.yml");
        var config = Config.of(file);
        var hex = config.option("hex_color", "#ff00aa");
        var inlineHash = config.option("inline_hash", "hello # not a comment");
        var midHash = config.option("mid_hash", "foo#bar");
        var hashMap = config.mapOption("colors", String.class, String.class, Map.of());

        var entries = new LinkedHashMap<String, String>();
        entries.put("#primary", "#112233");
        entries.put("label #1", "value #2");
        hashMap.set(entries);

        config.save();

        var reloaded = Config.of(file);
        var rHex = reloaded.option("hex_color", "");
        var rInline = reloaded.option("inline_hash", "");
        var rMid = reloaded.option("mid_hash", "");
        var rMap = reloaded.mapOption("colors", String.class, String.class, Map.of());
        reloaded.load();

        assertEquals("#ff00aa", rHex.get());
        assertEquals("hello # not a comment", rInline.get());
        assertEquals("foo#bar", rMid.get());
        assertEquals(entries, rMap.get());
    }

    record ServerEntry(String host, int port, Mode mode, Optional<String> label) {}

    @Test
    public void testRecordsRoundTrip(@TempDir Path tempDir) {
        var file = tempDir.resolve("records.yml");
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
    public void testNestedMapInListArraysAndControlCharKeys() throws Exception {
        var yaml = YamlFormat.yaml();

        // Maps inside lists have string-normalized keys
        var parsed = yaml.read(new java.io.StringReader("items:\n  - 1: one\n    true: yes_val\n"));
        @SuppressWarnings("unchecked")
        var items = (List<Map<String, Object>>) parsed.get("items");
        assertEquals("one", items.get(0).get("1"));
        assertEquals("yes_val", items.get(0).get("true"));

        // Java arrays serialize as valid YAML sequences and round-trip
        var entries = new java.util.LinkedHashMap<String, de.clickism.configured.format.WriteNode>();
        entries.put("arr", de.clickism.configured.format.WriteNode.Value.of(new String[]{"alpha", "beta"}));
        entries.put("line\nbreak\0nul", de.clickism.configured.format.WriteNode.Value.of("ok"));
        var serialized = yaml.writeToString(de.clickism.configured.format.WriteNode.Section.of(entries));
        var roundTripped = yaml.read(new java.io.StringReader(serialized));
        assertEquals(List.of("alpha", "beta"), roundTripped.get("arr"));
        assertEquals("ok", roundTripped.get("line\nbreak\0nul"));
    }
}
