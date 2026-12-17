/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.codec.CodecException;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.format.TestKeyValueFormat;
import de.clickism.configured.format.WriteNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigTests {

    // Nested interface fixture for testing Config.sections(...)
    interface NestedSchema {
        Config CONFIG = Config.of("unused.kv", new TestKeyValueFormat())
            .version(1)
            .appendDefaults()
            .sections(Database.class);

        ConfigOption<String> APP_NAME = CONFIG.option("app_name", "Configured");

        interface Database {
            ConfigSection SECTION = CONFIG.section("database")
                .description("DB settings");

            ConfigOption<String> HOST = SECTION.option("host", "localhost")
                .description("DB host");

            ConfigOption<Integer> PORT = SECTION.option("port", 3306);

            ConfigSection POOL = SECTION.section("pool");
            ConfigOption<Integer> MAX_SIZE = POOL.option("max_size", 10);
        }
    }

    @Test
    public void testNestedInterfaceSections(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("nested.kv");
        var format = (TestKeyValueFormat) NestedSchema.CONFIG.format();
        NestedSchema.CONFIG.file(file.toFile());

        // Without touching NestedSchema.Database directly, load() must initialize it
        Files.writeString(file, """
            _version=1
            app_name=ClickVillagers
            database.host=db.example.com
            database.port=5432
            database.pool.max_size=25
            """);

        NestedSchema.CONFIG.load();

        assertEquals("ClickVillagers", NestedSchema.APP_NAME.get());
        assertEquals("db.example.com", NestedSchema.Database.HOST.get());
        assertEquals(5432, NestedSchema.Database.PORT.get());
        assertEquals(25, NestedSchema.Database.MAX_SIZE.get());

        // Flattened registeredOptions preserves declaration order and excludes _version
        var keys = NestedSchema.CONFIG.registeredOptions().stream().map(ConfigOption::fullKey).toList();
        assertEquals(List.of("app_name", "database.host", "database.port", "database.pool.max_size"), keys);

        // appendDefaults() cascaded from root Config into Database.HOST
        NestedSchema.CONFIG.save();
        var dbNode = (WriteNode.Section) format.lastWritten().entries().get("database");
        var hostNode = (WriteNode.Value) dbNode.entries().get("host");
        assertEquals("DB settings", dbNode.comments().description());
        assertEquals("DB host\nDefault: localhost", hostNode.comments().description());
    }

    @Test
    public void testVersioningAndMissingVersion(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("versioned.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format).version(2);
        var count = config.option("count", 10);

        // File missing _version triggers version mismatch and re-saves with _version=2 first
        Files.writeString(file, "count=42\n");
        config.load();

        assertEquals(42, count.get());
        assertEquals(Optional.of(2), config.savedVersion());
        var firstKey = format.lastWritten().entries().keySet().iterator().next();
        assertEquals(Config.VERSION_KEY, firstKey);
        assertTrue(config.findOption(Config.VERSION_KEY).isEmpty());
    }

    @Test
    public void testInvalidAndNullValuesFallbackCleanly(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("bad.kv");
        var config = Config.of(file, new TestKeyValueFormat());
        var port = config.option("port", 8080);
        var name = config.option("name", "default-name");

        Files.writeString(file, """
            port=not_an_int
            name=null
            """);

        config.load();
        assertEquals(8080, port.get());
        assertNull(port.getOrNull());
        assertEquals("default-name", name.get());
        assertNull(name.getOrNull());
    }

    @Test
    public void testDynamicReadsStrictDefaultOptionalAndDotPaths(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("dynamic.kv");
        Files.writeString(file, """
            _version=1
            villager=tex_villager
            zombie=tex_zombie
            enabled=true
            tags=[alpha,beta,alpha]
            scores.alice=10
            scores.bob=20
            nested.pool.count=5
            bad_int=not_a_number
            """);

        var config = Config.of(file, new TestKeyValueFormat()).load();

        // Strict reads succeed on valid keys & dot-paths
        assertEquals("tex_villager", config.getString("villager"));
        assertTrue(config.getBoolean("enabled"));
        assertEquals(List.of("alpha", "beta", "alpha"), config.getList("tags", String.class));
        assertEquals(Set.of("alpha", "beta"), config.getSet("tags", String.class));
        assertEquals(Map.of("alice", 10, "bob", 20), config.getMap("scores", String.class, Integer.class));
        assertEquals(5, config.getInt("nested.pool.count"));
        assertTrue(config.contains("nested.pool.count"));
        assertFalse(config.contains("nested.pool.missing"));
        assertFalse(config.contains("nested."));
        assertTrue(config.getSection("nested.").isEmpty());

        // Strict reads throw NoSuchElementException when missing and CodecException when wrong type
        assertThrows(NoSuchElementException.class, () -> config.getString("missing"));
        assertThrows(NoSuchElementException.class, () -> config.getInt("nested.missing.count"));
        assertThrows(CodecException.class, () -> config.getInt("bad_int"));

        // Default overloads never throw on missing or invalid values
        assertEquals("fallback", config.getString("missing", "fallback"));
        assertEquals(99, config.getInt("bad_int", 99));
        assertEquals(5, config.getOrDefault("nested.pool.count", 1));
        assertEquals(List.of("x"), config.getList("missing", String.class, List.of("x")));
        assertEquals(Set.of("x"), config.getSet("missing", String.class, Set.of("x")));
        assertEquals(Map.of("k", 1), config.getMap("missing", String.class, Integer.class, Map.of("k", 1)));

        // Optional / nullable reads return empty / null safely
        assertEquals(Optional.of("tex_zombie"), config.getOptional("zombie", String.class));
        assertEquals(Optional.empty(), config.getOptional("missing", String.class));
        assertEquals(Optional.empty(), config.getOptional("bad_int", Integer.class));
        assertNull(config.getOrNull("bad_int", Integer.class));

        // Nested dynamic section via dot-path
        var pool = config.getSection("nested.pool").orElseThrow();
        assertEquals("nested.pool", pool.fullKey());
        assertEquals(5, pool.getInt("count"));

        // asMap skips _version and invalid/non-string entries (like nested maps/lists) cleanly
        var map = config.asMap(Codecs.STRING);
        assertEquals("tex_villager", map.get("villager"));
        assertEquals("tex_zombie", map.get("zombie"));
        assertFalse(map.containsKey(Config.VERSION_KEY));
        assertFalse(map.containsKey("nested"));
    }

    @Test
    public void testUnregisteredPreservedByDefaultAndSkippedWithIgnorePolicy(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("migrate.kv");
        Files.writeString(file, """
            old_port=9090
            old_db.host=legacy.local
            extra_key=keep_me
            null_key=null
            """);

        var format = new TestKeyValueFormat();
        var config = Config.of(file, format);
        var port = config.option("port", 8080).alternativeKey("old_port");
        var db = config.section("database").alternativeKey("old_db");
        var host = db.option("host", "localhost");

        config.load();
        assertEquals(9090, port.get());
        assertEquals("legacy.local", host.get());

        // By default, unregistered keys are preserved while null and migrated alternative keys are dropped
        config.save();
        var defaultWrittenKeys = format.lastWritten().entries().keySet();
        assertTrue(defaultWrittenKeys.contains("port"));
        assertTrue(defaultWrittenKeys.contains("database"));
        assertTrue(defaultWrittenKeys.contains("extra_key"));
        assertFalse(defaultWrittenKeys.contains("old_port"));
        assertFalse(defaultWrittenKeys.contains("old_db"));
        assertFalse(defaultWrittenKeys.contains("null_key"));

        // With IGNORE_UNREGISTERED, unregistered keys are omitted
        config.save(SavePolicy.IGNORE_UNREGISTERED);
        var strippedKeys = format.lastWritten().entries().keySet();
        assertTrue(strippedKeys.contains("port"));
        assertTrue(strippedKeys.contains("database"));
        assertFalse(strippedKeys.contains("extra_key"));
    }

    @Test
    public void testDeployFromWithSourceHashAndMergeOnUpdate(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("textures.kv");
        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(ConfigTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .load();

        assertTrue(Files.exists(file));
        assertEquals("tex_villager_v2", config.getString("villager"));
        assertEquals("tex_creeper_v2", config.getString("creeper"));
        assertTrue(config.contains(Config.SOURCE_HASH_KEY));

        // Simulate user editing villager + older source hash missing creeper
        Files.writeString(file, """
            _source_hash=oldhash000000000
            villager=custom_user_texture
            zombie=tex_zombie_v1
            """);

        config.load();
        // User overrides preserved, new key 'creeper' merged from bundled resource!
        assertEquals("custom_user_texture", config.getString("villager"));
        assertEquals("tex_zombie_v1", config.getString("zombie"));
        assertEquals("tex_creeper_v2", config.getString("creeper"));
    }

    @Test
    public void testDeployFromWithResourceOnlyVersionAndReplace(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("lang.kv");
        // No .version(...) in code — resource's _version=2 is the single source of truth!
        Files.writeString(file, """
            _version=1
            greeting=Old Greeting
            """);

        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(ConfigTests.class, "/versioned.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .load();

        assertEquals(Optional.of(2), config.savedVersion());
        assertEquals("Hello v2", config.getString("greeting"));
        assertEquals("Goodbye v2", config.getString("farewell"));

        // Edit file keeping _version=2 — reloading must NOT overwrite user edits
        Files.writeString(file, """
            _version=2
            greeting=Custom Greeting
            """);
        config.load();
        assertEquals("Custom Greeting", config.getString("greeting"));
    }

    @Test
    public void testDeployFromCodeVersionOverridesResourceVersionNoLoop(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("override_ver.kv");
        // Resource has _version=2, code specifies .version(5) — must stamp _version=5 (no infinite redeploy loop!)
        var config = Config.of(file, new TestKeyValueFormat())
            .version(5)
            .deployFrom(ConfigTests.class, "/versioned.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .load();

        assertEquals(Optional.of(5), config.savedVersion());
        assertTrue(Files.readString(file).contains("_version=5"));

        // Subsequent load with user edit at _version=5 must keep user edit
        Files.writeString(file, """
            _version=5
            greeting=Kept On Reload
            """);
        config.load();
        assertEquals("Kept On Reload", config.getString("greeting"));
    }

    @Test
    public void testDeployFromMissingResourceFallsBackToLocalFile(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("custom_lang.kv");
        Files.writeString(file, "greeting=Bonjour\n");

        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(ConfigTests.class, "/does_not_exist.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .load();

        assertEquals("Bonjour", config.getString("greeting"));
    }

    @Test
    public void testEventsOnLoadAndSave(@TempDir Path tempDir) {
        var file = tempDir.resolve("events.kv");
        var events = new ArrayList<String>();
        var config = Config.of(file, new TestKeyValueFormat());
        var count = config.option("count", 5)
            .onLoad(v -> events.add("load:" + v))
            .onChange(v -> events.add("change:" + v))
            .onSave(v -> events.add("save:" + v));

        config.load(); // missing file -> creates/saves, then fires load + change
        count.set(10);
        config.save();

        assertEquals(List.of("save:5", "load:5", "change:5", "change:10", "save:10"), events);
    }

    @Test
    public void testChildAppendDefaultsNullDisablesInheritedFormatter(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("defaults_disable.properties");
        var config = Config.of(file);
        config.appendDefaults();
        config.option("root_opt", 1).description("Root option");

        var child = config.section("child").appendDefaults(null);
        child.option("child_opt", 2).description("Child option");
        var grandChild = child.section("grand");
        grandChild.option("grand_opt", 3).description("Grand option");

        config.save();
        var content = Files.readString(file);
        assertTrue(content.contains("Default: 1"), content);
        assertFalse(content.contains("Default: 2"), content);
        assertFalse(content.contains("Default: 3"), content);
    }

    @Test
    public void testReadOnlyDynamicSectionViewRejectsMutations(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("dynamic_ro.properties");
        Files.writeString(file, "nested.value=42\n");
        var config = Config.of(file).load();

        var view = config.getSection("nested").orElseThrow();
        assertEquals(42, view.getInt("value"));
        assertThrows(UnsupportedOperationException.class, () -> view.option("x", 1));
        assertThrows(UnsupportedOperationException.class, () -> view.section("sub"));
        assertThrows(UnsupportedOperationException.class, () -> view.description("desc"));
        assertThrows(UnsupportedOperationException.class, () -> view.header("hdr"));
        assertThrows(UnsupportedOperationException.class, () -> view.footer("ftr"));
        assertThrows(UnsupportedOperationException.class, () -> view.appendDefaults());
        assertThrows(UnsupportedOperationException.class, () -> view.alternativeKey("alt"));
    }

    @Test
    public void testNestedMetadataKeysPreservedInAsMapUnregisteredAndMerge(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("nested_meta.properties");
        Files.writeString(file, """
            _version=1
            schema._version=99
            schema._source_hash=abc123
            schema.name=test
            """);

        var config = Config.of(file).version(1);
        var schema = config.section("schema");
        config.load();

        // Root asMap excludes root metadata keys
        assertFalse(config.asMap(Codecs.RAW).containsKey("_version"));
        // Nested section asMap preserves nested _version and _source_hash
        var nestedMap = schema.asMap(Codecs.RAW);
        assertEquals(99L, nestedMap.get("_version"));
        assertEquals("abc123", nestedMap.get("_source_hash"));
        assertEquals("test", nestedMap.get("name"));

        // Re-saving preserves unregistered nested metadata keys
        config.save();
        var reloaded = Config.of(file).load();
        assertEquals(99, reloaded.getInt("schema._version"));
        assertEquals("abc123", reloaded.getString("schema._source_hash"));

        // deepMergeDefaults skips root metadata keys but merges nested ones
        var merged = ResourceDeployer.deepMergeDefaults(
            Map.of("schema", Map.of("name", "user")),
            Map.of("_version", 2, "schema", Map.of("_version", 7, "name", "default"))
        );
        assertFalse(merged.containsKey("_version"));
        @SuppressWarnings("unchecked")
        var mergedSchema = (Map<String, Object>) merged.get("schema");
        assertEquals(7, mergedSchema.get("_version"));
        assertEquals("user", mergedSchema.get("name"));
    }

    @Test
    public void testCustomCodecNeverReceivesNullOnLoad(@TempDir Path tempDir) {
        var file = tempDir.resolve("null_value.kv");
        var customFormat = new TestKeyValueFormat() {
            @Override
            public Map<String, Object> read(java.io.Reader reader) {
                var map = new LinkedHashMap<String, Object>();
                map.put("strict", null);
                return map;
            }
        };
        var strictCodec = new de.clickism.configured.codec.Codec<String>() {
            @Override
            public String decode(Object raw) {
                if (raw == null) throw new AssertionError("Codec.decode must not be called with null");
                return raw.toString();
            }

            @Override
            public Object encode(String value) {
                return value;
            }
        };
        var config = Config.of(file, customFormat);
        var opt = config.option("strict", "fallback", strictCodec);
        config.save(); // create file
        config.load();
        assertEquals("fallback", opt.get());
    }

    @Test
    public void testManualVersionSaveClearsStaleSourceHash(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("stale_hash.properties");
        Files.writeString(file, "_source_hash=deadbeef12345678\nname=Alice\n");

        var config = Config.of(file).load();
        assertEquals(Optional.of("deadbeef12345678"), config.savedSourceHash());

        config.version(2).save();
        assertEquals(Optional.of(2), config.savedVersion());
        assertTrue(config.savedSourceHash().isEmpty());
    }
}
