/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.codec.CodecException;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.format.WriteNode;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Strategy controlling how a {@link Config} tracks file versions and detects updates
 * to bundled classpath resources.
 * <p>
 * Built-in strategies:
 * <ul>
 *   <li>{@link #none()} — disables version/hash checks and metadata stamping</li>
 *   <li>{@link #manual(int)} — tracks an explicit integer {@value #VERSION_KEY}</li>
 *   <li>{@link #sourceHash()} — tracks a SHA-256 {@value #SOURCE_HASH_KEY} of the bundled resource</li>
 *   <li>{@link #auto()} — uses {@value #VERSION_KEY} from the bundled resource if present, otherwise {@link #sourceHash()}</li>
 * </ul>
 */
public abstract sealed class Versioning permits Versioning.None, Versioning.Manual, Versioning.SourceHash, Versioning.Auto {
    /**
     * Metadata key used for manual or resource-defined integer versions.
     */
    public static final String VERSION_KEY = "_version";

    /**
     * Metadata key used for automatic SHA-256 hashing of deployed classpath resources.
     */
    public static final String SOURCE_HASH_KEY = "_source_hash";

    private Versioning() {}

    /**
     * Disables version tracking and metadata stamping.
     *
     * @return the disabled versioning strategy
     */
    public static @NotNull Versioning none() {
        return None.INSTANCE;
    }

    /**
     * Uses an explicit integer version stored under {@value #VERSION_KEY}.
     *
     * @param version the expected version number
     * @return a manual versioning strategy
     */
    public static @NotNull Versioning manual(int version) {
        return new Manual(version);
    }

    /**
     * Tracks bundled classpath resource changes using a 16-character SHA-256 digest
     * stored under {@value #SOURCE_HASH_KEY}.
     *
     * @return the source-hash versioning strategy
     */
    public static @NotNull Versioning sourceHash() {
        return SourceHash.INSTANCE;
    }

    /**
     * Automatically uses {@value #VERSION_KEY} from the bundled resource when present,
     * falling back to {@link #sourceHash()} otherwise.
     *
     * @return the automatic versioning strategy
     */
    public static @NotNull Versioning auto() {
        return Auto.INSTANCE;
    }

    /**
     * Checks whether {@code key} is an internal versioning metadata key ({@value #VERSION_KEY} or {@value #SOURCE_HASH_KEY}).
     *
     * @param key the key to check
     * @return true if internal metadata
     */
    public static boolean isMetadataKey(@Nullable String key) {
        return VERSION_KEY.equals(key) || SOURCE_HASH_KEY.equals(key);
    }

    /**
     * Decodes {@value #VERSION_KEY} from a raw data map, or returns null if missing or non-numeric.
     */
    static @Nullable Integer extractVersion(Map<String, Object> raw) {
        var value = raw.get(VERSION_KEY);
        if (value == null) return null;
        try {
            return Codecs.INT.decode(value);
        } catch (CodecException e) {
            return null;
        }
    }

    /**
     * Extracts {@value #SOURCE_HASH_KEY} from a raw data map, or returns null if absent.
     */
    static @Nullable String extractSourceHash(Map<String, Object> raw) {
        var value = raw.get(SOURCE_HASH_KEY);
        return value instanceof String s
            ? s
            : null;
    }

    /**
     * Computes a 16-character lowercase hex prefix of the SHA-256 digest of {@code bytes}.
     */
    static String sha256Short(byte[] bytes) {
        try {
            var digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            var sb = new StringBuilder(16);
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    /**
     * Preserves existing on-disk version or source-hash metadata unless {@link SavePolicy#IGNORE_UNREGISTERED} is active.
     */
    private static void preserveExistingMetadata(
        Map<String, WriteNode> entries,
        @Nullable Integer savedVersion,
        @Nullable String savedSourceHash,
        Set<SavePolicy> policies
    ) {
        if (policies.contains(SavePolicy.IGNORE_UNREGISTERED)) return;
        if (savedVersion != null) {
            entries.put(VERSION_KEY, WriteNode.Value.of(savedVersion));
        } else if (savedSourceHash != null) {
            entries.put(SOURCE_HASH_KEY, WriteNode.Value.of(savedSourceHash));
        }
    }

    /**
     * Returns the configured manual version number if this strategy is {@link #manual(int)},
     * or empty otherwise.
     *
     * @return the manual version, if applicable
     */
    public Optional<Integer> manualVersion() {
        return Optional.empty();
    }

    /**
     * Returns true if a local (non-resource) config file with {@code savedVersion} on disk
     * does not match this versioning strategy.
     */
    abstract boolean isLocalMismatch(@Nullable Integer savedVersion);

    /**
     * Prepends any required or preserved versioning metadata entry into {@code entries} when saving locally.
     */
    abstract void writeLocalMetadata(
        Map<String, WriteNode> entries,
        @Nullable Integer savedVersion,
        @Nullable String savedSourceHash,
        Set<SavePolicy> policies
    );

    /**
     * Resolves a concrete {@link ResourcePlan} for a bundled classpath resource's bytes and parsed contents.
     */
    abstract ResourcePlan resolveForResource(byte[] resourceBytes, Map<String, Object> resourceMap);

    /**
     * Resolved version/hash plan for a specific bundled classpath resource.
     */
    record ResourcePlan(
        @Nullable String metadataKey,
        @Nullable Object metadataValue,
        boolean matchesResourceVerbatim
    ) {
        /**
         * Returns true if the file on disk is out of date compared to this resource plan.
         */
        boolean isUpdated(@Nullable Integer savedVersion, @Nullable String savedSourceHash) {
            if (metadataKey == null) return false;
            if (VERSION_KEY.equals(metadataKey)) {
                return !Objects.equals(metadataValue, savedVersion);
            }
            if (SOURCE_HASH_KEY.equals(metadataKey)) {
                return !Objects.equals(metadataValue, savedSourceHash);
            }
            return false;
        }

        /**
         * Returns true if the raw resource bytes can be copied verbatim to disk without re-serializing
         * to inject metadata.
         */
        boolean canCopyVerbatim(DeployPolicy policy) {
            return policy == DeployPolicy.IF_MISSING || matchesResourceVerbatim;
        }

        /**
         * Writes this plan's metadata entry into {@code entries} and updates the cached state on {@code config}.
         */
        void writeMetadata(Config config, Map<String, WriteNode> entries) {
            if (VERSION_KEY.equals(metadataKey) && metadataValue instanceof Integer version) {
                entries.put(VERSION_KEY, WriteNode.Value.of(version));
                config.setSavedVersion(version);
                config.setSavedSourceHash(null);
            } else if (SOURCE_HASH_KEY.equals(metadataKey) && metadataValue instanceof String hash) {
                entries.put(SOURCE_HASH_KEY, WriteNode.Value.of(hash));
                config.setSavedSourceHash(hash);
                config.setSavedVersion(null);
            }
        }

        /**
         * Stamps this plan's metadata key/value into an in-memory map (removing any stale metadata keys)
         * so in-memory reads stay consistent with what is written to disk.
         */
        void applyToMap(Map<String, Object> map) {
            map.remove(VERSION_KEY);
            map.remove(SOURCE_HASH_KEY);
            if (metadataKey != null && metadataValue != null) {
                map.put(metadataKey, metadataValue);
            }
        }
    }

    /**
     * Disabled versioning strategy.
     */
    public static final class None extends Versioning {
        static final None INSTANCE = new None();
        private static final ResourcePlan NO_STAMP = new ResourcePlan(null, null, true);

        private None() {}

        @Override
        boolean isLocalMismatch(@Nullable Integer savedVersion) {
            return false;
        }

        @Override
        void writeLocalMetadata(
            Map<String, WriteNode> entries,
            @Nullable Integer savedVersion,
            @Nullable String savedSourceHash,
            Set<SavePolicy> policies
        ) {
            preserveExistingMetadata(entries, savedVersion, savedSourceHash, policies);
        }

        @Override
        ResourcePlan resolveForResource(byte[] resourceBytes, Map<String, Object> resourceMap) {
            return NO_STAMP;
        }

        @Override
        public String toString() {
            return "Versioning.none()";
        }
    }

    /**
     * Explicit integer versioning strategy.
     */
    public static final class Manual extends Versioning {
        private final int version;

        private Manual(int version) {
            this.version = version;
        }

        /**
         * Gets the configured integer version.
         *
         * @return the version number
         */
        public int version() {
            return version;
        }

        @Override
        public Optional<Integer> manualVersion() {
            return Optional.of(version);
        }

        @Override
        boolean isLocalMismatch(@Nullable Integer savedVersion) {
            return !Integer.valueOf(version).equals(savedVersion);
        }

        @Override
        void writeLocalMetadata(
            Map<String, WriteNode> entries,
            @Nullable Integer savedVersion,
            @Nullable String savedSourceHash,
            Set<SavePolicy> policies
        ) {
            entries.put(VERSION_KEY, WriteNode.Value.of(version));
        }

        @Override
        ResourcePlan resolveForResource(byte[] resourceBytes, Map<String, Object> resourceMap) {
            var resourceVersion = extractVersion(resourceMap);
            var matchesVerbatim = Integer.valueOf(version).equals(resourceVersion);
            return new ResourcePlan(VERSION_KEY, version, matchesVerbatim);
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof Manual other && this.version == other.version;
        }

        @Override
        public int hashCode() {
            return Integer.hashCode(version);
        }

        @Override
        public String toString() {
            return "Versioning.manual(" + version + ")";
        }
    }

    /**
     * SHA-256 source-hash versioning strategy for bundled classpath resources.
     */
    public static final class SourceHash extends Versioning {
        static final SourceHash INSTANCE = new SourceHash();

        private SourceHash() {}

        @Override
        boolean isLocalMismatch(@Nullable Integer savedVersion) {
            return false;
        }

        @Override
        void writeLocalMetadata(
            Map<String, WriteNode> entries,
            @Nullable Integer savedVersion,
            @Nullable String savedSourceHash,
            Set<SavePolicy> policies
        ) {
            if (savedSourceHash != null && !policies.contains(SavePolicy.IGNORE_UNREGISTERED)) {
                entries.put(SOURCE_HASH_KEY, WriteNode.Value.of(savedSourceHash));
            }
        }

        @Override
        ResourcePlan resolveForResource(byte[] resourceBytes, Map<String, Object> resourceMap) {
            return new ResourcePlan(SOURCE_HASH_KEY, sha256Short(resourceBytes), false);
        }

        @Override
        public String toString() {
            return "Versioning.sourceHash()";
        }
    }

    /**
     * Automatic versioning strategy: uses the bundled resource's {@value #VERSION_KEY} if present,
     * falling back to {@link SourceHash} otherwise.
     */
    public static final class Auto extends Versioning {
        static final Auto INSTANCE = new Auto();

        private Auto() {}

        @Override
        boolean isLocalMismatch(@Nullable Integer savedVersion) {
            return false;
        }

        @Override
        void writeLocalMetadata(
            Map<String, WriteNode> entries,
            @Nullable Integer savedVersion,
            @Nullable String savedSourceHash,
            Set<SavePolicy> policies
        ) {
            preserveExistingMetadata(entries, savedVersion, savedSourceHash, policies);
        }

        @Override
        ResourcePlan resolveForResource(byte[] resourceBytes, Map<String, Object> resourceMap) {
            var resourceVersion = extractVersion(resourceMap);
            if (resourceVersion != null) {
                return manual(resourceVersion).resolveForResource(resourceBytes, resourceMap);
            }
            return SourceHash.INSTANCE.resolveForResource(resourceBytes, resourceMap);
        }

        @Override
        public String toString() {
            return "Versioning.auto()";
        }
    }
}
