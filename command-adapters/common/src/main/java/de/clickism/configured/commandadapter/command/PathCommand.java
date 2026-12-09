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
 * Subcommand to display the file path of the configuration file.
 *
 * @param onPath optional callback invoked instead of the default success message
 * @param <C>    the platform command sender type
 */
public record PathCommand<C>(@Nullable OnPath<C> onPath) implements SubCommand<C> {

    /**
     * Creates a {@code path} subcommand using the platform's default success message.
     */
    public PathCommand() {
        this(null);
    }

    @Override
    public <S> @NotNull LiteralArgumentBuilder<S> build(
        @NotNull Config config,
        @NotNull CommandPlatform<S, C> platform
    ) {
        return LiteralArgumentBuilder.<S>literal("path")
            .executes(ctx -> {
                var file = config.file();
                if (file == null) {
                    return 0;
                }
                C sender = platform.getSender(ctx.getSource());
                String path = file.getAbsolutePath();
                if (onPath != null) {
                    onPath.onPath(sender, path);
                } else {
                    platform.sendPathSuccess(sender, path);
                }
                return Command.SINGLE_SUCCESS;
            });
    }

    /**
     * Callback interface invoked when the path command is executed.
     *
     * @param <C> the platform command sender type
     */
    @FunctionalInterface
    public interface OnPath<C> {
        /**
         * Called when the path command is executed.
         *
         * @param sender the command sender
         * @param path   the absolute path of the configuration file
         */
        void onPath(@NotNull C sender, @NotNull String path);
    }
}
