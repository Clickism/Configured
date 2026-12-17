/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.codec.Codecs;
import de.clickism.configured.event.ConfigEventBus;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigOptionTests {

    enum Mode { FAST, SLOW }

    @Test
    public void testConfigPathBehavior() {
        assertTrue(ConfigPath.ROOT.isRoot());
        assertNull(ConfigPath.ROOT.key());
        assertNull(ConfigPath.ROOT.fullKey());

        var db = ConfigPath.ROOT.child("database");
        var port = db.child("port");
        assertFalse(port.isRoot());
        assertEquals("port", port.key());
        assertEquals("database.port", port.fullKey());
        assertEquals(ConfigPath.of("database").child("port"), port);

        assertThrows(IllegalArgumentException.class, () ->
            new ConfigOption<>(ConfigPath.ROOT, 1, Codecs.INT, null)
        );
    }

    @Test
    public void testGetSetResetAndEvents() {
        var bus = new ConfigEventBus();
        var events = new ArrayList<String>();

        var port = new ConfigOption<>(ConfigPath.of("database").child("port"), 3306, Codecs.INT, bus)
            .onChange(v -> events.add("change:" + v))
            .onReset(v -> events.add("reset:" + v));

        assertEquals("port", port.key());
        assertEquals("database.port", port.fullKey());
        assertEquals("database.port", port.toString());
        assertEquals(3306, port.get());
        assertNull(port.getOrNull());

        port.set(5432);
        assertEquals(5432, port.get());
        assertEquals(5432, port.getOrNull());

        // set(null) reverts to default and triggers CHANGE with default value (never null)
        port.set(null);
        assertEquals(3306, port.get());
        assertNull(port.getOrNull());

        port.set(5432);
        port.reset();
        assertEquals(3306, port.get());
        assertNull(port.getOrNull());

        assertEquals(List.of("change:5432", "change:3306", "change:5432", "reset:3306", "change:3306"), events);
    }

    @Test
    public void testLoadFromValidInvalidNullAndReload() {
        var retries = new ConfigOption<>("retries", 3);

        // Valid load (Long from Gson -> Integer via Codec)
        assertEquals("retries", retries.loadFrom(Map.of("retries", 7L), KeyGenerator.identity()));
        assertEquals(7, retries.get());
        assertEquals(7, retries.getOrNull());

        // Invalid type falls back to default (never crashes on get())
        assertEquals("retries", retries.loadFrom(Map.of("retries", "not-a-number"), KeyGenerator.identity()));
        assertEquals(3, retries.get());
        assertNull(retries.getOrNull());

        // Explicit null value in file falls back to default (no NPE!)
        var withNull = new HashMap<String, Object>();
        withNull.put("retries", null);
        assertEquals("retries", retries.loadFrom(withNull, KeyGenerator.identity()));
        assertEquals(3, retries.get());
        assertNull(retries.getOrNull());

        // Reloading with key removed reverts back to default
        retries.set(9);
        assertNull(retries.loadFrom(Map.of(), KeyGenerator.identity()));
        assertEquals(3, retries.get());
        assertNull(retries.getOrNull());
    }

    @Test
    public void testAlternativeKeysAndKeyGenerator() {
        var hyphenFallback = KeyGenerator.withAlternative(k -> k.replace('_', '-'));
        var maxPlayers = new ConfigOption<>("max_players", 20)
            .alternativeKey("player_limit");

        // Loads from explicit alternative key
        assertEquals("player_limit", maxPlayers.loadFrom(Map.of("player_limit", 50), hyphenFallback));
        assertEquals(50, maxPlayers.get());

        // Loads from KeyGenerator alternative key
        assertEquals("max-players", maxPlayers.loadFrom(Map.of("max-players", 100), hyphenFallback));
        assertEquals(100, maxPlayers.get());

        // Primary key takes precedence over alternatives
        assertEquals("max_players", maxPlayers.loadFrom(
            Map.of("max_players", 10, "player_limit", 50),
            hyphenFallback
        ));
        assertEquals(10, maxPlayers.get());
    }

    @Test
    public void testToWriteNodeAndHiddenPolicy() {
        var modes = new ConfigOption<>(
            ConfigPath.of("modes"),
            Set.of(Mode.FAST),
            Codecs.enumOf(Mode.class).setOf(),
            null
        )
            .header("Mode header")
            .description("Enabled modes")
            .appendDefault()
            .footer("Mode footer")
            .hidden(true);

        // Hidden option with default value is skipped unless SAVE_HIDDEN
        assertFalse(modes.shouldSave(Set.of()));
        assertTrue(modes.shouldSave(Set.of(SavePolicy.SAVE_HIDDEN)));

        // Hidden option with non-default value IS saved
        modes.set(Set.of(Mode.SLOW));
        assertTrue(modes.shouldSave(Set.of()));

        var node = modes.toWriteNode();
        assertEquals(List.of("SLOW"), node.encodedValue());
        assertEquals("Mode header", node.comments().header());
        assertEquals("Enabled modes\nDefault: [FAST]", node.comments().description());
        assertEquals("Mode footer", node.comments().footer());
    }

    @Test
    public void testEqualityUsesConfigPath() {
        var a = new ConfigOption<>(ConfigPath.of("section_a").child("enabled"), true, Codecs.BOOLEAN, null);
        var b = new ConfigOption<>(ConfigPath.of("section_b").child("enabled"), true, Codecs.BOOLEAN, null);
        var aDup = new ConfigOption<>(ConfigPath.of("section_a").child("enabled"), false, Codecs.BOOLEAN, null);

        assertNotEquals(a, b);
        assertEquals(a, aDup);
        assertEquals(a.hashCode(), aDup.hashCode());
    }
}
