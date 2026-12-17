/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured;

import de.clickism.configured.comments.DefaultFormatter;
import de.clickism.configured.event.ConfigEventBus;
import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.ConfigFormatProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * Represents a configuration file backed by a {@link ConfigFormat}.
 * <p>
 * Extends {@link ConfigSection} so root options, nested sections, and dynamic reads
 * share the exact same API.
 */
public class Config extends ConfigSection {
    /**
     * Key used to store the config version.
     */
    public static final String VERSION_KEY = Versioning.VERSION_KEY;

    /**
     * Key used to track the hash of a deployed classpath resource when source-hash versioning is used.
     */
    public static final String SOURCE_HASH_KEY = Versioning.SOURCE_HASH_KEY;

    private final ConfigFormat format;
    private final List<Class<?>> pendingSectionClasses = new ArrayList<>();
    private final Set<SavePolicy> defaultSavePolicies = EnumSet.noneOf(SavePolicy.class);

    private @Nullable File file;
    private @Nullable Versioning versioning;
    private volatile @Nullable Integer savedVersion;
    private volatile @Nullable String savedSourceHash;

    private KeyGenerator keyGenerator = KeyGenerator.identity();
    private @Nullable ResourceDeployer.ResourceSource resourceSource;

    /**
     * Creates a new Config instance.
     *
     * @param file   the file to read/write
     * @param format the configuration format
     */
    protected Config(@Nullable File file, @NotNull ConfigFormat format) {
        super(new ConfigEventBus());
        this.file = file;
        this.format = Objects.requireNonNull(format, "format must not be null");
    }

    /**
     * Creates a new Config with the format inferred from the file extension.
     *
     * @param filePath the path to the config file
     * @return a new Config instance
     * @throws IllegalArgumentException if no format is found for the extension
     */
    public static @NotNull Config of(@NotNull String filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        var format = ConfigFormatProvider.getFormat(filePath, ConfigFormatProvider.getCallerClass());
        return of(filePath, format);
    }

    /**
     * Creates a new Config with the format inferred from the path's file extension.
     *
     * @param path the path to the config file
     * @return a new Config instance
     * @throws IllegalArgumentException if no format is found for the extension
     */
    public static @NotNull Config of(@NotNull Path path) {
        Objects.requireNonNull(path, "path must not be null");
        var format = ConfigFormatProvider.getFormat(path.toString(), ConfigFormatProvider.getCallerClass());
        return of(path, format);
    }

    /**
     * Creates a new Config with the specified file path and format.
     *
     * @param filePath the path to the config file
     * @param format   the format to use
     * @return a new Config instance
     */
    public static @NotNull Config of(@NotNull String filePath, @NotNull ConfigFormat format) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        return new Config(new File(filePath), format);
    }

    /**
     * Creates a new Config with the specified path and format.
     *
     * @param path   the path to the config file
     * @param format the format to use
     * @return a new Config instance
     */
    public static @NotNull Config of(@NotNull Path path, @NotNull ConfigFormat format) {
        Objects.requireNonNull(path, "path must not be null");
        return new Config(path.toFile(), format);
    }

    /**
     * Creates a new Config with the specified file and format.
     *
     * @param file   the config file
     * @param format the format to use
     * @return a new Config instance
     */
    public static @NotNull Config of(@NotNull File file, @NotNull ConfigFormat format) {
        Objects.requireNonNull(file, "file must not be null");
        return new Config(file, format);
    }

    /**
     * Gets the current value of an option.
     *
     * @param option the option
     * @param <T>    the value type
     * @return the current value
     */
    public <T> @NotNull T get(@NotNull ConfigOption<T> option) {
        return Objects.requireNonNull(option, "option must not be null").get();
    }

    /**
     * Gets the explicitly set/loaded value of an option, or null if using the default.
     *
     * @param option the option
     * @param <T>    the value type
     * @return the current value, or null
     */
    public <T> @Nullable T getOrNull(@NotNull ConfigOption<T> option) {
        return Objects.requireNonNull(option, "option must not be null").getOrNull();
    }

    /**
     * Sets the value of an option.
     *
     * @param option the option
     * @param value  the value to set, or null to revert to default
     * @param <T>    the value type
     * @return this Config instance
     */
    public <T> Config set(@NotNull ConfigOption<T> option, @Nullable T value) {
        Objects.requireNonNull(option, "option must not be null").set(value);
        return this;
    }

    /**
     * Resets an option to its default value.
     *
     * @param option the option to reset
     * @return this Config instance
     */
    public Config reset(@NotNull ConfigOption<?> option) {
        Objects.requireNonNull(option, "option must not be null").reset();
        return this;
    }

    /**
     * Registers section holder classes (such as nested interfaces) to be initialized
     * before loading, saving, or listing registered options.
     *
     * @param sectionClasses the classes containing section and option definitions
     * @return this Config instance
     */
    public Config sections(@NotNull Class<?>... sectionClasses) {
        for (var cls : sectionClasses) {
            pendingSectionClasses.add(Objects.requireNonNull(cls, "sectionClass must not be null"));
        }
        return this;
    }

    /**
     * Eagerly runs static initializers for any pending section holder classes so their options
     * and subsections are registered before load/save. Loops in case an initialized class registers
     * additional nested classes.
     */
    private void initSections() {
        while (!pendingSectionClasses.isEmpty()) {
            var batch = List.copyOf(pendingSectionClasses);
            pendingSectionClasses.clear();
            for (var cls : batch) {
                try {
                    Class.forName(cls.getName(), true, cls.getClassLoader());
                } catch (ClassNotFoundException e) {
                    Configured.LOGGER.log(Level.SEVERE, "Failed to initialize section class: " + cls.getName(), e);
                }
            }
        }
    }

    @Override
    public Set<ConfigOption<?>> registeredOptions() {
        initSections();
        return super.registeredOptions();
    }

    /**
     * Configures this config to deploy from a bundled classpath resource using
     * {@link DeployPolicy#MERGE_ON_UPDATE}.
     *
     * @param clazz        class whose classloader provides the resource
     * @param resourcePath classpath path to the resource (e.g. {@code "/textures.json"})
     * @return this Config instance
     */
    public Config deployFrom(@NotNull Class<?> clazz, @NotNull String resourcePath) {
        return deployFrom(clazz, resourcePath, DeployPolicy.MERGE_ON_UPDATE);
    }

    /**
     * Configures this config to deploy from a bundled classpath resource using the given policy.
     *
     * @param clazz        class whose classloader provides the resource
     * @param resourcePath classpath path to the resource (e.g. {@code "/textures.json"})
     * @param policy       deployment and update policy
     * @return this Config instance
     */
    public Config deployFrom(@NotNull Class<?> clazz, @NotNull String resourcePath, @NotNull DeployPolicy policy) {
        this.resourceSource = new ResourceDeployer.ResourceSource(
            Objects.requireNonNull(clazz, "clazz must not be null"),
            Objects.requireNonNull(resourcePath, "resourcePath must not be null"),
            Objects.requireNonNull(policy, "policy must not be null")
        );
        return this;
    }

    /**
     * Loads the config from disk (deploying or updating from the configured resource if applicable).
     *
     * @param policies load policies to apply
     * @return this Config instance
     */
    public Config load(LoadPolicy... policies) {
        initSections();
        var policySet = policies.length == 0
            ? EnumSet.noneOf(LoadPolicy.class)
            : EnumSet.copyOf(Arrays.asList(policies));
        ConfigIO.load(this, policySet);
        return this;
    }

    /**
     * Saves the config to disk.
     *
     * @param policies save policies to apply (combined with any default policies from {@link #savePolicies(SavePolicy...)})
     * @return this Config instance
     */
    public Config save(SavePolicy... policies) {
        initSections();
        var policySet = EnumSet.copyOf(defaultSavePolicies);
        policySet.addAll(Arrays.asList(policies));
        ConfigIO.save(this, policySet);
        return this;
    }

    /**
     * Sets the versioning strategy for this config (e.g. {@link Versioning#manual(int)},
     * {@link Versioning#sourceHash()}, {@link Versioning#auto()}, or {@link Versioning#none()}).
     *
     * @param versioning the versioning strategy
     * @return this Config instance
     */
    public Config versioning(@NotNull Versioning versioning) {
        this.versioning = Objects.requireNonNull(versioning, "versioning must not be null");
        return this;
    }

    /**
     * Gets the active {@link Versioning} strategy for this config.
     * Defaults to {@link Versioning#auto()} when {@link #deployFrom} is configured,
     * or {@link Versioning#none()} otherwise.
     *
     * @return the effective versioning strategy
     */
    public @NotNull Versioning versioning() {
        if (versioning != null) return versioning;
        return resourceSource != null
            ? Versioning.auto()
            : Versioning.none();
    }

    /**
     * Shorthand for {@code versioning(Versioning.manual(version))}.
     *
     * @param version the expected version number
     * @return this Config instance
     */
    public Config version(int version) {
        return versioning(Versioning.manual(version));
    }

    /**
     * Gets the configured manual version of this config, if {@link Versioning#manual(int)} is active.
     *
     * @return the configured version
     */
    public Optional<Integer> version() {
        return versioning().manualVersion();
    }

    /**
     * Gets the integer version loaded from or written to the config file on disk, if any.
     *
     * @return the saved version
     */
    public Optional<Integer> savedVersion() {
        return Optional.ofNullable(savedVersion);
    }

    /**
     * Gets the resource source hash loaded from or written to the config file on disk, if any.
     *
     * @return the saved source hash
     */
    public Optional<String> savedSourceHash() {
        return Optional.ofNullable(savedSourceHash);
    }

    /**
     * Gets the file associated with this config.
     *
     * @return the file, or null
     */
    public @Nullable File file() {
        return file;
    }

    /**
     * Sets the file associated with this config.
     *
     * @param file the file
     * @return this Config instance
     */
    public Config file(@Nullable File file) {
        this.file = file;
        return this;
    }

    /**
     * Gets the file path associated with this config.
     *
     * @return the path, or null
     */
    public @Nullable Path path() {
        return file != null
            ? file.toPath()
            : null;
    }

    /**
     * Checks if the config file currently exists on disk.
     *
     * @return true if the file exists
     */
    public boolean exists() {
        return file != null && file.exists();
    }

    /**
     * Gets the format used by this config.
     *
     * @return the config format
     */
    public @NotNull ConfigFormat format() {
        return format;
    }

    /**
     * Sets default {@link SavePolicy} flags that apply to every {@link #save(SavePolicy...)} call
     * (including automatic saves during {@link #load(LoadPolicy...)}).
     *
     * @param policies default save policies
     * @return this Config instance
     */
    public Config savePolicies(SavePolicy... policies) {
        defaultSavePolicies.clear();
        defaultSavePolicies.addAll(Arrays.asList(policies));
        return this;
    }

    /**
     * Sets the {@link KeyGenerator} used when resolving option keys on load.
     *
     * @param keyGenerator the key generator
     * @return this Config instance
     */
    public Config keyGenerator(@NotNull KeyGenerator keyGenerator) {
        this.keyGenerator = Objects.requireNonNull(keyGenerator, "keyGenerator must not be null");
        return this;
    }

    /**
     * Configures the underlying {@link ConfigFormat}.
     *
     * @param configurator callback to configure the format
     * @return this Config instance
     */
    public Config configureFormat(@NotNull Consumer<ConfigFormat> configurator) {
        Objects.requireNonNull(configurator, "configurator must not be null").accept(format);
        return this;
    }

    /**
     * Gets the event bus for this config.
     *
     * @return the event bus
     */
    public ConfigEventBus eventBus() {
        return sectionEventBus();
    }

    @Override
    public Config header(@Nullable String header) {
        super.header(header);
        return this;
    }

    @Override
    public Config footer(@Nullable String footer) {
        super.footer(footer);
        return this;
    }

    @Override
    public Config description(@Nullable String description) {
        super.description(description);
        return this;
    }

    @Override
    public Config appendDefaults() {
        super.appendDefaults();
        return this;
    }

    @Override
    public Config appendDefaults(@Nullable DefaultFormatter formatter) {
        super.appendDefaults(formatter);
        return this;
    }

    /**
     * Returns the version number last read from or written to disk, or null if absent.
     */
    @Nullable Integer rawSavedVersion() {
        return savedVersion;
    }

    /**
     * Updates the cached on-disk version number.
     */
    void setSavedVersion(@Nullable Integer savedVersion) {
        this.savedVersion = savedVersion;
    }

    /**
     * Returns the {@link #SOURCE_HASH_KEY} value last read from or written to disk, or null if absent.
     */
    @Nullable String rawSavedSourceHash() {
        return savedSourceHash;
    }

    /**
     * Updates the cached on-disk resource hash.
     */
    void setSavedSourceHash(@Nullable String savedSourceHash) {
        this.savedSourceHash = savedSourceHash;
    }

    /**
     * Returns the default save policies configured via {@link #savePolicies(SavePolicy...)}.
     */
    Set<SavePolicy> defaultSavePolicies() {
        return defaultSavePolicies;
    }

    /**
     * Returns the active {@link KeyGenerator}.
     */
    KeyGenerator keyGenerator() {
        return keyGenerator;
    }

    /**
     * Returns the configured classpath resource source, or null if none is set.
     */
    @Nullable ResourceDeployer.ResourceSource resourceSource() {
        return resourceSource;
    }
}
