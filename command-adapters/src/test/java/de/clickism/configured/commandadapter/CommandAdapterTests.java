/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.Suggestion;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.codec.CodecException;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.commandadapter.command.GetCommand;
import de.clickism.configured.commandadapter.command.PathCommand;
import de.clickism.configured.commandadapter.command.ReloadCommand;
import de.clickism.configured.commandadapter.command.SetCommand;
//? if >=26.4 && fabric {
import de.clickism.configured.commandadapter.platform.fabric.FabricCommandAdapter;
//?} elif >=26.4 && neoforge {
/*import de.clickism.configured.commandadapter.platform.neoforge.NeoforgeCommandAdapter;
*///?}
//? if >=26.4 && (fabric || neoforge) {
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.ParseBox;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.suggestions.CustomSuggestion;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.PermissionProviderCheck;
//?}
//? if >=26.4 && fabric {
import net.minecraft.SharedConstants;
import net.minecraft.commands.SuggestionBox;
import net.minecraft.server.Bootstrap;
//?}
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class CommandAdapterTests {

    enum Mode {
        EASY, NORMAL, HARD
    }

    static final class TestSource {
        final boolean allowed;
        final List<String> messages = new ArrayList<>();

        TestSource(boolean allowed) {
            this.allowed = allowed;
        }
    }

    static final class TestCommandAdapter extends CommandAdapter<TestSource, TestSource, TestCommandAdapter> {
        private static final CommandPlatform<TestSource, TestSource> PLATFORM = new CommandPlatform<>() {
            @Override
            public @NotNull TestSource getSender(@NotNull TestSource source) {
                return source;
            }

            @Override
            public void sendGetSuccess(@NotNull TestSource sender, @NotNull String optionKey, @NotNull Object value) {
                sender.messages.add("get:" + optionKey + "=" + value);
            }

            @Override
            public void sendSetSuccess(@NotNull TestSource sender, @NotNull String optionKey, @NotNull Object value) {
                sender.messages.add("set:" + optionKey + "=" + value);
            }

            @Override
            public void sendPathSuccess(@NotNull TestSource sender, @NotNull String path) {
                sender.messages.add("path:" + path);
            }

            @Override
            public void sendReloadSuccess(@NotNull TestSource sender) {
                sender.messages.add("reload");
            }
        };

        TestCommandAdapter(@NotNull Config config) {
            super(config, PLATFORM);
        }

        @Override
        protected @NotNull TestCommandAdapter self() {
            return this;
        }
    }

    @Test
    void getAndSetRootAndNestedOptions(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("config.yml");
        Config config = Config.of(file);
        ConfigOption<Boolean> enabled = config.option("enabled", true);
        ConfigOption<Integer> maxPlayers = config.option("max_players", 20);
        ConfigOption<Long> seed = config.option("seed", 100L);
        ConfigOption<Float> speed = config.option("speed", 1.5f);
        ConfigOption<Double> multiplier = config.option("multiplier", 2.25);
        ConfigOption<Byte> level = config.option("level", (byte) 1);
        ConfigOption<Short> limit = config.option("limit", (short) 10);
        ConfigOption<Character> prefix = config.option("prefix", '!');
        ConfigOption<String> motd = config.option("motd", "Hello");
        UUID defaultUuid = UUID.fromString("00000000-0000-0000-0000-000000000001");
        ConfigOption<UUID> owner = config.option("owner", defaultUuid);
        ConfigOption<Mode> mode = config.option("mode", Mode.NORMAL);
        ConfigOption<List<String>> tags = config.listOption("tags", String.class, List.of("a", "b"));
        ConfigOption<Set<Integer>> ids = config.setOption("ids", Integer.class, Set.of(1, 2));
        ConfigOption<Map<String, Integer>> scores = config.mapOption("scores", String.class, Integer.class, Map.of("x", 1));

        var database = config.section("database");
        ConfigOption<Integer> dbPort = database.option("port", 5432);
        ConfigOption<String> dbHost = database.option("host", "localhost");

        config.load();

        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.register(
            new TestCommandAdapter(config)
                .add(new GetCommand<>())
                .add(new SetCommand<>())
                .buildRoot()
        );

        TestSource source = new TestSource(true);

        // Get root and nested options
        dispatcher.execute("config get enabled", source);
        dispatcher.execute("config get database.port", source);
        assertEquals(List.of("get:enabled=true", "get:database.port=5432"), source.messages);

        // Missing option throws CommandSyntaxException
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config get nonexistent", source));

        // Set all scalar types + nested option
        dispatcher.execute("config set enabled false", source);
        dispatcher.execute("config set max_players 50", source);
        dispatcher.execute("config set seed 9999999999", source);
        dispatcher.execute("config set speed 3.25", source);
        dispatcher.execute("config set multiplier 4.5", source);
        dispatcher.execute("config set level 7", source);
        dispatcher.execute("config set limit 300", source);
        dispatcher.execute("config set prefix \"?\"", source);
        dispatcher.execute("config set motd \"Welcome Home\"", source);
        UUID newUuid = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        dispatcher.execute("config set owner " + newUuid, source);
        dispatcher.execute("config set mode hard", source);
        dispatcher.execute("config set database.port 3306", source);
        dispatcher.execute("config set database.host db.example.com", source);

        assertFalse(enabled.get());
        assertEquals(50, maxPlayers.get());
        assertEquals(9999999999L, seed.get());
        assertEquals(3.25f, speed.get());
        assertEquals(4.5, multiplier.get());
        assertEquals((byte) 7, level.get());
        assertEquals((short) 300, limit.get());
        assertEquals('?', prefix.get());
        assertEquals("Welcome Home", motd.get());
        assertEquals(newUuid, owner.get());
        assertEquals(Mode.HARD, mode.get());
        assertEquals(3306, dbPort.get());
        assertEquals("db.example.com", dbHost.get());

        // Collections/maps are not exposed under 'set'
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set tags foo", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set ids 1", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set scores x", source));

        // Verify persistence to disk
        String savedContent = Files.readString(file);
        assertTrue(savedContent.contains("3306"));
        assertTrue(savedContent.contains("db.example.com"));
        assertTrue(savedContent.contains("HARD"));
        assertNotNull(tags.get());
        assertNotNull(ids.get());
        assertNotNull(scores.get());
    }

    @Test
    void validationErrorsThrowCommandSyntaxException(@TempDir Path tempDir) {
        Config config = Config.of(tempDir.resolve("validation.jsonc"));
        config.option("flag", true);
        config.option("count", 10, Codecs.INT.map(
            v -> {
                if (v < 0) throw new CodecException("count must be non-negative");
                return v;
            },
            v -> v
        ));
        config.option("ratio", 1.0);
        config.option("letter", 'a');
        config.option("mode", Mode.EASY);
        config.option("id", UUID.randomUUID());

        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.register(new TestCommandAdapter(config).add(new SetCommand<>()).buildRoot());
        TestSource source = new TestSource(true);

        // Strict boolean parsing rejects arbitrary strings
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set flag maybe", source));
        // Invalid number
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set count abc", source));
        // Custom codec validation error becomes CommandSyntaxException with message
        var codecErr = assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set count -5", source));
        assertTrue(codecErr.getMessage().contains("count must be non-negative"));
        // Non-finite double rejected
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set ratio NaN", source));
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set ratio Infinity", source));
        // Multi-char rejected for Character
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set letter ab", source));
        // Invalid enum constant
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set mode IMPOSSIBLE", source));
        // Invalid UUID
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("config set id not-a-uuid", source));

        // Null CodecException message does not throw NullPointerException
        config.option("null_err", "ok", Codecs.STRING.map(
            v -> { throw new CodecException((String) null); },
            v -> v
        ));
        var nullErrDispatcher = new CommandDispatcher<TestSource>();
        nullErrDispatcher.register(new TestCommandAdapter(config).add(new SetCommand<>()).buildRoot());
        var nullMsgErr = assertThrows(
            CommandSyntaxException.class,
            () -> nullErrDispatcher.execute("config set null_err bad", source)
        );
        assertNotNull(nullMsgErr.getMessage());

        // Root metadata keys are rejected by get as well as set
        config.option("_version", 1);
        var metaDispatcher = new CommandDispatcher<TestSource>();
        metaDispatcher.register(new TestCommandAdapter(config).add(new GetCommand<>()).buildRoot());
        assertThrows(CommandSyntaxException.class, () -> metaDispatcher.execute("config get _version", source));
    }

    @Test
    void pathReloadCallbacksAndRequirements(@TempDir Path tempDir) throws Exception {
        Path file = tempDir.resolve("callbacks.yml");
        Config config = Config.of(file);
        ConfigOption<String> title = config.option("title", "Initial");
        config.load();

        AtomicReference<String> gotKey = new AtomicReference<>();
        AtomicReference<Object> gotValue = new AtomicReference<>();
        AtomicReference<String> setKey = new AtomicReference<>();
        AtomicReference<Object> setValue = new AtomicReference<>();
        AtomicReference<String> reportedPath = new AtomicReference<>();
        AtomicBoolean reloaded = new AtomicBoolean(false);

        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.register(
            new TestCommandAdapter(config)
                .requires(s -> s.allowed)
                .add(new GetCommand<>((sender, key, val) -> {
                    gotKey.set(key);
                    gotValue.set(val);
                }))
                .add(new SetCommand<>((sender, key, val) -> {
                    setKey.set(key);
                    setValue.set(val);
                }))
                .add(new PathCommand<>((sender, path) -> reportedPath.set(path)))
                .add(new ReloadCommand<>(sender -> reloaded.set(true)))
                .buildRoot("mycfg")
        );

        // Unauthorized sender cannot execute
        TestSource denied = new TestSource(false);
        assertThrows(CommandSyntaxException.class, () -> dispatcher.execute("mycfg reload", denied));

        TestSource allowed = new TestSource(true);
        dispatcher.execute("mycfg get title", allowed);
        assertEquals("title", gotKey.get());
        assertEquals("Initial", gotValue.get());

        dispatcher.execute("mycfg set title Updated", allowed);
        assertEquals("title", setKey.get());
        assertEquals("Updated", setValue.get());

        dispatcher.execute("mycfg path", allowed);
        assertEquals(file.toFile().getAbsolutePath(), reportedPath.get());

        // Edit file externally and reload via command
        Files.writeString(file, "title: External\n");
        dispatcher.execute("mycfg reload", allowed);
        assertTrue(reloaded.get());
        assertEquals("External", title.get());

        // PathCommand returns 0 when config has no file
        config.file(null);
        int result = dispatcher.execute("mycfg path", allowed);
        assertEquals(0, result);
    }

    @Test
    void suggestionsFilterOptionsBooleansAndEnums(@TempDir Path tempDir) throws Exception {
        Config config = Config.of(tempDir.resolve("suggest.yml"));
        config.option("enabled", true);
        config.option("mode", Mode.NORMAL);
        var db = config.section("database");
        db.option("host", "localhost");
        db.option("port", 5432);

        CommandDispatcher<TestSource> dispatcher = new CommandDispatcher<>();
        dispatcher.register(
            new TestCommandAdapter(config)
                .add(new GetCommand<>())
                .add(new SetCommand<>())
                .buildRoot()
        );
        TestSource source = new TestSource(true);

        // Option suggestions with prefix
        var optionSuggestions = dispatcher.getCompletionSuggestions(
            dispatcher.parse("config get data", source)
        ).get().getList().stream().map(Suggestion::getText).toList();
        assertEquals(List.of("database.host", "database.port"), optionSuggestions);

        // Boolean suggestions
        var boolSuggestions = dispatcher.getCompletionSuggestions(
            dispatcher.parse("config set enabled ", source)
        ).get().getList().stream().map(Suggestion::getText).toList();
        assertEquals(List.of("false", "true"), boolSuggestions);

        // Enum suggestions with case-insensitive prefix
        var enumSuggestions = dispatcher.getCompletionSuggestions(
            dispatcher.parse("config set mode n", source)
        ).get().getList().stream().map(Suggestion::getText).toList();
        assertEquals(List.of("NORMAL"), enumSuggestions);
    }

    //? if >=26.4 && (fabric || neoforge) {
    @Test
    void minecraft264CommandTreeValidatesWithCommands(@TempDir Path tempDir) {
        Config config = Config.of(tempDir.resolve("mc264.yml"));
        config.option("enabled", true);
        config.option("mode", Mode.NORMAL);
        config.section("database").option("port", 5432);

        //? if fabric {
        var adapter = FabricCommandAdapter.ofConfig(config);
        //?} elif neoforge {
        /*var adapter = NeoforgeCommandAdapter.ofConfig(config);
        *///?}

        var root = adapter
            .requiresPermission(PermissionCheck.AlwaysPass.INSTANCE)
            .add(new GetCommand<>())
            .add(new SetCommand<>())
            .add(new PathCommand<>())
            .add(new ReloadCommand<>())
            .buildRoot();

        var dispatcher = new CommandDispatcher<CommandSourceStack>();
        var rootNode = dispatcher.register(root);
        assertInstanceOf(PermissionProviderCheck.class, rootNode.getRequirement());
        assertDoesNotThrow(() -> ParseBox.fromFullTree(dispatcher));
        validate264Nodes(rootNode);
        //? if fabric {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        assertDoesNotThrow(() -> SuggestionBox.fromFullTree(dispatcher));
        //?}
    }

    private static void validate264Nodes(CommandNode<CommandSourceStack> node) {
        if (node instanceof ArgumentCommandNode<CommandSourceStack, ?> argNode) {
            assertDoesNotThrow(() -> SerializableArgument.castOrThrow(argNode.getType()));
            if (argNode.getCustomSuggestions() != null) {
                assertDoesNotThrow(() -> CustomSuggestion.castOrThrow(argNode.getCustomSuggestions()));
            }
        }
        for (var child : node.getChildren()) {
            validate264Nodes(child);
        }
    }
    //?}
}
