/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.format.CommentMeta;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.*;

/**
 * Internal helper handling classpath resource deployment, update checks via {@link Versioning},
 * and deep merging for {@link Config#deployFrom}.
 */
final class ResourceDeployer {
    private ResourceDeployer() {}

    /**
     * Loads a config backed by a bundled classpath resource.
     * Deploys the resource if missing on disk, or updates it according to {@link DeployPolicy}
     * and the config's {@link Versioning} strategy when the resource has changed.
     *
     * @return {@code true} if the resource was found and handled, or {@code false} if missing
     *         from the classpath (signaling caller to fall back to local loading)
     */
    static boolean loadWithResource(
        Config config,
        ResourceSource source,
        Set<LoadPolicy> policies
    ) throws Exception {
        var file = config.file();
        assert file != null;

        var resourceBytes = readResourceBytes(source);
        if (resourceBytes == null) {
            Configured.LOGGER.info("Resource '" + source.resourcePath() + "' not found in classpath; using local file.");
            return false;
        }

        var format = config.format();
        var resourceMap = ConfigIO.normalizeMap(format.read(new ByteArrayInputStream(resourceBytes)));
        var plan = config.versioning().resolveForResource(resourceBytes, resourceMap);

        if (!file.exists()) {
            if (policies.contains(LoadPolicy.IGNORE_MISSING_FILE)) {
                ConfigIO.fireLoadEvents(config);
                return true;
            }
            deployFreshResource(config, file, resourceBytes, resourceMap, plan, source.policy());
            ConfigIO.applyLoadedData(config, format.read(file));
            ConfigIO.fireLoadEvents(config);
            return true;
        }

        var diskMap = ConfigIO.normalizeMap(format.read(file));
        ConfigIO.applyLoadedData(config, diskMap);

        var ignoreUpdates = policies.contains(LoadPolicy.IGNORE_VERSION_MISMATCH)
                            || source.policy() == DeployPolicy.IF_MISSING;
        if (!ignoreUpdates && plan.isUpdated(config.rawSavedVersion(), config.rawSavedSourceHash())) {
            if (source.policy() == DeployPolicy.REPLACE_ON_UPDATE) {
                Configured.LOGGER.info("Updating '" + file.getPath() + "' from resource '" + source.resourcePath() + "' (replace)...");
                deployFreshResource(config, file, resourceBytes, resourceMap, plan, source.policy());
                ConfigIO.applyLoadedData(config, format.read(file));
            } else if (source.policy() == DeployPolicy.MERGE_ON_UPDATE) {
                Configured.LOGGER.info("Updating '" + file.getPath() + "' from resource '" + source.resourcePath() + "' (merge)...");
                var merged = deepMergeDefaults(diskMap, resourceMap);
                plan.applyToMap(merged);
                ConfigIO.applyLoadedData(config, merged);
                writeDeployedMap(config, file, merged, plan);
            }
        }

        ConfigIO.fireLoadEvents(config);
        return true;
    }

    /**
     * Writes a bundled resource to disk. Copies raw bytes verbatim when {@code plan} does not
     * require injecting additional metadata (preserving hand-written formatting and comments).
     */
    private static void deployFreshResource(
        Config config,
        File target,
        byte[] resourceBytes,
        Map<String, Object> resourceMap,
        Versioning.ResourcePlan plan,
        DeployPolicy policy
    ) throws Exception {
        ConfigIO.ensureParentDirs(target);
        if (plan.canCopyVerbatim(policy)) {
            Files.write(target.toPath(), resourceBytes);
            return;
        }
        ConfigIO.applyLoadedData(config, resourceMap);
        writeDeployedMap(config, target, resourceMap, plan);
    }

    /**
     * Serializes a deployed or merged map to disk with the resolved version or source-hash
     * metadata stamped at the top.
     */
    private static void writeDeployedMap(
        Config config,
        File target,
        Map<String, Object> dataMap,
        Versioning.ResourcePlan plan
    ) throws Exception {
        ConfigIO.ensureParentDirs(target);
        var entries = new LinkedHashMap<String, WriteNode>();
        plan.writeMetadata(config, entries);

        if (config.hasRegisteredEntries()) {
            var policies = EnumSet.copyOf(config.defaultSavePolicies());
            policies.remove(SavePolicy.IGNORE_UNREGISTERED);
            var savedOptions = new ArrayList<ConfigOption<?>>();
            var sectionNode = config.toWriteNode(policies, savedOptions);
            entries.putAll(sectionNode.entries());
        } else {
            for (var entry : dataMap.entrySet()) {
                var key = entry.getKey();
                if (Versioning.isMetadataKey(key)) continue;
                var node = ConfigIO.rawToWriteNode(entry.getValue());
                if (node != null) {
                    entries.put(key, node);
                }
            }
        }

        var root = new WriteNode.Section(entries, new CommentMeta(config.header(), config.description(), config.footer()));
        config.format().write(target, root);
    }

    /**
     * Reads all bytes from the classpath resource, or returns null if the resource does not exist.
     */
    private static byte @Nullable [] readResourceBytes(ResourceSource source) throws IOException {
        try (var in = source.clazz().getResourceAsStream(source.resourcePath())) {
            if (in == null) return null;
            return in.readAllBytes();
        }
    }

    /**
     * Recursively adds missing (or null) keys from {@code defaults} into {@code existing} without
     * overwriting user-edited values. Nested maps are merged key-by-key. Root-level metadata keys
     * are skipped; nested keys with the same names are preserved.
     */
    static Map<String, Object> deepMergeDefaults(
        Map<String, Object> existing,
        Map<String, Object> defaults
    ) {
        return deepMergeDefaults(existing, defaults, true);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> deepMergeDefaults(
        Map<String, Object> existing,
        Map<String, Object> defaults,
        boolean isRoot
    ) {
        var merged = new LinkedHashMap<String, Object>(existing);
        for (var entry : defaults.entrySet()) {
            var key = entry.getKey();
            if (isRoot && Versioning.isMetadataKey(key)) continue;
            var defaultVal = entry.getValue();
            if (!merged.containsKey(key) || merged.get(key) == null) {
                merged.put(key, defaultVal);
            } else if (merged.get(key) instanceof Map<?, ?> existingSub
                       && defaultVal instanceof Map<?, ?> defaultSub) {
                merged.put(key, deepMergeDefaults(
                    (Map<String, Object>) existingSub,
                    (Map<String, Object>) defaultSub,
                    false
                ));
            }
        }
        return merged;
    }

    /**
     * Descriptor for a bundled classpath resource and its update policy.
     */
    record ResourceSource(Class<?> clazz, String resourcePath, DeployPolicy policy) {}
}
