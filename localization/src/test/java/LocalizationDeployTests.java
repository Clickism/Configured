/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import de.clickism.configured.DeployPolicy;
import de.clickism.configured.LoadPolicy;
import de.clickism.configured.Versioning;
import de.clickism.configured.localization.Localization;
import de.clickism.configured.localization.LocalizationKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class LocalizationDeployTests {

    private static final LocalizationKey USER_NOT_FOUND = LocalizationKey.of("user_not_found", "username");
    private static final LocalizationKey OPERATION_SUCCESS = LocalizationKey.of("operation_success", "player", "action");
    private static final LocalizationKey GREETING = LocalizationKey.of("greeting", "user");

    @Test
    public void testFirstDeployVerbatimPreservesComments(@TempDir Path tempDir) throws IOException {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .resourceProvider(LocalizationDeployTests.class, lang -> "/locales/" + lang + ".yml")
            .load();

        var deployed = tempDir.resolve("en_US.yml");
        assertTrue(Files.exists(deployed));
        var content = Files.readString(deployed);
        assertTrue(content.contains("# English localization file"), "Versioned resource should deploy verbatim with comments");
        assertEquals(Optional.of(2), loc.config().orElseThrow().savedVersion());
        assertEquals("Hello Alice!", loc.get(GREETING, "alice"));
        assertEquals("Main Menu", loc.get("menu.title"));
        assertEquals(
            List.of("=== Welcome Alice ===", "You have 4 messages."),
            loc.getLines(LocalizationKey.of("welcome_banner", "user", "count"), "alice", 4)
        );
    }

    @Test
    public void testMergeOnUpdateWithManualVersionPreservesUserEditsAndAddsMissingKeys(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.json");
        Files.writeString(file, """
            {
              "_version": 1,
              "user_not_found": "Custom: {username} is gone.",
              "custom_extra": "Keep me!"
            }
            """);

        // Default deployPolicy is MERGE_ON_UPDATE
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .version(3)
            .language("en_US")
            .resourceProvider(LocalizationDeployTests.class, lang -> "/" + lang + ".json")
            .load();

        assertEquals(DeployPolicy.MERGE_ON_UPDATE, loc.deployPolicy());
        // User edit preserved
        assertEquals("Custom: Alice is gone.", loc.get(USER_NOT_FOUND, "Alice"));
        // User's custom key preserved
        assertEquals("Keep me!", loc.get("custom_extra"));
        // New keys from resource merged in
        assertEquals("There was an error in the configuration.", loc.get("configuration_error"));
        assertEquals("Bob has successfully logged in.", loc.get(OPERATION_SUCCESS, "Bob", "logged in"));
        // Version updated on disk
        assertEquals(Optional.of(3), loc.config().orElseThrow().savedVersion());
    }

    @Test
    public void testReplaceOnUpdateWithManualVersionOverwritesDiskFile(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.json");
        Files.writeString(file, """
            {
              "_version": 1,
              "user_not_found": "Old custom message.",
              "custom_extra": "Should be replaced away"
            }
            """);

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .version(3)
            .language("en_US")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/" + lang + ".json",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        assertEquals("User Alice could not be found.", loc.get(USER_NOT_FOUND, "Alice"));
        assertFalse(loc.has("custom_extra"));
        assertEquals(Optional.of(3), loc.config().orElseThrow().savedVersion());
    }

    @Test
    public void testNoVersionMismatchDoesNotOverwriteOrMerge(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.json");
        Files.writeString(file, """
            {
              "_version": 3,
              "user_not_found": "User edited at v3."
            }
            """);

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .version(3)
            .language("en_US")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/" + lang + ".json",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        assertEquals("User edited at v3.", loc.get(USER_NOT_FOUND, "Alice"));
        assertFalse(loc.has("configuration_error"));
    }

    @Test
    public void testManualVersionStampsUnversionedResourceWithoutRedeployLoop(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("no_version.json");
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .version(3)
            .language("no_version")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/" + lang + ".json",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        assertEquals("""
            {
              "_version": 3,
              "user_not_found": "User {username} could not be found.",
              "configuration_error": "There was an error in the configuration.",
              "invalid_input": "The input provided is invalid.",
              "operation_success": "{player} has successfully {action}.",
              "operation_failed": "Operation failed due to {reason}: {details}."
            }""", Files.readString(file));

        // User edits file while keeping _version: 3 -> reloading must NOT redeploy
        Files.writeString(file, Files.readString(file).replace("could not be found.", "vanished."));
        loc.load();
        assertEquals("User Alice vanished.", loc.get(USER_NOT_FOUND, "Alice"));
    }

    @Test
    public void testSourceHashMergeOnUpdateForUnversionedResources(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en.yml");

        // Deploy v1 unversioned resource -> Versioning.auto() stamps _source_hash
        var v1 = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(LocalizationDeployTests.class, lang -> "/locales/v1_" + lang + ".yml")
            .load();

        var v1Hash = v1.config().orElseThrow().savedSourceHash().orElseThrow();
        assertEquals("Hello Alice", v1.get(GREETING, "Alice"));
        assertEquals("Menu v1", v1.get("menu.title"));

        // User customizes greeting, nested menu.title, and adds a custom key
        Files.writeString(file, """
            _source_hash: "%s"
            greeting: "Howdy {user}!"
            custom_note: "Server custom text"
            menu:
              title: "My Custom Menu"
              footer: "Footer v1"
            """.formatted(v1Hash));

        // Reloading against same v1 resource does NOT touch disk
        v1.load();
        assertEquals("Howdy Alice!", v1.get(GREETING, "Alice"));
        assertFalse(v1.has("farewell"));

        // Upgrade resource to v2 -> MERGE_ON_UPDATE preserves edits & merges new top-level + nested keys
        var v2 = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v2_" + lang + ".yml",
                DeployPolicy.MERGE_ON_UPDATE
            )
            .load();

        var v2Hash = v2.config().orElseThrow().savedSourceHash().orElseThrow();
        assertNotEquals(v1Hash, v2Hash);
        // Preserved user edits
        assertEquals("Howdy Alice!", v2.get(GREETING, "Alice"));
        assertEquals("My Custom Menu", v2.get("menu.title"));
        assertEquals("Server custom text", v2.get("custom_note"));
        // Merged new keys (both root and nested)
        assertEquals("Goodbye Alice!", v2.get(LocalizationKey.of("farewell", "user"), "Alice"));
        assertEquals("Need help?", v2.get("menu.help"));
    }

    @Test
    public void testSourceHashReplaceOnUpdateForUnversionedResources(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en.yml");

        // Deploy v1
        var v1 = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v1_" + lang + ".yml",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        var v1Hash = v1.config().orElseThrow().savedSourceHash().orElseThrow();
        Files.writeString(file, """
            _source_hash: "%s"
            greeting: "Custom v1"
            """.formatted(v1Hash));

        // Upgrade to v2 with REPLACE_ON_UPDATE -> overwrites completely
        var v2 = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v2_" + lang + ".yml",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        assertEquals("Welcome Alice!", v2.get(GREETING, "Alice"));
        assertEquals("Menu v2", v2.get("menu.title"));
        assertEquals("Need help?", v2.get("menu.help"));
        assertNotEquals(v1Hash, v2.config().orElseThrow().savedSourceHash().orElseThrow());
    }

    @Test
    public void testDeployPolicyIfMissingCopiesVerbatimAndNeverUpdates(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en.yml");

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v1_" + lang + ".yml",
                DeployPolicy.IF_MISSING
            )
            .load();

        var deployed = Files.readString(file);
        assertTrue(deployed.contains("# Unversioned v1 resource"));
        assertFalse(deployed.contains("_source_hash"));
        assertEquals("Hello Alice", loc.get(GREETING, "Alice"));

        // User edits file and we switch resource to v2 -> IF_MISSING must never overwrite or merge
        Files.writeString(file, "greeting: \"Stay untouched {user}\"\n");
        var v2 = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v2_" + lang + ".yml",
                DeployPolicy.IF_MISSING
            )
            .load();

        assertEquals("Stay untouched Alice", v2.get(GREETING, "Alice"));
        assertFalse(v2.has("farewell"));
    }

    @Test
    public void testVersioningSourceHashOverridesVersionedResource(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .versioning(Versioning.sourceHash())
            .resourceProvider(LocalizationDeployTests.class, lang -> "/locales/" + lang + ".yml")
            .load();

        var cfg = loc.config().orElseThrow();
        assertTrue(cfg.savedSourceHash().isPresent());
        assertTrue(cfg.savedVersion().isEmpty());
    }

    @Test
    public void testVersioningNoneDisablesResourceUpdates(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.json");
        Files.writeString(file, """
            {
              "_version": 1,
              "user_not_found": "Stay at v1."
            }
            """);

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .language("en_US")
            .versioning(Versioning.none())
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/" + lang + ".json",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load();

        assertEquals("Stay at v1.", loc.get(USER_NOT_FOUND, "Alice"));
    }

    @Test
    public void testLoadPoliciesForwardedToLanguageConfigs(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.json");

        // IGNORE_MISSING_FILE prevents creating/deploying the file
        var locMissing = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .language("en_US")
            .resourceProvider(LocalizationDeployTests.class, lang -> "/" + lang + ".json")
            .load(LoadPolicy.IGNORE_MISSING_FILE);
        assertFalse(Files.exists(file));
        assertFalse(locMissing.has(USER_NOT_FOUND));

        // IGNORE_VERSION_MISMATCH skips updates even on version mismatch
        Files.writeString(file, """
            {
              "_version": 1,
              "user_not_found": "Keep old version."
            }
            """);
        var locIgnoreUpdate = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .version(3)
            .language("en_US")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/" + lang + ".json",
                DeployPolicy.REPLACE_ON_UPDATE
            )
            .load(LoadPolicy.IGNORE_VERSION_MISMATCH);
        assertEquals("Keep old version.", locIgnoreUpdate.get(USER_NOT_FOUND, "Alice"));
    }

    @Test
    public void testFallbackLanguageIndependentlyDeploysAndUpdatesOwnVersion(@TempDir Path tempDir) throws IOException {
        // Primary de_DE is already up-to-date at _version: 1, while fallback en_US is outdated at _version: 1 (resource is v2!)
        Files.writeString(tempDir.resolve("de_DE.yml"), """
            _version: 1
            greeting: "Hallo {^user}!"
            """);
        Files.writeString(tempDir.resolve("en_US.yml"), """
            _version: 1
            greeting: "Old English"
            """);

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("de_DE")
            .fallbackLanguage("en_US")
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/" + lang + ".yml",
                DeployPolicy.MERGE_ON_UPDATE
            )
            .load();

        // Primary stayed at version 1 and kept its translation
        assertEquals(Optional.of(1), loc.config().orElseThrow().savedVersion());
        assertEquals("Hallo Anna!", loc.get(GREETING, "anna"));

        // Fallback independently detected v1 != v2 and merged new keys from en_US.yml!
        assertEquals(Optional.of(2), loc.fallbackConfig().orElseThrow().savedVersion());
        assertEquals("Main Menu", loc.get("menu.title"));
        assertEquals("Welcome back, Anna", loc.get(LocalizationKey.of("menu.subtitle", "user"), "anna"));
    }

    @Test
    public void testExternalCustomLanguageFileNotInResourcesFallsBackToFallbackLanguage(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("fr_FR.yml"), """
            greeting: "Bonjour {^user}!"
            """);

        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("fr_FR")
            .fallbackLanguage("en_US")
            .resourceProvider(LocalizationDeployTests.class, lang -> "/locales/" + lang + ".yml")
            .load();

        // Loaded from local fr_FR.yml
        assertEquals("Bonjour Marie!", loc.get(GREETING, "marie"));
        // Missing in fr_FR.yml -> deployed and read from bundled en_US.yml
        assertEquals("Main Menu", loc.get("menu.title"));
        assertTrue(Files.exists(tempDir.resolve("en_US.yml")));
    }

    @Test
    public void testConfigureFormatIndentRespectedOnMerge(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en.yml");
        Files.writeString(file, """
            _source_hash: "0000000000000000"
            greeting: "Custom {user}"
            """);

        Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en")
            .configureFormat(format -> format.indent(4))
            .resourceProvider(
                LocalizationDeployTests.class,
                lang -> "/locales/v2_" + lang + ".yml",
                DeployPolicy.MERGE_ON_UPDATE
            )
            .load();

        var written = Files.readString(file);
        assertTrue(written.contains("    title: Menu v2"), "Expected 4-space indentation in merged YAML:\n" + written);
    }
}
