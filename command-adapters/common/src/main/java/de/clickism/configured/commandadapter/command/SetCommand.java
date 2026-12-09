/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.Versioning;
import de.clickism.configured.commandadapter.CommandPlatform;
import de.clickism.configured.commandadapter.argument.ValueArgument;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Subcommand to update and save the value of a registered configuration option.
 *
 * @param onSet optional callback invoked instead of the default success message
 * @param <C>   the platform command sender type
 */
public record SetCommand<C>(@Nullable OnSet<C> onSet) implements SubCommand<C> {

    /**
     * Creates a {@code set} subcommand using the platform's default success message.
     */
    public SetCommand() {
        this(null);
    }

    @Override
    public <S> @NotNull LiteralArgumentBuilder<S> build(
        @NotNull Config config,
        @NotNull CommandPlatform<S, C> platform
    ) {
        var set = LiteralArgumentBuilder.<S>literal("set");
        for (ConfigOption<?> option : config.registeredOptions()) {
            if (!ValueArgument.hasSupportedType(option)) continue;
            if (Versioning.isMetadataKey(option.fullKey())) continue;
            set.then(optionLiteral(config, platform, option));
        }
        return set;
    }

    private <S, T> LiteralArgumentBuilder<S> optionLiteral(
        Config config,
        CommandPlatform<S, C> platform,
        ConfigOption<T> option
    ) {
        return LiteralArgumentBuilder.<S>literal(option.fullKey())
            .then(platform.valueArgument("value", option)
                .executes(ctx -> execute(config, platform, ctx, option)));
    }

    private <S, T> int execute(
        Config config,
        CommandPlatform<S, C> platform,
        CommandContext<S> ctx,
        ConfigOption<T> option
    ) throws CommandSyntaxException {
        C sender = platform.getSender(ctx.getSource());
        T value = platform.resolveValue(ctx, "value", option);
        option.set(value);
        config.save();
        if (onSet != null) {
            onSet.onSet(sender, option.fullKey(), value);
        } else {
            platform.sendSetSuccess(sender, option.fullKey(), value);
        }
        return Command.SINGLE_SUCCESS;
    }

    /**
     * Callback interface invoked when a configuration option is updated.
     *
     * @param <C> the platform command sender type
     */
    @FunctionalInterface
    public interface OnSet<C> {
        /**
         * Called when a configuration option is set.
         *
         * @param sender    the command sender
         * @param optionKey the full key of the configuration option
         * @param value     the new value
         */
        void onSet(@NotNull C sender, @NotNull String optionKey, @NotNull Object value);
    }
}
