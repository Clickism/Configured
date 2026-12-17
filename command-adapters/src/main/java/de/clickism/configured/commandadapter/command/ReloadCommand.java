/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.command;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import de.clickism.configured.Config;
import de.clickism.configured.commandadapter.CommandPlatform;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Subcommand to reload the configuration file from disk.
 *
 * @param onReload optional callback invoked instead of the default success message
 * @param <C>      the platform command sender type
 */
public record ReloadCommand<C>(@Nullable OnReload<C> onReload) implements SubCommand<C> {

    /**
     * Creates a {@code reload} subcommand using the platform's default success message.
     */
    public ReloadCommand() {
        this(null);
    }

    @Override
    public <S> @NotNull LiteralArgumentBuilder<S> build(
        @NotNull Config config,
        @NotNull CommandPlatform<S, C> platform
    ) {
        return LiteralArgumentBuilder.<S>literal("reload")
            .executes(ctx -> {
                C sender = platform.getSender(ctx.getSource());
                config.load();
                if (onReload != null) {
                    onReload.onReload(sender);
                } else {
                    platform.sendReloadSuccess(sender);
                }
                return Command.SINGLE_SUCCESS;
            });
    }

    /**
     * Callback interface invoked when the reload command is executed.
     *
     * @param <C> the platform command sender type
     */
    @FunctionalInterface
    public interface OnReload<C> {
        /**
         * Called when the reload command is executed.
         *
         * @param sender the command sender
         */
        void onReload(@NotNull C sender);
    }
}
