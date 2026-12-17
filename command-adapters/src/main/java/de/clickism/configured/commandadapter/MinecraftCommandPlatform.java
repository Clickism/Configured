/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */
//? if fabric|| neoforge {
package de.clickism.configured.commandadapter;

//? if >=26.4 {
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.argument.ConfigOptionArgument;
import de.clickism.configured.commandadapter.argument.ValueArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionProviders;
//?}
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Shared {@link CommandPlatform} implementation for vanilla Minecraft {@link CommandSourceStack}
 * platforms (Fabric and NeoForge).
 */
public final class MinecraftCommandPlatform implements CommandPlatform<CommandSourceStack, CommandSourceStack> {

    /**
     * Singleton instance of {@link MinecraftCommandPlatform}.
     */
    public static final MinecraftCommandPlatform INSTANCE = new MinecraftCommandPlatform();

    private MinecraftCommandPlatform() {
    }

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

    //? if >=26.4 {
    @Override
    public @NotNull RequiredArgumentBuilder<CommandSourceStack, ?> optionArgument(
        @NotNull String name,
        @NotNull Config config
    ) {
        return RequiredArgumentBuilder.<CommandSourceStack, String>argument(name, StringArgument.string())
            .suggests(SuggestionProviders.serverOnly(
                (server, ctx, builder) -> ConfigOptionArgument.listSuggestions(config, builder)
            ));
    }

    @Override
    public @NotNull ConfigOption<?> resolveOption(
        @NotNull CommandContext<CommandSourceStack> ctx,
        @NotNull String name,
        @NotNull Config config
    ) throws CommandSyntaxException {
        return ConfigOptionArgument.parse(config, StringArgument.getString(ctx, name));
    }

    @Override
    public <T> @NotNull RequiredArgumentBuilder<CommandSourceStack, ?> valueArgument(
        @NotNull String name,
        @NotNull ConfigOption<T> option
    ) {
        return RequiredArgumentBuilder.<CommandSourceStack, String>argument(name, StringArgument.string())
            .suggests(SuggestionProviders.serverOnly(
                (server, ctx, builder) -> ValueArgument.listSuggestions(option, ctx, builder)
            ));
    }

    @Override
    public <T> @NotNull T resolveValue(
        @NotNull CommandContext<CommandSourceStack> ctx,
        @NotNull String name,
        @NotNull ConfigOption<T> option
    ) throws CommandSyntaxException {
        return ValueArgument.parse(StringArgument.getString(ctx, name), option);
    }
    //?}

    private void success(CommandSourceStack sender, String message) {
        sender.sendSuccess(() -> Component.literal("§a[Configured] " + message), false);
    }
}

//?}
