/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.platform.paper;

import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.CommandAdapter;
import de.clickism.configured.commandadapter.CommandPlatform;
import de.clickism.configured.commandadapter.platform.paper.argument.ConfigOptionArgumentType;
import de.clickism.configured.commandadapter.platform.paper.argument.ValueArgumentType;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.CommandSender;
import org.jetbrains.annotations.NotNull;

/**
 * PaperMC Brigadier command adapter for managing a {@link Config}.
 */
@SuppressWarnings("UnstableApiUsage")
public class PaperCommandAdapter extends CommandAdapter<CommandSourceStack, CommandSender, PaperCommandAdapter> {

    private static final CommandPlatform<CommandSourceStack, CommandSender> PLATFORM = new CommandPlatform<>() {
        @Override
        public @NotNull CommandSender getSender(@NotNull CommandSourceStack source) {
            return source.getSender();
        }

        @Override
        public void sendGetSuccess(@NotNull CommandSender sender, @NotNull String optionKey, @NotNull Object value) {
            success(sender, "<bold>" + escape(optionKey) + "</bold> has value: " + escape(value));
        }

        @Override
        public void sendSetSuccess(@NotNull CommandSender sender, @NotNull String optionKey, @NotNull Object value) {
            success(sender, "<bold>" + escape(optionKey) + "</bold> set to: " + escape(value));
        }

        @Override
        public void sendPathSuccess(@NotNull CommandSender sender, @NotNull String path) {
            success(sender, "Config file is located at: <bold>" + escape(path) + "</bold>");
        }

        @Override
        public void sendReloadSuccess(@NotNull CommandSender sender) {
            success(sender, "Config reloaded.");
        }

        @Override
        public @NotNull RequiredArgumentBuilder<CommandSourceStack, ?> optionArgument(
            @NotNull String name,
            @NotNull Config config
        ) {
            return Commands.argument(name, new ConfigOptionArgumentType(config));
        }

        @Override
        public @NotNull ConfigOption<?> resolveOption(
            @NotNull CommandContext<CommandSourceStack> ctx,
            @NotNull String name,
            @NotNull Config config
        ) {
            return ctx.getArgument(name, ConfigOption.class);
        }

        @Override
        public <T> @NotNull RequiredArgumentBuilder<CommandSourceStack, ?> valueArgument(
            @NotNull String name,
            @NotNull ConfigOption<T> option
        ) {
            return Commands.argument(name, new ValueArgumentType<>(option));
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> @NotNull T resolveValue(
            @NotNull CommandContext<CommandSourceStack> ctx,
            @NotNull String name,
            @NotNull ConfigOption<T> option
        ) {
            return (T) ctx.getArgument(name, Object.class);
        }

        private String escape(Object value) {
            return MiniMessage.miniMessage().escapeTags(String.valueOf(value));
        }

        private void success(CommandSender sender, String message) {
            sender.sendRichMessage("<green>[Configured] " + message + "</green>");
        }
    };

    /**
     * Creates a new PaperCommandAdapter.
     *
     * @param config the configuration instance
     */
    protected PaperCommandAdapter(@NotNull Config config) {
        super(config, PLATFORM);
    }

    /**
     * Creates a new PaperCommandAdapter for the given configuration.
     *
     * @param config the configuration instance
     * @return a new PaperCommandAdapter
     */
    public static @NotNull PaperCommandAdapter ofConfig(@NotNull Config config) {
        return new PaperCommandAdapter(config);
    }

    @Override
    protected @NotNull PaperCommandAdapter self() {
        return this;
    }
}
