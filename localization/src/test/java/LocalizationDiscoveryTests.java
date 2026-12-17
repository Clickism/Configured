/*
 * Copyright 2026 Clickism
 * Released under the GNU General Public License 3.0.
 * See LICENSE.md for details.
 */

import de.clickism.configured.Config;
import de.clickism.configured.localization.Localization;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.*;

public class LocalizationDiscoveryTests {

    @Test
    public void testDiscoverFromFilesystemSubdirectory(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .resourceProvider(LocalizationDiscoveryTests.class, lang -> "/locales/" + lang + ".yml");

        // Works before load() and returns alphabetically sorted languages
        var languages = loc.availableLanguages();
        assertEquals(List.of("de_DE", "en_US", "v1_en", "v2_en"), List.copyOf(languages));
        assertThrows(UnsupportedOperationException.class, () -> languages.add("fr_FR"));
    }

    @Test
    public void testDiscoverWithFilenamePrefix(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .resourceProvider(LocalizationDiscoveryTests.class, lang -> "/locales/v1_" + lang + ".yml");

        assertEquals(Set.of("en"), loc.availableLanguages());
    }

    @Test
    public void testDiscoverFromFilesystemRoot(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
            .resourceProvider(LocalizationDiscoveryTests.class, lang -> "/" + lang + ".json");

        assertEquals(Set.of("en_US", "no_version"), loc.availableLanguages());
    }

    @Test
    public void testNoResourceProviderReturnsEmptySet(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString());
        assertTrue(loc.availableLanguages().isEmpty());
    }

    @Test
    public void testConstantPathGeneratorReturnsEmptySet(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .resourceProvider(LocalizationDiscoveryTests.class, lang -> "/locales/en_US.yml");
        assertTrue(loc.availableLanguages().isEmpty());
    }

    @Test
    public void testReconfiguringResourceProviderInvalidatesCache(@TempDir Path tempDir) {
        var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
            .resourceProvider(LocalizationDiscoveryTests.class, lang -> "/locales/v1_" + lang + ".yml");
        assertEquals(Set.of("en"), loc.availableLanguages());

        loc.resourceProvider(LocalizationDiscoveryTests.class, lang -> "/locales/" + lang + ".yml");
        assertEquals(Set.of("de_DE", "en_US", "v1_en", "v2_en"), loc.availableLanguages());
    }

    @Test
    public void testDiscoverFromJarWithDirectoryEntries(@TempDir Path tempDir) throws Exception {
        var jarPath = tempDir.resolve("plugin.jar");
        buildJar(jarPath, tempDir, true, Map.of(
            "locales/en_US.yml", "greeting: Hello",
            "locales/de_DE.yml", "greeting: Hallo",
            "locales/vi_VN.yml", "greeting: Xin chao",
            "locales/ru_RU.yml", "greeting: Privet",
            "locales/README.txt", "ignored",
            "locales/.yml", "ignored empty name",
            "locales/nested/fr_FR.yml", "ignored nested"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/locales/" + lang + ".yml");

            assertEquals(
                List.of("de_DE", "en_US", "ru_RU", "vi_VN"),
                List.copyOf(loc.availableLanguages())
            );
        }
    }

    @Test
    public void testDiscoverFromJarWithoutDirectoryEntries(@TempDir Path tempDir) throws Exception {
        // Simulates shadow/minimized JARs where explicit directory entries (e.g. "locales/") are stripped
        var jarPath = tempDir.resolve("minimized.jar");
        buildJar(jarPath, tempDir, false, Map.of(
            "locales/en_US.yml", "greeting: Hello",
            "locales/ja_JP.yml", "greeting: Konnichiwa",
            "locales/es_ES.yml", "greeting: Hola"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            // Confirm classloader directory lookup returns nothing (no directory entry in JAR)
            assertFalse(loader.getResources("locales").hasMoreElements());

            var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/locales/" + lang + ".yml");

            assertEquals(
                List.of("en_US", "es_ES", "ja_JP"),
                List.copyOf(loc.availableLanguages())
            );
        }
    }

    @Test
    public void testDiscoverFromJarRootAndPathWithSpaces(@TempDir Path tempDir) throws Exception {
        var spacedDir = tempDir.resolve("my plugins folder");
        Files.createDirectories(spacedDir);
        var jarPath = spacedDir.resolve("my plugin 1.0.jar");
        buildJar(jarPath, tempDir, false, Map.of(
            "en_US.json", "{}",
            "de_DE.json", "{}",
            "sub/fr_FR.json", "{}",
            "notes.txt", "ignored"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            var loc = Localization.of(lang -> tempDir.resolve(lang + ".json").toString())
                .resourceProvider(marker, lang -> "/" + lang + ".json");

            assertEquals(List.of("de_DE", "en_US"), List.copyOf(loc.availableLanguages()));
        }
    }

    @Test
    public void testDiscoverNestedSubdirectoryAndMultiOccurrencePatterns(@TempDir Path tempDir) throws Exception {
        var jarPath = tempDir.resolve("nested.jar");
        buildJar(jarPath, tempDir, true, Map.of(
            "lang/en_US/messages.yml", "a: 1",
            "lang/de_DE/messages.yml", "a: 1",
            "lang/en_US/other.yml", "a: 1",
            "lang/a/b/messages.yml", "a: 1",
            "dup/en_US/en_US.yml", "a: 1",
            "dup/fr_FR/fr_FR.yml", "a: 1",
            "dup/en_US/de_DE.yml", "mismatched"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");

            var nestedLoc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/lang/" + lang + "/messages.yml");
            assertEquals(List.of("de_DE", "en_US"), List.copyOf(nestedLoc.availableLanguages()));

            var multiLoc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/dup/" + lang + "/" + lang + ".yml");
            assertEquals(List.of("en_US", "fr_FR"), List.copyOf(multiLoc.availableLanguages()));
        }
    }

    @Test
    public void testDiscoverRelativeToClassPackage(@TempDir Path tempDir) throws Exception {
        var jarPath = tempDir.resolve("relative.jar");
        buildJar(jarPath, tempDir, true, Map.of(
            "example/mod/locales/en_US.yml", "a: 1",
            "example/mod/locales/pt_BR.yml", "a: 1",
            "locales/ignored.yml", "a: 1"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            var loc = Localization.of(lang -> tempDir.resolve(lang + ".yml").toString())
                .resourceProvider(marker, lang -> "locales/" + lang + ".yml");

            assertEquals(List.of("en_US", "pt_BR"), List.copyOf(loc.availableLanguages()));
        }
    }

    @Test
    public void testUseAvailableLanguagesInConfigDescription(@TempDir Path tempDir) throws Exception {
        var jarPath = tempDir.resolve("app.jar");
        buildJar(jarPath, tempDir, true, Map.of(
            "locales/en_US.yml", "greeting: Hello",
            "locales/de_DE.yml", "greeting: Hallo",
            "locales/ru_RU.yml", "greeting: Privet"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            var localization = Localization.of(lang -> tempDir.resolve("lang/" + lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/locales/" + lang + ".yml")
                .fallbackLanguage("en_US");

            var configFile = tempDir.resolve("config.yml");
            var config = Config.of(configFile.toString());
            config.option("language", "en_US")
                .description("Available languages: " + String.join(", ", localization.availableLanguages()));
            config.load();

            var content = Files.readString(configFile);
            assertTrue(content.contains("# Available languages: de_DE, en_US, ru_RU"), content);
        }
    }

    @Test
    public void testDiscoverFromJarPathWithPlusAndSpaces(@TempDir Path tempDir) throws Exception {
        var dir = tempDir.resolve("mod+v1 folder [test]");
        Files.createDirectories(dir);
        var jarPath = dir.resolve("plugin+1.0.jar");
        buildJar(jarPath, tempDir, false, Map.of(
            "locales/en_US.yml", "greeting: Hello",
            "locales/de_DE.yml", "greeting: Hallo"
        ));

        try (var loader = new URLClassLoader(new URL[]{jarPath.toUri().toURL()}, null)) {
            var marker = loader.loadClass("example.mod.Marker");
            var localization = Localization.of(lang -> tempDir.resolve("out/" + lang + ".yml").toString())
                .resourceProvider(marker, lang -> "/locales/" + lang + ".yml");

            assertEquals(Set.of("de_DE", "en_US"), localization.availableLanguages());
        }
    }

    private static void buildJar(
        Path jarPath,
        Path workDir,
        boolean includeDirectoryEntries,
        Map<String, String> resources
    ) throws IOException {
        var classBytes = compileMarkerClass(workDir);
        try (var jos = new JarOutputStream(Files.newOutputStream(jarPath))) {
            var createdDirs = new java.util.HashSet<String>();
            if (includeDirectoryEntries) {
                addParentDirs(jos, "example/mod/Marker.class", createdDirs);
            }
            jos.putNextEntry(new JarEntry("example/mod/Marker.class"));
            jos.write(classBytes);
            jos.closeEntry();

            for (var entry : resources.entrySet()) {
                if (includeDirectoryEntries) {
                    addParentDirs(jos, entry.getKey(), createdDirs);
                }
                jos.putNextEntry(new JarEntry(entry.getKey()));
                jos.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
                jos.closeEntry();
            }
        }
    }

    private static void addParentDirs(JarOutputStream jos, String entryName, Set<String> createdDirs) throws IOException {
        int idx = entryName.indexOf('/');
        while (idx >= 0) {
            var dir = entryName.substring(0, idx + 1);
            if (createdDirs.add(dir)) {
                jos.putNextEntry(new JarEntry(dir));
                jos.closeEntry();
            }
            idx = entryName.indexOf('/', idx + 1);
        }
    }

    private static byte[] compileMarkerClass(Path workDir) throws IOException {
        var srcDir = Files.createTempDirectory(workDir, "src");
        var outDir = Files.createTempDirectory(workDir, "out");
        var pkgDir = srcDir.resolve("example/mod");
        Files.createDirectories(pkgDir);
        var srcFile = pkgDir.resolve("Marker.java");
        Files.writeString(srcFile, "package example.mod; public class Marker {}");

        var compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "JDK JavaCompiler is required to run JAR discovery tests");
        int result = compiler.run(null, null, null, "-d", outDir.toString(), srcFile.toString());
        assertEquals(0, result, "Failed to compile Marker class");

        return Files.readAllBytes(outDir.resolve("example/mod/Marker.class"));
    }
}
