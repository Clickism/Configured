/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import de.clickism.configured.Config;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class RecordCodecTests {

    enum Mode { FAST, BALANCED, SLOW }

    record EmptyRecord() {}

    record Endpoint(String host, int port, boolean tls) {}

    record ServerConfig(
        String name,
        Endpoint endpoint,
        Mode mode,
        UUID serverId,
        List<String> admins,
        Set<Mode> allowedModes,
        Map<String, Integer> limits,
        Optional<String> motd
    ) {}

    record ValidatedPort(int value) {
        ValidatedPort {
            if (value < 1 || value > 65535) {
                throw new IllegalArgumentException("Port out of range: " + value);
            }
        }
    }

    record TreeNode(String label, List<TreeNode> children) {}

    record NestedNamed(boolean enableMetrics) {}

    record NamedRecord(
        int maxPlayers,
        String httpURL,
        int maxHTTPConnections,
        String player2Name,
        NestedNamed nestedConfig,
        @SerializedName(value = "custom_key", alternates = {"legacyKey", "old_key"})
        String renamedField
    ) {}

    record DuplicateKeyRecord(
        @SerializedName("same") String a,
        @SerializedName("same") String b
    ) {}

    record DuplicateAlternateRecord(
        String a,
        @SerializedName(value = "b", alternates = {"a"}) String b
    ) {}

    record Pair<A, B>(A first, B second) {}

    record InvalidFieldRecord(LocalDate date) {}

    @SuppressWarnings("rawtypes")
    record RawListRecord(List items) {}

    static class RegularClass {
        String name = "x";
    }

    @Test
    public void testRecordEncodeDecodeRoundTrip() {
        var id = UUID.randomUUID();
        var original = new ServerConfig(
            "lobby",
            new Endpoint("play.example.com", 25565, true),
            Mode.BALANCED,
            id,
            List.of("alice", "bob"),
            new LinkedHashSet<>(List.of(Mode.FAST, Mode.SLOW)),
            Map.of("maxChunks", 16, "maxEntities", 100),
            Optional.of("Welcome!")
        );

        Codec<ServerConfig> codec = Codecs.recordOf(ServerConfig.class);
        Object encoded = codec.encode(original);
        assertInstanceOf(Map.class, encoded);

        @SuppressWarnings("unchecked")
        var map = (Map<String, Object>) encoded;
        assertEquals(
            List.of("name", "endpoint", "mode", "serverId", "admins", "allowedModes", "limits", "motd"),
            new ArrayList<>(map.keySet())
        );
        assertEquals("BALANCED", map.get("mode"));
        assertEquals(id.toString(), map.get("serverId"));
        assertEquals(original, codec.decode(map));
    }

    @Test
    public void testRecordOptionalEmptyOmittedAndDecoded() {
        var id = UUID.randomUUID();
        var original = new ServerConfig(
            "lobby",
            new Endpoint("localhost", 8080, false),
            Mode.FAST,
            id,
            List.of(),
            Set.of(),
            Map.of(),
            Optional.empty()
        );

        var codec = Codecs.recordOf(ServerConfig.class);
        @SuppressWarnings("unchecked")
        var encoded = (Map<String, Object>) codec.encode(original);
        assertFalse(encoded.containsKey("motd"), "Empty Optional should be omitted on encode");

        // Missing key decodes to Optional.empty()
        assertEquals(original, codec.decode(encoded));

        // Explicit null also decodes to Optional.empty()
        var withNull = new LinkedHashMap<>(encoded);
        withNull.put("motd", null);
        assertEquals(original, codec.decode(withNull));
    }

    @Test
    public void testRecordValidationAndErrors() {
        var endpointCodec = Codecs.recordOf(Endpoint.class);

        assertThrows(CodecException.class, () -> endpointCodec.decode("not-a-map"));

        var missingPort = Map.of("host", "localhost", "tls", true);
        var ex = assertThrows(CodecException.class, () -> endpointCodec.decode(missingPort));
        assertTrue(ex.getMessage().contains("port"), ex.getMessage());

        var nullHost = new LinkedHashMap<String, Object>();
        nullHost.put("host", null);
        nullHost.put("port", 80);
        nullHost.put("tls", false);
        assertThrows(CodecException.class, () -> endpointCodec.decode(nullHost));

        assertThrows(CodecException.class, () -> endpointCodec.encode(new Endpoint(null, 80, false)));

        var badPort = Map.of("host", "localhost", "port", "not-a-number", "tls", false);
        var badEx = assertThrows(CodecException.class, () -> endpointCodec.decode(badPort));
        assertTrue(badEx.getMessage().contains("port"), badEx.getMessage());

        var portCodec = Codecs.recordOf(ValidatedPort.class);
        assertEquals(new ValidatedPort(443), portCodec.decode(Map.of("value", 443L)));
        var rangeEx = assertThrows(CodecException.class, () -> portCodec.decode(Map.of("value", 70000)));
        assertTrue(rangeEx.getMessage().contains("Port out of range"), rangeEx.getMessage());

        var emptyCodec = Codecs.recordOf(EmptyRecord.class);
        assertEquals(Map.of(), emptyCodec.encode(new EmptyRecord()));
        assertEquals(new EmptyRecord(), emptyCodec.decode(Map.of()));
    }

    @Test
    public void testRecursiveRecord() {
        var treeCodec = Codecs.of(TreeNode.class);
        var tree = new TreeNode("root", List.of(
            new TreeNode("left", List.of()),
            new TreeNode("right", List.of(new TreeNode("leaf", List.of())))
        ));
        assertEquals(tree, treeCodec.decode(treeCodec.encode(tree)));
    }

    @Test
    public void testFieldNamingAndSerializedName() {
        assertEquals("max_players", FieldNaming.SNAKE_CASE.translate("maxPlayers"));
        assertEquals("http_url", FieldNaming.SNAKE_CASE.translate("httpURL"));
        assertEquals("max_http_connections", FieldNaming.SNAKE_CASE.translate("maxHTTPConnections"));
        assertEquals("player2_name", FieldNaming.SNAKE_CASE.translate("player2Name"));
        assertEquals("already_snake", FieldNaming.SNAKE_CASE.translate("already_snake"));
        assertEquals("max-players", FieldNaming.KEBAB_CASE.translate("maxPlayers"));
        assertEquals("max-http-connections", FieldNaming.KEBAB_CASE.translate("maxHTTPConnections"));

        // Propagates naming to nested records and honors @SerializedName overrides
        var snakeCodec = Codecs.recordOf(NamedRecord.class, FieldNaming.SNAKE_CASE);
        var rec = new NamedRecord(50, "https://example.com", 10, "steve", new NestedNamed(true), "val");
        @SuppressWarnings("unchecked")
        var encoded = (Map<String, Object>) snakeCodec.encode(rec);
        assertEquals(
            List.of("max_players", "http_url", "max_http_connections", "player2_name", "nested_config", "custom_key"),
            new ArrayList<>(encoded.keySet())
        );
        @SuppressWarnings("unchecked")
        var nestedMap = (Map<String, Object>) encoded.get("nested_config");
        assertEquals(true, nestedMap.get("enable_metrics"));
        assertEquals(rec, snakeCodec.decode(encoded));

        // Decode using alternate key from @SerializedName
        var legacyMap = new LinkedHashMap<>(encoded);
        legacyMap.remove("custom_key");
        legacyMap.put("legacyKey", "val");
        assertEquals(rec, snakeCodec.decode(legacyMap));

        // Custom lambda FieldNaming
        var upperCodec = Codecs.recordOf(Endpoint.class, name -> name.toUpperCase(Locale.ROOT));
        @SuppressWarnings("unchecked")
        var upperMap = (Map<String, Object>) upperCodec.encode(new Endpoint("h", 80, true));
        assertEquals(Set.of("HOST", "PORT", "TLS"), upperMap.keySet());
        assertEquals(new Endpoint("h", 80, true), upperCodec.decode(upperMap));
    }

    @Test
    public void testAutoInferenceAndRejectionCases() {
        var endpoint = new Endpoint("localhost", 8080, true);
        var inferred = Codecs.inferredFrom(endpoint);
        assertEquals(endpoint, inferred.decode(inferred.encode(endpoint)));

        assertThrows(IllegalArgumentException.class, () -> Codecs.of(RegularClass.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.of(LocalDate.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.of(Optional.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.of(String[].class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.of(Record.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(Record.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(InvalidFieldRecord.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(RawListRecord.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(Pair.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(DuplicateKeyRecord.class));
        assertThrows(IllegalArgumentException.class, () -> Codecs.recordOf(DuplicateAlternateRecord.class));
    }

    @Test
    public void testConfigAndPropertiesRoundTrip(@TempDir Path tempDir) {
        var file = tempDir.resolve("app.properties");
        var config = Config.of(file);
        var endpointOpt = config.option("endpoint", new Endpoint("localhost", 8080, false));

        config.load();
        endpointOpt.set(new Endpoint("api.example.com", 443, true));
        config.save();

        var reloaded = Config.of(file);
        var reloadedEndpoint = reloaded.option("endpoint", new Endpoint("fallback", 1, false));
        reloaded.load();

        assertEquals(new Endpoint("api.example.com", 443, true), reloadedEndpoint.get());
        assertEquals(new Endpoint("api.example.com", 443, true), reloaded.get("endpoint", Endpoint.class));
    }
}
