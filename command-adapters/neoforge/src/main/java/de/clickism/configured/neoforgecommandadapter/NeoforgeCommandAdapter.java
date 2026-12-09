/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.neoforgecommandadapter;

import de.clickism.configured.Config;
import de.clickism.configured.commandadapter.CommandAdapter;
import de.clickism.configured.commandadapter.CommandPlatform;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * NeoForge Brigadier command adapter for managing a {@link Config}.
 */
public class NeoforgeCommandAdapter extends CommandAdapter<CommandSourceStack, CommandSourceStack, NeoforgeCommandAdapter> {

    private static final CommandPlatform<CommandSourceStack, CommandSourceStack> PLATFORM = new CommandPlatform<>() {
        @Override
        public @NotNull CommandSourceStack getSender(@NotNull CommandSourceStack source) {
            return source;
        }

        @Override
        public void sendGetSuccess(@NotNull CommandSourceStack sender, @NotNull String optionKey, @NotNull Object value) {
            success(sender, "§l\"" + optionKey + "\"§a has value: §l" + value);
        }

        @Override
        public void sendSetSuccess(@NotNull CommandSourceStack sender, @NotNull String optionKey, @NotNull Object value) {
            success(sender, "§l\"" + optionKey + "\"§a set to: §l" + value);
        }

        @Override
        public void sendPathSuccess(@NotNull CommandSourceStack sender, @NotNull String path) {
            success(sender, "Config file is located at: §f" + path);
        }

        @Override
        public void sendReloadSuccess(@NotNull CommandSourceStack sender) {
            success(sender, "Config reloaded.");
        }

        private void success(CommandSourceStack sender, String message) {
            sender.sendSuccess(() -> Component.literal("§a[Configured] " + message), false);
        }
    };

    /**
     * Creates a new NeoforgeCommandAdapter.
     *
     * @param config the configuration instance
     */
    protected NeoforgeCommandAdapter(@NotNull Config config) {
        super(config, PLATFORM);
    }

    /**
     * Creates a new NeoforgeCommandAdapter for the given configuration.
     *
     * @param config the configuration instance
     * @return a new NeoforgeCommandAdapter
     */
    public static @NotNull NeoforgeCommandAdapter ofConfig(@NotNull Config config) {
        return new NeoforgeCommandAdapter(config);
    }

    @Override
    protected @NotNull NeoforgeCommandAdapter self() {
        return this;
    }
}
