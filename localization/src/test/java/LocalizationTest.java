/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import de.clickism.configured.localization.Localization;
import de.clickism.configured.localization.LocalizationKey;
import de.clickism.configured.localization.Parameters;
import de.clickism.configured.localization.Translatable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class LocalizationTest {

    private static Localization localization;

    enum Message implements Translatable {
        @Parameters("username")
        USER_NOT_FOUND,
        CONFIGURATION_ERROR,
        INVALID_INPUT,
        @Parameters({"player", "action"})
        OPERATION_SUCCESS,
        @Parameters({"reason", "details"})
        OPERATION_FAILED,
        MENU$TITLE,
        @Parameters("user")
        MENU$SUBTITLE,
        @Parameters({"user", "count"})
        WELCOME_BANNER,
        @Parameters("item")
        CUSTOM_BODY {
            @Override
            public String key() {
                return "custom.item";
            }
        };

        @Override
        public Localization localization() {
            return localization;
        }
    }

    @Test
    public void testBasicYamlLocalization(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            _version: 2
            user_not_found: "User {username} could not be found."
            configuration_error: "There was an error in the configuration."
            invalid_input: "The input provided is invalid."
            operation_success: "{player} has successfully {action}."
            operation_failed: "Operation failed due to {reason}: {details}."
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .version(2)
            .fallbackLanguage("en_US")
            .language("en_US")
            .load();

        assertEquals("User Alice could not be found.", Message.USER_NOT_FOUND.get("Alice"));
        assertEquals("There was an error in the configuration.", Message.CONFIGURATION_ERROR.get());
        assertEquals("The input provided is invalid.", Message.INVALID_INPUT.get());
        assertEquals("Bob has successfully logged in.", Message.OPERATION_SUCCESS.get("Bob", "logged in"));
        assertEquals(
            "Operation failed due to network error: Connection timed out.",
            Message.OPERATION_FAILED.get("network error", "Connection timed out")
        );
    }

    @Test
    public void testCapitalizationAndCustomParameterFormat(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            greeting: "{^user} says hello to {user}!"
            empty_cap: "Value: {^user}"
            unicode_cap: "{^word}!"
            custom_fmt: "<^player> won <points> pts"
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .load();

        var greetingKey = LocalizationKey.of("greeting", "user");
        assertEquals("Alice says hello to alice!", localization.get(greetingKey, "alice"));
        assertEquals("Value: ", localization.get(LocalizationKey.of("empty_cap", "user"), ""));
        assertEquals("Über!", localization.get(LocalizationKey.of("unicode_cap", "word"), "über"));

        localization.parameterFormat("<%s>");
        var customKey = LocalizationKey.of("custom_fmt", "player", "points");
        assertEquals("Steve won 42 pts", localization.get(customKey, "steve", 42));
    }

    @Test
    public void testPositionalAndNamedMapParameters(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            positional: "{^0} bought {1} apples for {0}."
            named: "{^buyer} paid {amount} gold to {seller}."
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .load();

        assertEquals("Alice bought 5 apples for alice.", localization.get("positional", "alice", 5));
        assertEquals(
            "Bob paid 100 gold to Charlie.",
            localization.get("named", Map.of("buyer", "bob", "amount", 100, "seller", "Charlie"))
        );
    }

    @Test
    public void testSinglePassPreventsDoubleSubstitution(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            operation_success: "{player} did {action}"
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .load();

        // First param contains literal "{action}" — must NOT be replaced by second param
        assertEquals(
            "{action} did jumping",
            Message.OPERATION_SUCCESS.get("{action}", "jumping")
        );
    }

    @Test
    public void testMissingExtraAndNullParameters(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            operation_success: "{player} did {action}"
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .load();

        // Too few params leaves remaining placeholders intact
        assertEquals("Alice did {action}", Message.OPERATION_SUCCESS.get("Alice"));
        // Extra params are ignored
        assertEquals("Alice did run", Message.OPERATION_SUCCESS.get("Alice", "run", "ignored"));
        // Null param renders as "null"
        assertEquals("null did run", Message.OPERATION_SUCCESS.get(null, "run"));
    }

    @Test
    public void testNestedKeysMultilineAndTranslatableHelpers(@TempDir Path tempDir) throws IOException {
        var file = tempDir.resolve("en_US.yml");
        Files.writeString(file, """
            menu:
              title: "Main Menu"
              subtitle: "Hello {^user}"
            welcome_banner:
              - "Line 1: {^user}"
              - "Line 2: {count} items"
            custom:
              item: "Picked up {item}"
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .load();

        assertEquals("Main Menu", Message.MENU$TITLE.get());
        assertEquals("Hello Alex", Message.MENU$SUBTITLE.get("alex"));
        assertEquals(
            "Line 1: Alex\nLine 2: 3 items",
            Message.WELCOME_BANNER.get("alex", 3)
        );
        assertEquals(
            List.of("Line 1: Alex", "Line 2: 3 items"),
            Message.WELCOME_BANNER.getLines("alex", 3)
        );
        // Enum constant with class body still resolves @Parameters properly
        assertEquals("Picked up Diamond", Message.CUSTOM_BODY.get("Diamond"));

        // Optional / existence checks
        assertTrue(Message.MENU$TITLE.exists());
        assertFalse(Message.INVALID_INPUT.exists());
        assertEquals(Optional.of("Main Menu"), Message.MENU$TITLE.getOptional());
        assertEquals(Optional.empty(), Message.INVALID_INPUT.getOptional());
        assertEquals("invalid_input", Message.INVALID_INPUT.get());

        // Section maps are not treated as message strings
        assertFalse(localization.has("menu"));
        assertEquals(Optional.empty(), localization.getOptional("menu"));
    }

    @Test
    public void testFallbackLanguageAndClearingStaleFallback(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("en_US.yml"), """
            user_not_found: "User {username} not found."
            configuration_error: "Config error."
            """);
        Files.writeString(tempDir.resolve("de_DE.yml"), """
            user_not_found: "Benutzer {username} nicht gefunden."
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .fallbackLanguage("en_US")
            .language("de_DE")
            .load();

        // Present in primary
        assertEquals("Benutzer Max nicht gefunden.", Message.USER_NOT_FOUND.get("Max"));
        // Missing in primary -> falls back to en_US
        assertEquals("Config error.", Message.CONFIGURATION_ERROR.get());
        // Missing in both -> key name
        assertEquals("invalid_input", Message.INVALID_INPUT.get());
        assertTrue(localization.fallbackConfig().isPresent());

        // Switch primary to match fallback -> stale fallbackConfig must be cleared
        localization.language("en_US").load();
        assertTrue(localization.fallbackConfig().isEmpty());
        assertEquals("User Max not found.", Message.USER_NOT_FOUND.get("Max"));

        // Remove fallback and reload de_DE -> previously cached en_US fallback must not linger
        localization.fallbackLanguage(null).language("de_DE").load();
        assertTrue(localization.fallbackConfig().isEmpty());
        assertEquals("configuration_error", Message.CONFIGURATION_ERROR.get());
    }

    @Test
    public void testTurkishLocaleDoesNotCorruptEnumKeys() {
        var previous = Locale.getDefault();
        try {
            Locale.setDefault(new Locale("tr", "TR"));
            assertEquals("invalid_input", Message.INVALID_INPUT.key());
            assertEquals("menu.title", Message.MENU$TITLE.key());
        } finally {
            Locale.setDefault(previous);
        }
    }

    @Test
    public void testLocalSkeletonGenerationWithRegisteredKeys(@TempDir Path tempDir) throws IOException {
        localization = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .language("en_US")
            .version(1)
            .registerKey(Message.USER_NOT_FOUND)
            .registerKey(Message.CONFIGURATION_ERROR)
            .load();

        var file = tempDir.resolve("en_US.yml");
        assertTrue(Files.exists(file));
        var content = Files.readString(file);
        assertTrue(content.contains("_version: 1"));
        assertTrue(content.contains("user_not_found: user_not_found"));
        assertTrue(content.contains("configuration_error: configuration_error"));

        // Edit one translation and add a new key + bump version -> preserves edit and adds new key
        Files.writeString(file, """
            _version: 1
            user_not_found: "Custom missing user {username}"
            configuration_error: "configuration_error"
            """);

        localization
            .version(2)
            .registerKey(Message.INVALID_INPUT)
            .load();

        assertEquals("Custom missing user Sam", Message.USER_NOT_FOUND.get("Sam"));
        assertTrue(localization.has(Message.INVALID_INPUT));
        var updated = Files.readString(file);
        assertTrue(updated.contains("_version: 2"));
        assertTrue(updated.contains("Custom missing user {username}"));
        assertTrue(updated.contains("invalid_input: invalid_input"));
    }

    @Test
    public void testInvalidParameterFormatFailsFast(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString());
        assertThrows(RuntimeException.class, () -> loc.parameterFormat("%d"));
        assertThrows(IllegalArgumentException.class, () -> loc.parameterFormat("no_placeholder"));
        assertThrows(NullPointerException.class, () -> LocalizationKey.of(null));
        assertThrows(NullPointerException.class, () -> LocalizationKey.of("k", (String[]) null));
    }

    @Test
    public void testCallerProvidedFormatIsNotMutated(@TempDir Path tempDir) {
        var sharedFormat = de.clickism.configured.format.properties.PropertiesFormat.properties();
        sharedFormat.separateConfigOptions(true);
        Localization.of(lang -> tempDir.resolve(lang + ".properties").toString(), sharedFormat);
        assertTrue(sharedFormat.separateConfigOptions(), "Caller-supplied ConfigFormat should not be mutated");
    }

    @Test
    public void testPropertiesLocalization(@TempDir Path tempDir) throws IOException {
        Files.writeString(tempDir.resolve("en_US.properties"), """
            # Properties locale file
            user_not_found=User {username} could not be found.
            menu.title=Main Menu
            menu.subtitle=Welcome {^user}!
            welcome_banner=Line 1: {^user}\\nLine 2: {count} items
            """);

        localization = Localization.of(lang -> tempDir.resolve(lang + ".properties").toString())
            .language("en_US")
            .load();

        assertEquals("User Alice could not be found.", Message.USER_NOT_FOUND.get("Alice"));
        assertEquals("Main Menu", Message.MENU$TITLE.get());
        assertEquals("Welcome Bob!", Message.MENU$SUBTITLE.get("bob"));
        assertEquals(
            List.of("Line 1: Bob", "Line 2: 7 items"),
            Message.WELCOME_BANNER.getLines("bob", 7)
        );
    }
}
