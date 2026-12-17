/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import de.clickism.configured.*;
import de.clickism.configured.codec.Codecs;
import de.clickism.configured.format.ConfigFormat;
import de.clickism.configured.format.ConfigFormatProvider;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.util.*;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Manages localized message files backed by {@link Config}, with support for fallback languages,
 * classpath resource deployment, automatic versioning/merging, nested keys, multiline entries,
 * and placeholder formatting (including capitalization via {@code ^}, e.g. {@code {^user}}).
 */
public class Localization {
    private final Function<String, File> fileGenerator;
    private final ConfigFormat format;
    private final Set<String> registeredKeys = new CopyOnWriteArraySet<>();

    private volatile String parameterFormat = "{%s}";
    private volatile @Nullable String fallbackLanguage;
    private volatile @Nullable String language;

    private volatile LoadedConfigs loaded = LoadedConfigs.EMPTY;

    private volatile @Nullable Versioning versioning;
    private volatile DeployPolicy deployPolicy = DeployPolicy.MERGE_ON_UPDATE;
    private volatile @Nullable ResourceProvider resourceProvider;
    private volatile @Nullable Set<String> availableLanguages;

    /**
     * Creates a new Localization instance with the given file generator and format.
     * The passed {@code format} is used as-is without modifying its settings.
     *
     * @param fileGenerator function mapping a language code to its file on disk
     * @param format        format used to read and write localization files
     */
    public Localization(@NotNull Function<String, File> fileGenerator, @NotNull ConfigFormat format) {
        this.fileGenerator = Objects.requireNonNull(fileGenerator, "fileGenerator must not be null");
        this.format = Objects.requireNonNull(format, "format must not be null");
    }

    /**
     * Creates a new Localization instance, guessing the {@link ConfigFormat} from the file extension
     * returned by {@code pathGenerator}. Disables blank lines between keys on the inferred format.
     *
     * @param pathGenerator function mapping a language code to a file path
     * @return a new Localization instance
     * @throws IllegalArgumentException if no format is found for the file extension
     */
    public static @NotNull Localization of(@NotNull Function<String, String> pathGenerator) {
        Objects.requireNonNull(pathGenerator, "pathGenerator must not be null");
        var format = ConfigFormatProvider.getFormat(
            pathGenerator.apply("en_US"),
            ConfigFormatProvider.getCallerClass()
        );
        format.separateConfigOptions(false);
        return of(pathGenerator, format);
    }

    /**
     * Creates a new Localization instance with the given path generator and format.
     * The passed {@code format} is used as-is without modifying its settings.
     *
     * @param pathGenerator function mapping a language code to a file path
     * @param format        format used for localization files
     * @return a new Localization instance
     */
    public static @NotNull Localization of(@NotNull Function<String, String> pathGenerator, @NotNull ConfigFormat format) {
        Objects.requireNonNull(pathGenerator, "pathGenerator must not be null");
        return new Localization(pathGenerator.andThen(File::new), format);
    }

    /**
     * Sets the active language code.
     *
     * @param language the language code (e.g. {@code "en_US"})
     * @return this Localization instance
     */
    public Localization language(@Nullable String language) {
        this.language = language;
        return this;
    }

    /**
     * Gets the configured language code.
     *
     * @return the language code, or null if not set
     */
    public @Nullable String language() {
        return language;
    }

    /**
     * Sets the fallback language code used whenever a key is missing in the primary language.
     *
     * @param language the fallback language code
     * @return this Localization instance
     */
    public Localization fallbackLanguage(@Nullable String language) {
        this.fallbackLanguage = language;
        return this;
    }

    /**
     * Gets the configured fallback language code.
     *
     * @return the fallback language code, or null if not set
     */
    public @Nullable String fallbackLanguage() {
        return fallbackLanguage;
    }

    /**
     * Sets the {@link Versioning} strategy used when loading and updating language files
     * (e.g. {@link Versioning#manual(int)}, {@link Versioning#sourceHash()},
     * {@link Versioning#auto()}, or {@link Versioning#none()}).
     *
     * @param versioning the versioning strategy
     * @return this Localization instance
     */
    public Localization versioning(@NotNull Versioning versioning) {
        this.versioning = Objects.requireNonNull(versioning, "versioning must not be null");
        return this;
    }

    /**
     * Gets the effective {@link Versioning} strategy.
     * Defaults to {@link Versioning#auto()} when a resource provider is configured,
     * or {@link Versioning#none()} otherwise.
     *
     * @return the effective versioning strategy
     */
    public @NotNull Versioning versioning() {
        if (versioning != null) return versioning;
        return resourceProvider != null ? Versioning.auto() : Versioning.none();
    }

    /**
     * Shorthand for {@code versioning(Versioning.manual(version))}.
     *
     * @param version the expected version number
     * @return this Localization instance
     */
    public Localization version(int version) {
        return versioning(Versioning.manual(version));
    }

    /**
     * Gets the configured manual version number, if {@link Versioning#manual(int)} is active.
     *
     * @return the manual version, or empty
     */
    public Optional<Integer> version() {
        return versioning().manualVersion();
    }

    /**
     * Sets the {@link DeployPolicy} used when deploying or updating language files from classpath resources.
     * Defaults to {@link DeployPolicy#MERGE_ON_UPDATE}.
     *
     * @param policy the deploy policy
     * @return this Localization instance
     */
    public Localization deployPolicy(@NotNull DeployPolicy policy) {
        this.deployPolicy = Objects.requireNonNull(policy, "policy must not be null");
        return this;
    }

    /**
     * Gets the configured {@link DeployPolicy}.
     *
     * @return the deploy policy
     */
    public @NotNull DeployPolicy deployPolicy() {
        return deployPolicy;
    }

    /**
     * Configures a classpath resource provider for deploying and updating bundled language files.
     *
     * @param clazz         class whose classloader provides the resources
     * @param pathGenerator function mapping a language code to its classpath path (e.g. {@code lang -> "/locales/" + lang + ".yml"})
     * @return this Localization instance
     */
    public Localization resourceProvider(@NotNull Class<?> clazz, @NotNull Function<String, String> pathGenerator) {
        this.resourceProvider = new ResourceProvider(
            Objects.requireNonNull(clazz, "clazz must not be null"),
            Objects.requireNonNull(pathGenerator, "pathGenerator must not be null")
        );
        this.availableLanguages = null;
        return this;
    }

    /**
     * Configures a classpath resource provider together with a {@link DeployPolicy}.
     *
     * @param clazz         class whose classloader provides the resources
     * @param pathGenerator function mapping a language code to its classpath path
     * @param policy        deployment and update policy
     * @return this Localization instance
     */
    public Localization resourceProvider(
        @NotNull Class<?> clazz,
        @NotNull Function<String, String> pathGenerator,
        @NotNull DeployPolicy policy
    ) {
        return deployPolicy(policy).resourceProvider(clazz, pathGenerator);
    }

    /**
     * Finds all language codes bundled as classpath resources matching the
     * configured {@link #resourceProvider(Class, Function)}.
     * <p>
     * Works with local resource directories, packaged JAR files (including JARs without
     * directory entries), and custom NIO filesystems. Safe to call before {@link #load}
     * (for example, to list supported languages in a config option description).
     *
     * @return an unmodifiable, alphabetically sorted set of found language codes,
     *         or an empty set if no resource provider is set or no matching resources exist
     */
    public @NotNull Set<String> availableLanguages() {
        var provider = this.resourceProvider;
        if (provider == null) {
            return Set.of();
        }
        var cached = this.availableLanguages;
        if (cached == null) {
            cached = ResourceLanguageDiscoverer.discover(provider.clazz(), provider.pathGenerator());
            this.availableLanguages = cached;
        }
        return cached;
    }

    /**
     * Sets the {@link String#format} pattern used to build placeholders from parameter names.
     * Defaults to {@code "{%s}"}.
     *
     * @param parameterFormat format string containing {@code %s} for the parameter name
     * @return this Localization instance
     * @throws IllegalArgumentException if {@code parameterFormat} is invalid or does not substitute the parameter name
     */
    public Localization parameterFormat(@NotNull String parameterFormat) {
        Objects.requireNonNull(parameterFormat, "parameterFormat must not be null");
        var sampleA = String.format(parameterFormat, "a");
        var sampleB = String.format(parameterFormat, "b");
        if (sampleA.equals(sampleB)) {
            throw new IllegalArgumentException(
                "parameterFormat must include a %s placeholder for the parameter name, got: \"" + parameterFormat + "\""
            );
        }
        this.parameterFormat = parameterFormat;
        return this;
    }

    /**
     * Gets the placeholder format pattern.
     *
     * @return the parameter format string
     */
    public @NotNull String parameterFormat() {
        return parameterFormat;
    }

    /**
     * Configures the underlying {@link ConfigFormat} (for example, indentation or spacing).
     *
     * @param configurator callback to configure the format
     * @return this Localization instance
     */
    public Localization configureFormat(@NotNull Consumer<ConfigFormat> configurator) {
        Objects.requireNonNull(configurator, "configurator must not be null").accept(format);
        return this;
    }

    /**
     * Gets the underlying {@link ConfigFormat}.
     *
     * @return the config format
     */
    public @NotNull ConfigFormat format() {
        return format;
    }

    /**
     * Registers all enum constants implementing {@link LocalizationKey} as default skeleton entries
     * when generating or updating local-only language files without a bundled classpath resource.
     *
     * @param enumClass enum class implementing {@link LocalizationKey}
     * @param <T>       enum type
     * @return this Localization instance
     */
    public <T extends Enum<T> & LocalizationKey> Localization registerKeysFor(@NotNull Class<T> enumClass) {
        Objects.requireNonNull(enumClass, "enumClass must not be null");
        var constants = enumClass.getEnumConstants();
        if (constants == null) {
            throw new IllegalArgumentException("Expected an enum class, got: " + enumClass.getName());
        }
        for (var constant : constants) {
            registerKey(constant);
        }
        return this;
    }

    /**
     * Registers a single key as a default skeleton entry for local-only language files.
     *
     * @param key the localization key
     * @return this Localization instance
     */
    public Localization registerKey(@NotNull LocalizationKey key) {
        Objects.requireNonNull(key, "key must not be null");
        return registerKey(key.key());
    }

    /**
     * Registers a single raw key string as a default skeleton entry for local-only language files.
     *
     * @param key the key string
     * @return this Localization instance
     */
    public Localization registerKey(@NotNull String key) {
        registeredKeys.add(Objects.requireNonNull(key, "key must not be null"));
        return this;
    }

    /**
     * Loads the primary language file and, if different, the fallback language file.
     * Missing files are deployed from the resource provider (if configured) or created locally,
     * and out-of-date files are updated according to {@link #deployPolicy()} and {@link #versioning()}.
     *
     * @param policies optional load policies forwarded to each language {@link Config}
     * @return this Localization instance
     */
    public Localization load(LoadPolicy... policies) {
        var activeLanguage = this.language;
        var fallback = this.fallbackLanguage;
        if (activeLanguage == null) {
            if (fallback == null) {
                Configured.LOGGER.warning("No language or fallback language set for localization!");
                this.loaded = LoadedConfigs.EMPTY;
                return this;
            }
            Configured.LOGGER.warning("No language code specified for localization, using fallback language...");
            activeLanguage = fallback;
            this.language = fallback;
        }

        var primary = loadLanguageConfig(activeLanguage, policies);
        Config fallbackCfg = null;
        if (fallback != null && !fallback.equals(activeLanguage)) {
            fallbackCfg = loadLanguageConfig(fallback, policies);
        }
        this.loaded = new LoadedConfigs(primary, fallbackCfg);
        return this;
    }

    /**
     * Gets the loaded {@link Config} for the active primary language, if loaded.
     *
     * @return the primary language config
     */
    public @NotNull Optional<Config> config() {
        return Optional.ofNullable(loaded.primary());
    }

    /**
     * Gets the loaded {@link Config} for the fallback language, if loaded separately from the primary language.
     *
     * @return the fallback language config
     */
    public @NotNull Optional<Config> fallbackConfig() {
        return Optional.ofNullable(loaded.fallback());
    }

    /**
     * Gets the localized string for {@code key}, substituting its declared {@link LocalizationKey#parameters()}
     * (or positional {@code {0}}, {@code {1}}, ... if none are declared).
     * Supports capitalization via a {@code ^} prefix (e.g. {@code {^user}}).
     *
     * @param key    the localization key
     * @param params parameter values in argument order
     * @return the formatted localized string, or {@code key.key()} if missing
     */
    public @NotNull String get(@NotNull LocalizationKey key, Object... params) {
        Objects.requireNonNull(key, "key must not be null");
        var raw = resolveRawString(key.key());
        if (raw == null) return key.key();
        return MessageFormatter.format(raw, parameterFormat, key.parameters(), params);
    }

    /**
     * Gets the localized string for {@code key}, substituting positional placeholders
     * ({@code {0}}, {@code {1}}, and capitalized {@code {^0}}, {@code {^1}}).
     *
     * @param key    the key or dot-path
     * @param params positional parameter values
     * @return the formatted localized string, or {@code key} if missing
     */
    public @NotNull String get(@NotNull String key, Object... params) {
        Objects.requireNonNull(key, "key must not be null");
        var raw = resolveRawString(key);
        if (raw == null) return key;
        return MessageFormatter.format(raw, parameterFormat, null, params);
    }

    /**
     * Gets the localized string for {@code key} using named parameters.
     *
     * @param key    the localization key
     * @param params map of parameter names to values
     * @return the formatted localized string, or {@code key.key()} if missing
     */
    public @NotNull String get(@NotNull LocalizationKey key, @NotNull Map<String, ?> params) {
        Objects.requireNonNull(key, "key must not be null");
        return get(key.key(), params);
    }

    /**
     * Gets the localized string for {@code key} using named parameters.
     *
     * @param key    the key or dot-path
     * @param params map of parameter names to values
     * @return the formatted localized string, or {@code key} if missing
     */
    public @NotNull String get(@NotNull String key, @NotNull Map<String, ?> params) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(params, "params must not be null");
        var raw = resolveRawString(key);
        if (raw == null) return key;
        return MessageFormatter.format(raw, parameterFormat, params);
    }

    /**
     * Gets the formatted localized string for {@code key}, or empty if no translation is defined.
     *
     * @param key    the localization key
     * @param params parameter values in argument order
     * @return the formatted localized string, or empty if missing
     */
    public Optional<String> getOptional(@NotNull LocalizationKey key, Object... params) {
        Objects.requireNonNull(key, "key must not be null");
        var raw = resolveRawString(key.key());
        if (raw == null) return Optional.empty();
        return Optional.of(MessageFormatter.format(raw, parameterFormat, key.parameters(), params));
    }

    /**
     * Gets the formatted localized string for {@code key}, or empty if no translation is defined.
     *
     * @param key    the key or dot-path
     * @param params positional parameter values
     * @return the formatted localized string, or empty if missing
     */
    public Optional<String> getOptional(@NotNull String key, Object... params) {
        Objects.requireNonNull(key, "key must not be null");
        var raw = resolveRawString(key);
        if (raw == null) return Optional.empty();
        return Optional.of(MessageFormatter.format(raw, parameterFormat, null, params));
    }

    /**
     * Gets the formatted localized string for {@code key} using named parameters, or empty if missing.
     *
     * @param key    the localization key
     * @param params map of parameter names to values
     * @return the formatted localized string, or empty if missing
     */
    public Optional<String> getOptional(@NotNull LocalizationKey key, @NotNull Map<String, ?> params) {
        Objects.requireNonNull(key, "key must not be null");
        return getOptional(key.key(), params);
    }

    /**
     * Gets the formatted localized string for {@code key} using named parameters, or empty if missing.
     *
     * @param key    the key or dot-path
     * @param params map of parameter names to values
     * @return the formatted localized string, or empty if missing
     */
    public Optional<String> getOptional(@NotNull String key, @NotNull Map<String, ?> params) {
        Objects.requireNonNull(key, "key must not be null");
        Objects.requireNonNull(params, "params must not be null");
        var raw = resolveRawString(key);
        if (raw == null) return Optional.empty();
        return Optional.of(MessageFormatter.format(raw, parameterFormat, params));
    }

    /**
     * Gets the formatted localized message split into lines.
     * Works with both multiline strings and list entries in YAML/JSON.
     *
     * @param key    the localization key
     * @param params parameter values in argument order
     * @return unmodifiable list of formatted lines (or single-element list of {@code key.key()} if missing)
     */
    public @NotNull List<String> getLines(@NotNull LocalizationKey key, Object... params) {
        return splitLines(get(key, params));
    }

    /**
     * Gets the formatted localized message split into lines using positional parameters.
     *
     * @param key    the key or dot-path
     * @param params positional parameter values
     * @return unmodifiable list of formatted lines (or single-element list of {@code key} if missing)
     */
    public @NotNull List<String> getLines(@NotNull String key, Object... params) {
        return splitLines(get(key, params));
    }

    /**
     * Gets the formatted localized message split into lines using named parameters.
     *
     * @param key    the localization key
     * @param params map of parameter names to values
     * @return unmodifiable list of formatted lines (or single-element list of {@code key.key()} if missing)
     */
    public @NotNull List<String> getLines(@NotNull LocalizationKey key, @NotNull Map<String, ?> params) {
        return splitLines(get(key, params));
    }

    /**
     * Gets the formatted localized message split into lines using named parameters.
     *
     * @param key    the key or dot-path
     * @param params map of parameter names to values
     * @return unmodifiable list of formatted lines (or single-element list of {@code key} if missing)
     */
    public @NotNull List<String> getLines(@NotNull String key, @NotNull Map<String, ?> params) {
        return splitLines(get(key, params));
    }

    /**
     * Checks whether a translation exists for {@code key} in the primary or fallback language.
     *
     * @param key the localization key
     * @return true if a translation exists
     */
    public boolean has(@NotNull LocalizationKey key) {
        Objects.requireNonNull(key, "key must not be null");
        return has(key.key());
    }

    /**
     * Checks whether a translation exists for {@code key} in the primary or fallback language.
     *
     * @param key the key or dot-path
     * @return true if a translation exists
     */
    public boolean has(@NotNull String key) {
        Objects.requireNonNull(key, "key must not be null");
        return resolveRawString(key) != null;
    }

    /**
     * Builds and loads a {@link Config} for a single language code, attaching the configured
     * versioning strategy, classpath resource source, and skeleton keys for local-only files.
     */
    private Config loadLanguageConfig(@NotNull String lang, LoadPolicy... policies) {
        var langConfig = Config.of(fileGenerator.apply(lang), format);
        var currentVersioning = this.versioning;
        if (currentVersioning != null) {
            langConfig.versioning(currentVersioning);
        }
        var hasBundledResource = false;
        var provider = this.resourceProvider;
        if (provider != null) {
            var resourcePath = provider.pathGenerator().apply(lang);
            if (resourcePath != null) {
                langConfig.deployFrom(provider.clazz(), resourcePath, deployPolicy);
                hasBundledResource = provider.clazz().getResource(resourcePath) != null;
            }
        }
        if (!hasBundledResource) {
            for (var key : registeredKeys) {
                langConfig.option(key, key);
            }
        }
        return langConfig.load(policies);
    }

    /**
     * Looks up the raw translation string for {@code key} in the primary config, falling back
     * to the fallback config if absent.
     */
    private @Nullable String resolveRawString(@NotNull String key) {
        var current = this.loaded;
        var primary = current.primary();
        if (primary != null) {
            var value = readString(primary, key);
            if (value != null) {
                return value;
            }
        }
        var fallback = current.fallback();
        if (fallback != null) {
            return readString(fallback, key);
        }
        return null;
    }

    /**
     * Reads a message value from {@code langConfig}, joining list entries with newlines
     * and ignoring nested section maps.
     */
    private static @Nullable String readString(Config langConfig, String key) {
        var value = langConfig.getOrNull(key, Codecs.RAW);
        if (value == null || value instanceof Map<?, ?>) {
            return null;
        }
        if (value instanceof Collection<?> lines) {
            return lines.stream()
                .map(String::valueOf)
                .collect(Collectors.joining("\n"));
        }
        return String.valueOf(value);
    }

    /**
     * Splits a formatted string on CR/LF line breaks, preserving trailing empty lines.
     */
    private static List<String> splitLines(String text) {
        return List.of(text.split("\\r?\\n", -1));
    }

    private record LoadedConfigs(@Nullable Config primary, @Nullable Config fallback) {
        static final LoadedConfigs EMPTY = new LoadedConfigs(null, null);
    }

    private record ResourceProvider(Class<?> clazz, Function<String, String> pathGenerator) {}
}
