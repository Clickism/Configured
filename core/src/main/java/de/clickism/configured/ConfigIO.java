/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.event.ConfigEventType;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;
import java.util.logging.Level;

/**
 * Internal helper handling {@link Config} loading, saving, and raw tree utilities.
 */
final class ConfigIO {
    private ConfigIO() {}

    /**
     * Loads the config from its configured resource (if any) or from the local file,
     * applying the given load policies and firing load/change events.
     */
    static void load(@NotNull Config config, @NotNull Set<LoadPolicy> policies) {
        var file = config.file();
        if (file == null) {
            Configured.LOGGER.severe("No file specified for config!");
            return;
        }
        try {
            var source = config.resourceSource();
            if (source != null && ResourceDeployer.loadWithResource(config, source, policies)) {
                return;
            }
            loadLocal(config, file, policies);
        } catch (Exception e) {
            Configured.LOGGER.log(Level.SEVERE, "Failed to load config file: " + file.getAbsolutePath(), e);
        }
    }

    /**
     * Loads a local config file without resource deployment. Creates the file if missing
     * (unless {@link LoadPolicy#IGNORE_MISSING_FILE}) and re-saves on version mismatch
     * (unless {@link LoadPolicy#IGNORE_VERSION_MISMATCH}).
     */
    private static void loadLocal(Config config, File file, Set<LoadPolicy> policies) throws Exception {
        if (!file.exists()) {
            if (!policies.contains(LoadPolicy.IGNORE_MISSING_FILE)) {
                save(config, config.defaultSavePolicies());
                if (file.exists()) {
                    applyLoadedData(config, config.format().read(file));
                }
            }
            fireLoadEvents(config);
            return;
        }
        var rawData = config.format().read(file);
        applyLoadedData(config, rawData);
        if (config.versioning().isLocalMismatch(config.rawSavedVersion())
            && !policies.contains(LoadPolicy.IGNORE_VERSION_MISMATCH)) {
            Configured.LOGGER.info("Config file \"" + file.getPath() + "\" has a different version. Saving current version.");
            save(config, config.defaultSavePolicies());
            applyLoadedData(config, config.format().read(file));
        }
        fireLoadEvents(config);
    }

    /**
     * Writes the config to disk using the effective save policies and fires {@link ConfigEventType#SAVE}
     * for all written options.
     */
    static void save(@NotNull Config config, @NotNull Set<SavePolicy> policies) {
        var file = config.file();
        if (file == null) {
            Configured.LOGGER.severe("No file specified for config!");
            return;
        }
        try {
            ensureParentDirs(file);
            if (!file.exists()) {
                Configured.LOGGER.info("Config file '" + file.getPath() + "' doesn't exist, creating it");
            }

            var savedOptions = new ArrayList<ConfigOption<?>>();
            var root = buildRootWriteNode(config, policies, savedOptions);
            config.format().write(file, root);

            config.versioning().manualVersion().ifPresent(version -> {
                config.setSavedVersion(version);
                config.setSavedSourceHash(null);
            });

            var bus = config.sectionEventBus();
            for (var option : savedOptions) {
                bus.trigger(option, option.get(), ConfigEventType.SAVE);
            }
        } catch (Exception e) {
            Configured.LOGGER.log(Level.SEVERE, "Failed to save config file: " + file.getAbsolutePath(), e);
        }
    }

    /**
     * Builds the root {@link WriteNode.Section}, delegating version/source-hash metadata stamping
     * to the config's {@link Versioning} strategy before appending section entries.
     */
    private static WriteNode.Section buildRootWriteNode(
        Config config,
        Set<SavePolicy> policies,
        List<ConfigOption<?>> savedOptionsOut
    ) {
        var entries = new LinkedHashMap<String, WriteNode>();
        config.versioning().writeLocalMetadata(
            entries,
            config.rawSavedVersion(),
            config.rawSavedSourceHash(),
            policies
        );
        var sectionNode = config.toWriteNode(policies, savedOptionsOut);
        entries.putAll(sectionNode.entries());
        return new WriteNode.Section(entries, sectionNode.comments());
    }

    /**
     * Updates the config's tracked metadata ({@code savedVersion}, {@code savedSourceHash})
     * and populates all sections and options from the raw map.
     */
    static void applyLoadedData(Config config, Map<String, Object> rawData) {
        config.setSavedVersion(Versioning.extractVersion(rawData));
        config.setSavedSourceHash(Versioning.extractSourceHash(rawData));
        config.loadFrom(rawData, config.keyGenerator());
    }

    /**
     * Fires {@link ConfigEventType#LOAD} and {@link ConfigEventType#CHANGE} for every registered option.
     */
    static void fireLoadEvents(Config config) {
        var bus = config.sectionEventBus();
        for (var option : config.collectRegisteredOptions()) {
            bus.trigger(option, option.get(), ConfigEventType.LOAD, ConfigEventType.CHANGE);
        }
    }

    /**
     * Creates parent directories for {@code file} if they do not already exist.
     */
    static void ensureParentDirs(File file) throws IOException {
        var parent = file.toPath().toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
    }

    /**
     * Recursively converts a raw map into an insertion-ordered {@code Map<String, Object>}
     * with string keys (including maps nested inside lists) so lookups and codecs see consistent types.
     */
    static Map<String, Object> normalizeMap(@Nullable Map<?, ?> raw) {
        if (raw == null || raw.isEmpty()) {
            return new LinkedHashMap<>();
        }
        var result = new LinkedHashMap<String, Object>(raw.size());
        for (var entry : raw.entrySet()) {
            var key = String.valueOf(entry.getKey());
            result.put(key, normalizeValue(entry.getValue()));
        }
        return result;
    }

    private static @Nullable Object normalizeValue(@Nullable Object value) {
        if (value instanceof Map<?, ?> nested) {
            return normalizeMap(nested);
        }
        if (value instanceof List<?> list) {
            var normalized = new ArrayList<>(list.size());
            for (var item : list) {
                normalized.add(normalizeValue(item));
            }
            return normalized;
        }
        return value;
    }

    /**
     * Recursively converts an unregistered raw value (scalar, list, or nested map) into a
     * comment-less {@link WriteNode}, returning null for null values.
     */
    static @Nullable WriteNode rawToWriteNode(@Nullable Object raw) {
        if (raw == null) return null;
        if (raw instanceof Map<?, ?> map) {
            var childEntries = new LinkedHashMap<String, WriteNode>();
            for (var entry : map.entrySet()) {
                var childNode = rawToWriteNode(entry.getValue());
                if (childNode != null) {
                    childEntries.put(String.valueOf(entry.getKey()), childNode);
                }
            }
            return WriteNode.Section.of(childEntries);
        }
        return WriteNode.Value.of(raw);
    }
}
