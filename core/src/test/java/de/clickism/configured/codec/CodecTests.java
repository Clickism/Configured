/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.codec;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

public class CodecTests {

    enum Mode {
        FAST,
        BALANCED,
        CUSTOM {
            @Override
            public String toString() {
                return "custom-body";
            }
        }
    }

    @Test
    public void testScalarCodecs() {
        assertEquals("hello", Codecs.STRING.decode("hello"));
        assertEquals("hello", Codecs.STRING.encode("hello"));
        assertThrows(CodecException.class, () -> Codecs.STRING.decode(123));
        assertThrows(CodecException.class, () -> Codecs.STRING.decode(null));

        assertEquals(true, Codecs.BOOLEAN.decode(true));
        assertEquals(false, Codecs.BOOLEAN.encode(false));
        assertThrows(CodecException.class, () -> Codecs.BOOLEAN.decode("true"));

        // Number conversions (e.g., Gson Long -> Integer, SnakeYAML Integer -> Double)
        assertEquals(42, Codecs.INT.decode(42L));
        assertEquals(42L, Codecs.LONG.decode(42));
        assertEquals((short) 7, Codecs.SHORT.decode(7L));
        assertEquals((byte) 3, Codecs.BYTE.decode(3L));
        assertEquals(1.5f, Codecs.FLOAT.decode(1.5d));
        assertEquals(2.5d, Codecs.DOUBLE.decode(2.5f));
        assertThrows(CodecException.class, () -> Codecs.INT.decode("42"));
        assertThrows(CodecException.class, () -> Codecs.DOUBLE.decode(null));

        // Character
        assertEquals('A', Codecs.CHARACTER.decode('A'));
        assertEquals('B', Codecs.CHARACTER.decode("B"));
        assertEquals("Z", Codecs.CHARACTER.encode('Z'));
        assertThrows(CodecException.class, () -> Codecs.CHARACTER.decode("AB"));
        assertThrows(CodecException.class, () -> Codecs.CHARACTER.decode(""));
        assertThrows(CodecException.class, () -> Codecs.CHARACTER.decode(65));
    }

    @Test
    public void testUuidCodec() {
        UUID id = UUID.randomUUID();
        Object encoded = Codecs.UUID.encode(id);
        assertEquals(id.toString(), encoded);
        assertEquals(id, Codecs.UUID.decode(encoded));
        assertThrows(CodecException.class, () -> Codecs.UUID.decode("not-a-uuid"));
        assertThrows(CodecException.class, () -> Codecs.UUID.decode(123));
    }

    @Test
    public void testEnumCodec() {
        Codec<Mode> codec = Codecs.enumOf(Mode.class);
        assertEquals(Mode.FAST, codec.decode("FAST"));
        assertEquals(Mode.BALANCED, codec.decode("balanced"));
        assertEquals(Mode.CUSTOM, codec.decode("CuStOm"));
        assertEquals(Mode.FAST, codec.decode(Mode.FAST));
        assertEquals("FAST", codec.encode(Mode.FAST));
        assertEquals("CUSTOM", codec.encode(Mode.CUSTOM));
        assertThrows(CodecException.class, () -> codec.decode("INVALID"));
        assertThrows(CodecException.class, () -> codec.decode(1));
    }

    @Test
    public void testListAndSetCodecs() {
        Codec<List<Integer>> intList = Codecs.INT.listOf();
        assertEquals(List.of(1, 2, 3), intList.decode(List.of(1L, 2L, 3L)));
        assertEquals(List.of(1, 2, 3), intList.encode(List.of(1, 2, 3)));
        assertThrows(CodecException.class, () -> intList.decode("not-a-list"));
        assertThrows(CodecException.class, () -> intList.decode(List.of(1, "bad", 3)));

        // Set encodes to List (not Java Set) and preserves order on decode
        Codec<Set<Mode>> modeSet = Codecs.enumOf(Mode.class).setOf();
        Set<Mode> decoded = modeSet.decode(List.of("fast", "BALANCED", "fast"));
        assertEquals(List.of(Mode.FAST, Mode.BALANCED), new ArrayList<>(decoded));
        Object encoded = modeSet.encode(decoded);
        assertInstanceOf(List.class, encoded);
        assertEquals(List.of("FAST", "BALANCED"), encoded);
    }

    @Test
    public void testNestedMapCodecs() {
        Codec<Map<String, Map<String, List<Mode>>>> nested =
                Codecs.mapOf(Codecs.STRING, Codecs.mapOf(Codecs.STRING, Codecs.enumOf(Mode.class).listOf()));

        Map<String, Object> raw = Map.of(
                "world", Map.of(
                        "presets", List.of("fast", "custom")
                )
        );

        Map<String, Map<String, List<Mode>>> decoded = nested.decode(raw);
        assertEquals(List.of(Mode.FAST, Mode.CUSTOM), decoded.get("world").get("presets"));

        Object encoded = nested.encode(decoded);
        assertEquals(
                Map.of("world", Map.of("presets", List.of("FAST", "CUSTOM"))),
                encoded
        );

        Map<String, Object> invalidRaw = Map.of("world", Map.of("presets", List.of("nope")));
        assertThrows(CodecException.class, () -> nested.decode(invalidRaw));
    }

    @Test
    public void testLookupAndInference() {
        // Primitive classes and wrappers both resolve properly
        assertSame(Codecs.INT, Codecs.of(int.class));
        assertSame(Codecs.INT, Codecs.of(Integer.class));
        assertSame(Codecs.BOOLEAN, Codecs.of(boolean.class));
        assertSame(Codecs.DOUBLE, Codecs.of(double.class));
        assertSame(Codecs.CHARACTER, Codecs.of(char.class));
        assertSame(Codecs.STRING, Codecs.of(String.class));
        assertSame(Codecs.UUID, Codecs.of(UUID.class));

        // Enum constants with anonymous class bodies infer properly
        Codec<Mode> customInferred = Codecs.inferredFrom(Mode.CUSTOM);
        assertEquals(Mode.FAST, customInferred.decode("fast"));
        assertEquals("CUSTOM", customInferred.encode(Mode.CUSTOM));

        // Collections fail fast with clear error instead of unchecked cast
        assertThrows(IllegalArgumentException.class, () -> Codecs.inferredFrom(List.of("a")));
        assertThrows(IllegalArgumentException.class, () -> Codecs.inferredFrom(Set.of("a")));
        assertThrows(IllegalArgumentException.class, () -> Codecs.inferredFrom(Map.of("a", 1)));
    }

    @Test
    public void testCustomMappedCodec() {
        record Port(int value) {
            Port {
                if (value < 1 || value > 65535) throw new IllegalArgumentException("Out of range");
            }
        }

        Codec<Port> portCodec = Codecs.INT.map(Port::new, Port::value);
        assertEquals(new Port(8080), portCodec.decode(8080L));
        assertEquals(8080, portCodec.encode(new Port(8080)));
        assertThrows(CodecException.class, () -> portCodec.decode(99999));
        assertThrows(CodecException.class, () -> portCodec.decode("8080"));
    }

    @Test
    public void testStringEncodedMapKeys() {
        var intMapCodec = Codecs.mapOf(Integer.class, String.class);
        assertEquals(Map.of(1, "one", 2, "two"), intMapCodec.decode(Map.of("1", "one", "2", "two")));
        assertThrows(CodecException.class, () -> intMapCodec.decode(Map.of("not_int", "x")));

        var boolMapCodec = Codecs.mapOf(Boolean.class, String.class);
        assertEquals(Map.of(true, "yes", false, "no"), boolMapCodec.decode(Map.of("true", "yes", "false", "no")));

        var doubleMapCodec = Codecs.mapOf(Double.class, String.class);
        assertEquals(Map.of(1.5, "half"), doubleMapCodec.decode(Map.of("1.5", "half")));
    }
}
