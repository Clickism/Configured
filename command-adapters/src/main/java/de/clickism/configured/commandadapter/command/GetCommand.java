/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.ConfigOption;
import de.clickism.configured.commandadapter.CommandPlatform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Subcommand to retrieve the current value of a registered configuration option.
 *
 * @param onGet optional callback invoked instead of the default success message
 * @param <C>   the platform command sender type
 */
public record GetCommand<C>(@Nullable OnGet<C> onGet) implements SubCommand<C> {

    /**
     * Creates a {@code get} subcommand using the platform's default success message.
     */
    public GetCommand() {
        this(null);
    }

    @Override
    public <S> @NotNull LiteralArgumentBuilder<S> build(
        @NotNull Config config,
        @NotNull CommandPlatform<S, C> platform
    ) {
        return LiteralArgumentBuilder.<S>literal("get")
            .then(platform.optionArgument("option", config)
                .executes(ctx -> {
                    C sender = platform.getSender(ctx.getSource());
                    ConfigOption<?> option = platform.resolveOption(ctx, "option", config);
                    Object value = option.get();
                    if (onGet != null) {
                        onGet.onGet(sender, option.fullKey(), value);
                    } else {
                        platform.sendGetSuccess(sender, option.fullKey(), value);
                    }
                    return Command.SINGLE_SUCCESS;
                }));
    }

    /**
     * Callback interface invoked when a configuration option is retrieved.
     *
     * @param <C> the platform command sender type
     */
    @FunctionalInterface
    public interface OnGet<C> {
        /**
         * Called when a configuration option is retrieved.
         *
         * @param sender    the command sender
         * @param optionKey the full key of the configuration option
         * @param value     the retrieved value
         */
        void onGet(@NotNull C sender, @NotNull String optionKey, @NotNull Object value);
    }
}
