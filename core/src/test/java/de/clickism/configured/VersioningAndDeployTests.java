/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.format.TestKeyValueFormat;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class VersioningAndDeployTests {

    @Test
    public void testVersioningDefaultsAndStrategies(@TempDir Path tempDir) {
        var file = tempDir.resolve("test.kv");

        var local = Config.of(file, new TestKeyValueFormat());
        assertEquals(Versioning.none(), local.versioning());
        assertTrue(local.version().isEmpty());

        local.version(3);
        assertEquals(Versioning.manual(3), local.versioning());
        assertEquals(Optional.of(3), local.version());

        var deployed = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv");
        assertEquals(Versioning.auto(), deployed.versioning());
        assertTrue(deployed.version().isEmpty());

        deployed.versioning(Versioning.sourceHash());
        assertEquals(Versioning.sourceHash(), deployed.versioning());

        deployed.versioning(Versioning.none());
        assertEquals(Versioning.none(), deployed.versioning());

        assertTrue(Versioning.isMetadataKey("_version"));
        assertTrue(Versioning.isMetadataKey("_source_hash"));
        assertFalse(Versioning.isMetadataKey("version"));
        assertFalse(Versioning.isMetadataKey(null));
    }

    @Test
    public void testManualVersioningLocalLifecycle(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("local_ver.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format).versioning(Versioning.manual(2));
        var count = config.option("count", 10);

        // Missing file with IGNORE_MISSING_FILE does not create file
        config.load(LoadPolicy.IGNORE_MISSING_FILE);
        assertFalse(Files.exists(file));
        assertEquals(0, format.writeCount());

        // Normal load creates missing file with _version=2
        config.load();
        assertTrue(Files.exists(file));
        assertEquals(1, format.writeCount());
        assertEquals(Optional.of(2), config.savedVersion());
        assertTrue(Files.readString(file).startsWith("_version=2\n"));

        // Matching version on disk does NOT trigger re-save
        format.resetWriteCount();
        config.load();
        assertEquals(0, format.writeCount());

        // Older version on disk triggers re-save and preserves values + unregistered keys
        Files.writeString(file, """
            _version=1
            count=42
            user_extra=keep
            """);
        config.load();
        assertEquals(1, format.writeCount());
        assertEquals(42, count.get());
        assertEquals(Optional.of(2), config.savedVersion());
        var content = Files.readString(file);
        assertTrue(content.contains("_version=2"));
        assertTrue(content.contains("user_extra=keep"));

        // Newer version on disk also counts as mismatch
        format.resetWriteCount();
        Files.writeString(file, "_version=99\ncount=7\n");
        config.load();
        assertEquals(1, format.writeCount());
        assertEquals(7, count.get());
        assertEquals(Optional.of(2), config.savedVersion());

        // IGNORE_VERSION_MISMATCH prevents re-saving on mismatch
        format.resetWriteCount();
        Files.writeString(file, "_version=1\ncount=15\n");
        config.load(LoadPolicy.IGNORE_VERSION_MISMATCH);
        assertEquals(0, format.writeCount());
        assertEquals(15, count.get());
        assertEquals(Optional.of(1), config.savedVersion());
    }

    @Test
    public void testSourceHashUnchangedPreservesUserEditsWithoutRewrite(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("textures.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format)
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();

        var deployedHash = config.savedSourceHash().orElseThrow();
        assertEquals(16, deployedHash.length());
        assertEquals(1, format.writeCount());

        // User edits a value AND deletes 'creeper', keeping the same _source_hash
        Files.writeString(file, "_source_hash=" + deployedHash + "\nvillager=user_custom\nzombie=tex_zombie_v2\n");
        format.resetWriteCount();

        config.load();
        // Because hash matches, no merge or write occurs — user's edits and deletion stay intact
        assertEquals(0, format.writeCount());
        assertEquals("user_custom", config.getString("villager"));
        assertFalse(config.contains("creeper"));
        assertEquals(Optional.of(deployedHash), config.savedSourceHash());
    }

    @Test
    public void testSourceHashMergeOnUpdateDeepMergesNestedMapsAndNulls(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("nested.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format)
            .deployFrom(VersioningAndDeployTests.class, "/nested_defaults.kv", DeployPolicy.MERGE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();

        var realHash = config.savedSourceHash().orElseThrow();
        assertEquals("localhost", config.getString("database.host"));
        assertEquals(10, config.getInt("database.pool.max"));

        // Simulate older deployed file: user edited host & pool.min, removed pool.max, nulled extra, added custom key
        Files.writeString(file, """
            _source_hash=0000000000000000
            title=My Custom Title
            database.host=db.prod.local
            database.pool.min=5
            database.pool.custom=keep_nested
            extra=null
            user_only=keep_root
            """);
        format.resetWriteCount();

        config.load();
        assertEquals(1, format.writeCount());

        // User overrides and custom keys preserved
        assertEquals("My Custom Title", config.getString("title"));
        assertEquals("db.prod.local", config.getString("database.host"));
        assertEquals(5, config.getInt("database.pool.min"));
        assertEquals("keep_nested", config.getString("database.pool.custom"));
        assertEquals("keep_root", config.getString("user_only"));

        // Missing & null keys merged from resource at both root and deeply nested levels
        assertEquals(3306, config.getInt("database.port"));
        assertEquals(10, config.getInt("database.pool.max"));
        assertEquals("from_resource", config.getString("extra"));

        // Both savedSourceHash() and in-memory rawData reflect the new hash immediately
        assertEquals(Optional.of(realHash), config.savedSourceHash());
        assertEquals(realHash, config.getString(Versioning.SOURCE_HASH_KEY));
        assertTrue(Files.readString(file).contains("_source_hash=" + realHash));

        // Next reload with no changes does NOT rewrite
        format.resetWriteCount();
        config.load();
        assertEquals(0, format.writeCount());
    }

    @Test
    public void testSourceHashReplaceOnUpdateAndIgnoreVersionMismatch(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("textures_replace.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format)
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();

        var realHash = config.savedSourceHash().orElseThrow();

        // Simulate outdated file with user edits
        Files.writeString(file, """
            _source_hash=outdated00000000
            villager=custom_villager
            user_only=should_disappear_on_replace
            """);
        format.resetWriteCount();

        // IGNORE_VERSION_MISMATCH skips replacement
        config.load(LoadPolicy.IGNORE_VERSION_MISMATCH);
        assertEquals(0, format.writeCount());
        assertEquals("custom_villager", config.getString("villager"));
        assertEquals(Optional.of("outdated00000000"), config.savedSourceHash());

        // Normal load triggers REPLACE_ON_UPDATE
        config.load();
        assertEquals(1, format.writeCount());
        assertEquals("tex_villager_v2", config.getString("villager"));
        assertEquals("tex_creeper_v2", config.getString("creeper"));
        assertFalse(config.contains("user_only"));
        assertEquals(Optional.of(realHash), config.savedSourceHash());

        // User edits with matching hash stay intact on reload
        Files.writeString(file, "_source_hash=" + realHash + "\nvillager=kept_custom\n");
        format.resetWriteCount();
        config.load();
        assertEquals(0, format.writeCount());
        assertEquals("kept_custom", config.getString("villager"));
    }

    @Test
    public void testExplicitSourceHashOverridesResourceVersionKey(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("forced_hash.kv");
        // /versioned.kv contains _version=2, but explicit Versioning.sourceHash() tracks by hash instead
        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/versioned.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();

        assertTrue(config.savedSourceHash().isPresent());
        assertTrue(config.savedVersion().isEmpty());
        var raw = Files.readString(file);
        assertTrue(raw.contains("_source_hash="));
        assertFalse(raw.contains("_version="));
        assertEquals("Hello v2", config.getString("greeting"));
    }

    @Test
    public void testSwitchingBetweenManualAndSourceHashVersioning(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("switch.kv");

        // Start with sourceHash versioning
        var hashConfig = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();
        assertTrue(hashConfig.savedSourceHash().isPresent());
        assertTrue(hashConfig.savedVersion().isEmpty());

        // Switch same file to manual(3) -> updates metadata to _version=3 and clears _source_hash
        var manualConfig = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .versioning(Versioning.manual(3))
            .load();
        assertEquals(Optional.of(3), manualConfig.savedVersion());
        assertTrue(manualConfig.savedSourceHash().isEmpty());
        assertTrue(Files.readString(file).contains("_version=3"));
        assertFalse(Files.readString(file).contains("_source_hash="));

        // Switch back to sourceHash -> updates metadata to _source_hash and clears _version
        var backToHash = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .versioning(Versioning.sourceHash())
            .load();
        assertTrue(backToHash.savedSourceHash().isPresent());
        assertTrue(backToHash.savedVersion().isEmpty());
        assertTrue(Files.readString(file).contains("_source_hash="));
        assertFalse(Files.readString(file).contains("_version="));
    }

    @Test
    public void testManualSavePreservesMetadataAcrossAutoAndSourceHash(@TempDir Path tempDir) throws Exception {
        // 1. SourceHash config saved manually preserves _source_hash (so next load doesn't re-merge)
        var hashFile = tempDir.resolve("save_hash.kv");
        var hashFormat = new TestKeyValueFormat();
        var hashConfig = Config.of(hashFile, hashFormat)
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.MERGE_ON_UPDATE)
            .load();
        var originalHash = hashConfig.savedSourceHash().orElseThrow();

        hashConfig.save();
        assertTrue(Files.readString(hashFile).contains("_source_hash=" + originalHash));

        hashFormat.resetWriteCount();
        hashConfig.load();
        assertEquals(0, hashFormat.writeCount());

        // IGNORE_UNREGISTERED strips _source_hash
        hashConfig.save(SavePolicy.IGNORE_UNREGISTERED);
        assertFalse(Files.readString(hashFile).contains("_source_hash="));

        // 2. Auto-versioned resource (_version=2) saved manually preserves _version=2
        var verFile = tempDir.resolve("save_ver.kv");
        var verFormat = new TestKeyValueFormat();
        var verConfig = Config.of(verFile, verFormat)
            .deployFrom(VersioningAndDeployTests.class, "/versioned.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .load();
        assertEquals(Optional.of(2), verConfig.savedVersion());

        verConfig.save();
        assertTrue(Files.readString(verFile).contains("_version=2"));

        verFormat.resetWriteCount();
        verConfig.load();
        assertEquals(0, verFormat.writeCount());
    }

    @Test
    public void testResourceVersionAutoVerbatimDeployAndMerge(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("verbatim.kv");
        var format = new TestKeyValueFormat();
        var config = Config.of(file, format)
            .deployFrom(VersioningAndDeployTests.class, "/versioned.kv", DeployPolicy.MERGE_ON_UPDATE)
            .load();

        // Initial deploy copied raw bytes verbatim (preserving resource comments, zero format.write calls)
        assertEquals(0, format.writeCount());
        assertTrue(Files.readString(file).contains("# Bundled versioned resource"));
        assertEquals(Optional.of(2), config.savedVersion());

        // Simulate older version on disk with custom greeting
        Files.writeString(file, """
            _version=1
            greeting=Custom Hello
            """);
        config.load();
        assertEquals(1, format.writeCount());
        assertEquals("Custom Hello", config.getString("greeting"));
        assertEquals("Goodbye v2", config.getString("farewell"));
        assertEquals(Optional.of(2), config.savedVersion());
        assertEquals(2, config.getInt(Versioning.VERSION_KEY));
    }

    @Test
    public void testIfMissingAndVersioningNoneNeverOverwrite(@TempDir Path tempDir) throws Exception {
        // DeployPolicy.IF_MISSING copies verbatim (no _source_hash) and never updates
        var ifMissingFile = tempDir.resolve("if_missing.kv");
        var format1 = new TestKeyValueFormat();
        var c1 = Config.of(ifMissingFile, format1)
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.IF_MISSING);

        c1.load(LoadPolicy.IGNORE_MISSING_FILE);
        assertFalse(Files.exists(ifMissingFile));

        c1.load();
        assertTrue(Files.exists(ifMissingFile));
        assertEquals(0, format1.writeCount());
        assertFalse(Files.readString(ifMissingFile).contains("_source_hash="));

        Files.writeString(ifMissingFile, "villager=user_kept\n");
        c1.load();
        assertEquals(0, format1.writeCount());
        assertEquals("user_kept", c1.getString("villager"));
        assertFalse(c1.contains("creeper"));

        // Versioning.none() with REPLACE_ON_UPDATE also copies verbatim and never overwrites
        var noneFile = tempDir.resolve("none_ver.kv");
        var format2 = new TestKeyValueFormat();
        var c2 = Config.of(noneFile, format2)
            .deployFrom(VersioningAndDeployTests.class, "/textures.kv", DeployPolicy.REPLACE_ON_UPDATE)
            .versioning(Versioning.none())
            .load();
        assertEquals(0, format2.writeCount());
        assertFalse(Files.readString(noneFile).contains("_source_hash="));

        Files.writeString(noneFile, "villager=user_kept_none\n");
        c2.load();
        assertEquals(0, format2.writeCount());
        assertEquals("user_kept_none", c2.getString("villager"));
    }

    @Test
    public void testMergeOnUpdateWithRegisteredOptions(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("registered_merge.kv");
        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/nested_defaults.kv", DeployPolicy.MERGE_ON_UPDATE);
        var title = config.option("title", "Code Default");
        var db = config.section("database");
        var host = db.option("host", "127.0.0.1");
        var port = db.option("port", 5432);

        // Pre-populate outdated file where user customized host and added an unregistered key
        Files.writeString(file, """
            _source_hash=old0000000000000
            database.host=custom.db
            custom_extra=preserved
            """);

        config.load();
        assertEquals("Default Title", title.get());
        assertEquals("custom.db", host.get());
        assertEquals(3306, port.get());
        assertEquals("preserved", config.getString("custom_extra"));
        assertEquals(10, config.getInt("database.pool.max"));
        assertTrue(config.savedSourceHash().isPresent());
        assertNotEquals("old0000000000000", config.savedSourceHash().get());
    }

    @Test
    public void testFreshDeployWithRegisteredOptionsWritesResourceValues(@TempDir Path tempDir) throws Exception {
        var file = tempDir.resolve("fresh_registered.kv");
        var config = Config.of(file, new TestKeyValueFormat())
            .deployFrom(VersioningAndDeployTests.class, "/nested_defaults.kv", DeployPolicy.MERGE_ON_UPDATE);
        var title = config.option("title", "Code Default");
        var db = config.section("database");
        var host = db.option("host", "127.0.0.1");
        var port = db.option("port", 5432);

        config.load();
        assertEquals("Default Title", title.get());
        assertEquals("localhost", host.get());
        assertEquals(3306, port.get());
        assertEquals(10, config.getInt("database.pool.max"));
        assertTrue(config.savedSourceHash().isPresent());
    }
}
