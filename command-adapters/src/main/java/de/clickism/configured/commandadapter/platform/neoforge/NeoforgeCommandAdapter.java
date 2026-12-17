/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.commandadapter.platform.neoforge;

import de.clickism.configured.Config;
import de.clickism.configured.commandadapter.CommandAdapter;
import de.clickism.configured.commandadapter.MinecraftCommandPlatform;
import net.minecraft.commands.CommandSourceStack;
//? if >=26.4 {
import net.minecraft.commands.Commands;
import net.minecraft.server.permissions.PermissionCheck;
import org.jetbrains.annotations.Nullable;
//?}
import org.jetbrains.annotations.NotNull;

/**
 * NeoForge Brigadier command adapter for managing a {@link Config}.
 */
public class NeoforgeCommandAdapter extends CommandAdapter<CommandSourceStack, CommandSourceStack, NeoforgeCommandAdapter> {

    /**
     * Creates a new NeoforgeCommandAdapter.
     *
     * @param config the configuration instance
     */
    protected NeoforgeCommandAdapter(@NotNull Config config) {
        super(config, MinecraftCommandPlatform.INSTANCE);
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

    //? if >=26.4 {
    /**
     * Sets a Minecraft permission check requirement for the root command.
     *
     * @param permission the permission check, or null for no requirement
     * @return this adapter
     */
    public @NotNull NeoforgeCommandAdapter requiresPermission(@Nullable PermissionCheck permission) {
        return requires(permission == null ? null : Commands.hasPermission(permission));
    }
    //?}

    @Override
    protected @NotNull NeoforgeCommandAdapter self() {
        return this;
    }
}
