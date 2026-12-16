/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

package de.clickism.configured.localization;

import de.clickism.configured.Configured;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.net.JarURLConnection;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.zip.ZipException;

/**
 * Internal utility that discovers available language codes from classpath resources
 * matching a {@code resourceProvider}'s path generator.
 * <p>
 * Supports filesystem resource directories, standard JAR archives (including JARs without
 * explicit directory entries and root-level resources), and custom NIO {@link FileSystem}
 * providers (such as mod loaders' union/jar filesystems).
 */
final class ResourceLanguageDiscoverer {
    private static final String PROBE_A = "a7f3k9m2p5x8q1w4";
    private static final String PROBE_B = "z2d6n8r3v1c4b9y7";

    private ResourceLanguageDiscoverer() {}

    /**
     * Discovers all language codes present as classpath resources matching {@code pathGenerator}
     * resolved relative to {@code clazz}.
     *
     * @param clazz         class whose classloader and code source are inspected
     * @param pathGenerator function mapping a language code to a classpath resource path
     * @return unmodifiable, alphabetically sorted set of discovered language codes
     */
    static @NotNull Set<String> discover(
        @NotNull Class<?> clazz,
        @NotNull Function<String, String> pathGenerator
    ) {
        var pattern = ResourcePattern.from(clazz, pathGenerator);
        if (pattern == null) {
            return Set.of();
        }

        var languages = new TreeSet<String>();
        var scannedJars = new HashSet<Path>();
        var scannedDirs = new HashSet<Path>();

        var baseDir = pattern.baseDir();
        var dirQuery = baseDir.endsWith("/") ? baseDir.substring(0, baseDir.length() - 1) : baseDir;

        var classLoader = clazz.getClassLoader();
        try {
            var urls = getResources(classLoader, dirQuery);
            if (!urls.hasMoreElements() && !dirQuery.isEmpty()) {
                urls = getResources(classLoader, baseDir);
            }
            while (urls.hasMoreElements()) {
                scanUrl(urls.nextElement(), pattern, languages, scannedJars, scannedDirs);
            }
        } catch (IOException e) {
            Configured.LOGGER.log(Level.WARNING, "Failed to scan classpath resources for available languages", e);
        }

        // Also inspect the class's CodeSource to support:
        // 1. Packaged JARs whose directory entries were stripped (e.g. shadow/minimized JARs)
        // 2. Root-level resources (baseDir == "") inside a packaged JAR
        scanCodeSource(clazz, pattern, languages, scannedJars, scannedDirs);

        return languages.isEmpty() ? Set.of() : Collections.unmodifiableSet(languages);
    }

    /**
     * Resolves {@code resourcePath} using the same absolute/package-relative rules as {@link Class#getResource}.
     */
    static @NotNull String resolveResourcePath(@NotNull Class<?> clazz, @NotNull String resourcePath) {
        if (resourcePath.startsWith("/")) {
            return resourcePath.substring(1);
        }
        Class<?> c = clazz;
        while (c.isArray()) {
            c = c.getComponentType();
        }
        var pkg = c.getPackageName();
        if (pkg.isEmpty()) {
            return resourcePath;
        }
        return pkg.replace('.', '/') + "/" + resourcePath;
    }

    private static Enumeration<URL> getResources(@Nullable ClassLoader classLoader, String name) throws IOException {
        return classLoader != null
            ? classLoader.getResources(name)
            : ClassLoader.getSystemResources(name);
    }

    private static void scanUrl(
        URL url,
        ResourcePattern pattern,
        Set<String> languages,
        Set<Path> scannedJars,
        Set<Path> scannedDirs
    ) {
        var protocol = url.getProtocol();
        if ("file".equalsIgnoreCase(protocol)) {
            try {
                var dir = toFilePath(url);
                if (Files.isDirectory(dir) && scannedDirs.add(dir)) {
                    scanDirectory(dir, pattern, languages);
                }
            } catch (Exception e) {
                Configured.LOGGER.log(Level.FINE, "Could not scan resource directory URL: " + url, e);
            }
        } else if ("jar".equalsIgnoreCase(protocol)) {
            scanJarUrl(url, pattern, languages, scannedJars, scannedDirs);
        } else {
            scanViaNioFileSystem(url, pattern, languages, scannedDirs);
        }
    }

    private static void scanJarUrl(
        URL url,
        ResourcePattern pattern,
        Set<String> languages,
        Set<Path> scannedJars,
        Set<Path> scannedDirs
    ) {
        try {
            var connection = url.openConnection();
            if (connection instanceof JarURLConnection jarConn) {
                var jarFileUrl = jarConn.getJarFileURL();
                if ("file".equalsIgnoreCase(jarFileUrl.getProtocol())) {
                    var jarPath = toFilePath(jarFileUrl);
                    if (scannedJars.add(jarPath) && Files.isRegularFile(jarPath)) {
                        try (var jar = new JarFile(jarPath.toFile())) {
                            scanJar(jar, pattern, languages);
                        }
                    }
                    return;
                }
                jarConn.setUseCaches(false);
                var jar = jarConn.getJarFile();
                if (!jarConn.getUseCaches()) {
                    try (jar) {
                        scanJar(jar, pattern, languages);
                    }
                } else {
                    scanJar(jar, pattern, languages);
                }
                return;
            }
        } catch (Exception e) {
            Configured.LOGGER.log(Level.FINE, "Could not scan JAR resource URL via JarURLConnection: " + url, e);
        }
        scanViaNioFileSystem(url, pattern, languages, scannedDirs);
    }

    private static void scanCodeSource(
        Class<?> clazz,
        ResourcePattern pattern,
        Set<String> languages,
        Set<Path> scannedJars,
        Set<Path> scannedDirs
    ) {
        URL location;
        try {
            var pd = clazz.getProtectionDomain();
            var cs = pd != null ? pd.getCodeSource() : null;
            location = cs != null ? cs.getLocation() : null;
        } catch (SecurityException e) {
            return;
        }
        if (location == null) {
            return;
        }
        try {
            var protocol = location.getProtocol();
            if ("file".equalsIgnoreCase(protocol)) {
                var path = toFilePath(location);
                if (Files.isRegularFile(path)) {
                    if (scannedJars.add(path)) {
                        try (var jar = new JarFile(path.toFile())) {
                            scanJar(jar, pattern, languages);
                        } catch (ZipException ignored) {
                            // CodeSource points to a non-archive file
                        }
                    }
                } else if (Files.isDirectory(path)) {
                    var targetDir = pattern.baseDir().isEmpty()
                        ? path
                        : path.resolve(pattern.baseDir()).normalize();
                    if (Files.isDirectory(targetDir) && scannedDirs.add(targetDir)) {
                        scanDirectory(targetDir, pattern, languages);
                    }
                }
            } else if ("jar".equalsIgnoreCase(protocol)) {
                scanJarUrl(location, pattern, languages, scannedJars, scannedDirs);
            } else {
                scanNioRoot(location, pattern, languages, scannedDirs);
            }
        } catch (Exception e) {
            Configured.LOGGER.log(Level.FINE, "Could not scan code source: " + location, e);
        }
    }

    private static void scanViaNioFileSystem(
        URL url,
        ResourcePattern pattern,
        Set<String> languages,
        Set<Path> scannedDirs
    ) {
        try {
            var uri = toUri(url);
            try {
                var path = Path.of(uri).toAbsolutePath().normalize();
                if (Files.isDirectory(path) && scannedDirs.add(path)) {
                    scanDirectory(path, pattern, languages);
                }
            } catch (FileSystemNotFoundException e) {
                try (var fs = FileSystems.newFileSystem(uri, Map.of())) {
                    var path = Path.of(uri).toAbsolutePath().normalize();
                    if (Files.isDirectory(path) && scannedDirs.add(path)) {
                        scanDirectory(path, pattern, languages);
                    }
                } catch (FileSystemAlreadyExistsException alreadyExists) {
                    var path = Path.of(uri).toAbsolutePath().normalize();
                    if (Files.isDirectory(path) && scannedDirs.add(path)) {
                        scanDirectory(path, pattern, languages);
                    }
                }
            }
        } catch (Exception e) {
            Configured.LOGGER.log(Level.FINE, "Could not scan NIO resource URL: " + url, e);
        }
    }

    private static void scanNioRoot(
        URL location,
        ResourcePattern pattern,
        Set<String> languages,
        Set<Path> scannedDirs
    ) {
        try {
            var uri = toUri(location);
            var root = Path.of(uri);
            var target = (pattern.baseDir().isEmpty() ? root : root.resolve(pattern.baseDir()))
                .toAbsolutePath().normalize();
            if (Files.isDirectory(target) && scannedDirs.add(target)) {
                scanDirectory(target, pattern, languages);
            }
        } catch (Exception e) {
            Configured.LOGGER.log(Level.FINE, "Could not scan NIO code source root: " + location, e);
        }
    }

    private static void scanDirectory(
        Path dir,
        ResourcePattern pattern,
        Set<String> languages
    ) throws IOException {
        try (var stream = Files.walk(dir, pattern.maxDepth())) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                var relative = toForwardSlashes(dir.relativize(file));
                var lang = pattern.extractLanguage(relative);
                if (lang != null) {
                    languages.add(lang);
                }
            });
        }
    }

    private static void scanJar(
        JarFile jar,
        ResourcePattern pattern,
        Set<String> languages
    ) {
        var baseDir = pattern.baseDir();
        Enumeration<JarEntry> entries = jar.entries();
        while (entries.hasMoreElements()) {
            var entry = entries.nextElement();
            if (entry.isDirectory()) continue;
            var name = entry.getName();
            if (!name.startsWith(baseDir)) continue;
            var relative = name.substring(baseDir.length());
            var lang = pattern.extractLanguage(relative);
            if (lang != null) {
                languages.add(lang);
            }
        }
    }

    private static Path toFilePath(URL url) throws URISyntaxException {
        try {
            return Path.of(toUri(url)).toAbsolutePath().normalize();
        } catch (IllegalArgumentException e) {
            var decoded = URLDecoder.decode(url.getPath(), StandardCharsets.UTF_8);
            return Path.of(decoded).toAbsolutePath().normalize();
        }
    }

    private static URI toUri(URL url) throws URISyntaxException {
        try {
            return url.toURI();
        } catch (URISyntaxException e) {
            return new URI(
                url.getProtocol(),
                url.getUserInfo(),
                url.getHost(),
                url.getPort(),
                url.getPath(),
                url.getQuery(),
                url.getRef()
            );
        }
    }

    private static String toForwardSlashes(Path relative) {
        var sep = relative.getFileSystem().getSeparator();
        var str = relative.toString();
        return "/".equals(sep) ? str : str.replace(sep, "/");
    }

    private static int commonPrefixLength(String a, String b) {
        int max = Math.min(a.length(), b.length());
        int i = 0;
        while (i < max && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    private static int commonSuffixLength(String a, String b, int prefixLen) {
        int max = Math.min(a.length(), b.length()) - prefixLen;
        int i = 0;
        while (i < max && a.charAt(a.length() - 1 - i) == b.charAt(b.length() - 1 - i)) {
            i++;
        }
        return i;
    }

    private static int countChar(String str, char ch) {
        int count = 0;
        for (int i = 0; i < str.length(); i++) {
            if (str.charAt(i) == ch) {
                count++;
            }
        }
        return count;
    }

    /**
     * Compiled matcher derived by probing a {@code pathGenerator} with two distinct sentinel tokens.
     */
    private static final class ResourcePattern {
        private final Class<?> clazz;
        private final Function<String, String> pathGenerator;
        private final String baseDir;
        private final String entryPrefix;
        private final String suffix;
        private final @Nullable Pattern multiPattern;
        private final int maxDepth;

        private ResourcePattern(
            Class<?> clazz,
            Function<String, String> pathGenerator,
            String baseDir,
            String entryPrefix,
            String suffix,
            @Nullable Pattern multiPattern,
            int maxDepth
        ) {
            this.clazz = clazz;
            this.pathGenerator = pathGenerator;
            this.baseDir = baseDir;
            this.entryPrefix = entryPrefix;
            this.suffix = suffix;
            this.multiPattern = multiPattern;
            this.maxDepth = maxDepth;
        }

        static @Nullable ResourcePattern from(Class<?> clazz, Function<String, String> pathGenerator) {
            String rawA;
            String rawB;
            try {
                rawA = pathGenerator.apply(PROBE_A);
                rawB = pathGenerator.apply(PROBE_B);
            } catch (RuntimeException e) {
                Configured.LOGGER.log(Level.WARNING, "Failed to analyze localization resource path generator", e);
                return null;
            }
            if (rawA == null || rawB == null) {
                return null;
            }

            var pathA = resolveResourcePath(clazz, rawA);
            var pathB = resolveResourcePath(clazz, rawB);
            if (pathA.equals(pathB)) {
                return null;
            }

            int prefixLen = commonPrefixLength(pathA, pathB);
            int suffixLen = commonSuffixLength(pathA, pathB, prefixLen);
            var prefix = pathA.substring(0, prefixLen);
            var suffix = pathA.substring(pathA.length() - suffixLen);

            int lastSlash = prefix.lastIndexOf('/');
            var baseDir = lastSlash >= 0 ? prefix.substring(0, lastSlash + 1) : "";
            var entryPrefix = prefix.substring(baseDir.length());

            var middleA = pathA.substring(prefixLen, pathA.length() - suffixLen);
            var middleB = pathB.substring(prefixLen, pathB.length() - suffixLen);

            if (middleA.equalsIgnoreCase(PROBE_A) && middleB.equalsIgnoreCase(PROBE_B)) {
                int maxDepth = 1 + countChar(suffix, '/');
                return new ResourcePattern(clazz, pathGenerator, baseDir, entryPrefix, suffix, null, maxDepth);
            }

            // Support generators that reference the language code more than once (e.g. "/locales/{lang}/{lang}.yml")
            var relA = pathA.substring(baseDir.length());
            var relB = pathB.substring(baseDir.length());
            var parts = Pattern.compile(Pattern.quote(PROBE_A), Pattern.CASE_INSENSITIVE).split(relA, -1);
            if (parts.length < 3) {
                return null;
            }
            var regex = new StringBuilder("^");
            regex.append(Pattern.quote(parts[0])).append("([^/]+)");
            for (int i = 1; i < parts.length - 1; i++) {
                regex.append(Pattern.quote(parts[i])).append("\\1");
            }
            regex.append(Pattern.quote(parts[parts.length - 1])).append("$");

            var compiled = Pattern.compile(regex.toString());
            var verifyB = compiled.matcher(relB);
            if (!verifyB.matches() || !verifyB.group(1).equalsIgnoreCase(PROBE_B)) {
                return null;
            }

            int maxDepth = 1 + countChar(relA, '/');
            return new ResourcePattern(clazz, pathGenerator, baseDir, "", "", compiled, maxDepth);
        }

        String baseDir() {
            return baseDir;
        }

        int maxDepth() {
            return maxDepth;
        }

        @Nullable String extractLanguage(String relativePath) {
            String candidate;
            if (multiPattern != null) {
                var matcher = multiPattern.matcher(relativePath);
                if (!matcher.matches()) {
                    return null;
                }
                candidate = matcher.group(1);
            } else {
                if (relativePath.length() <= entryPrefix.length() + suffix.length()) {
                    return null;
                }
                if (!relativePath.startsWith(entryPrefix) || !relativePath.endsWith(suffix)) {
                    return null;
                }
                candidate = relativePath.substring(entryPrefix.length(), relativePath.length() - suffix.length());
            }
            if (candidate == null || candidate.isEmpty() || candidate.indexOf('/') >= 0) {
                return null;
            }
            // Verify that passing the discovered language code back produces this exact resource path
            try {
                var generated = pathGenerator.apply(candidate);
                if (generated == null) {
                    return null;
                }
                var resolved = resolveResourcePath(clazz, generated);
                return resolved.equals(baseDir + relativePath) ? candidate : null;
            } catch (RuntimeException e) {
                return null;
            }
        }
    }
}
