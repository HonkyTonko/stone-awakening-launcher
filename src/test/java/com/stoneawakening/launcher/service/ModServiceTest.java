package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.ModInfo;
import com.stoneawakening.launcher.model.ServerFilesCache;
import com.stoneawakening.launcher.util.JsonStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModServiceTest {

    @TempDir
    Path tmp;

    private LauncherPaths paths;
    private ModService service;
    private JsonStore json;

    @BeforeEach
    void setUp() throws Exception {
        Path launcher = tmp.resolve("launcher");
        Files.createDirectories(launcher);
        paths = LauncherPaths.of(launcher, tmp.resolve("game"));
        json = new JsonStore();
        service = new ModService(paths, json);
        Files.createDirectories(paths.modsDir());
    }

    // ------------------------------------------------------------------
    // Вспомогательные методы
    // ------------------------------------------------------------------

    private Path jar(String fileName, Map<String, String> entries) throws IOException {
        Path file = paths.modsDir().resolve(fileName);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                out.putNextEntry(new JarEntry(e.getKey()));
                out.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }

    private static Map<String, String> entries(String... pairs) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            map.put(pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static final String NEOFORGE_TOML = """
            modLoader="javafml"
            loaderVersion="[4,)"
            license="MIT"

            [[mods]]
            modId="jei"
            version="19.21.0.247"
            displayName="Just Enough Items"
            description="Просмотр рецептов и предметов прямо в игре."
            """;

    private static final String FABRIC_JSON = """
            {
              "schemaVersion": 1,
              "id": "voicechat",
              "version": "2.5.26",
              "name": "Simple Voice Chat",
              "description": "Голосовой чат с игроками поблизости."
            }
            """;

    private ModInfo find(List<ModInfo> mods, String baseName) {
        return mods.stream().filter(m -> m.baseName().equals(baseName)).findFirst().orElse(null);
    }

    // ------------------------------------------------------------------
    // Сканирование и метаданные
    // ------------------------------------------------------------------

    @Test
    void readsNeoForgeFabricAndManifestMetadata() throws Exception {
        jar("jei-1.21.1-19.21.0.247.jar", entries(
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "META-INF/neoforge.mods.toml", NEOFORGE_TOML));
        jar("voicechat-neoforge-1.21.1-2.5.26.jar", entries(
                "fabric.mod.json", FABRIC_JSON));
        jar("cool-lib-3.1.4.jar", entries(
                "META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\r\nImplementation-Title: Cool Lib\r\nImplementation-Version: 3.1.4\r\n\r\n"));
        jar("legacy-7.7.7.jar", entries(
                "META-INF/MANIFEST.MF",
                "Manifest-Version: 1.0\r\nImplementation-Version: 7.7.7\r\n\r\n",
                "META-INF/mods.toml",
                "[[mods]]\nmodId=\"legacy\"\ndisplayName=\"Old Forge Mod\"\nversion=\"${file.jarVersion}\"\n"));
        // Повреждённый jar: имя и версия извлекаются из имени файла.
        Files.writeString(paths.modsDir().resolve("broken-mod-1.2.3.jar"), "not a zip");

        List<ModInfo> mods = service.scanMods();
        assertEquals(5, mods.size());

        ModInfo jei = find(mods, "jei-1.21.1-19.21.0.247.jar");
        assertNotNull(jei);
        assertEquals("Just Enough Items", jei.displayName());
        assertEquals("19.21.0.247", jei.version());
        assertEquals("Просмотр рецептов и предметов прямо в игре.", jei.description());
        assertTrue(jei.enabled());
        assertFalse(jei.serverManaged());

        ModInfo fabric = find(mods, "voicechat-neoforge-1.21.1-2.5.26.jar");
        assertNotNull(fabric);
        assertEquals("Simple Voice Chat", fabric.displayName());
        assertEquals("2.5.26", fabric.version());
        assertEquals("Голосовой чат с игроками поблизости.", fabric.description());

        ModInfo manifestOnly = find(mods, "cool-lib-3.1.4.jar");
        assertNotNull(manifestOnly);
        assertEquals("Cool Lib", manifestOnly.displayName());
        assertEquals("3.1.4", manifestOnly.version());
        assertEquals("", manifestOnly.description());

        ModInfo legacy = find(mods, "legacy-7.7.7.jar");
        assertNotNull(legacy);
        assertEquals("Old Forge Mod", legacy.displayName());
        assertEquals("7.7.7", legacy.version());

        ModInfo broken = find(mods, "broken-mod-1.2.3.jar");
        assertNotNull(broken);
        assertEquals("Broken mod 1.2.3", broken.displayName());
        assertEquals("1.2.3", broken.version());
        assertEquals("", broken.description());
    }

    @Test
    void separatesServerManagedModsFromPersonalAndSortsThem() throws Exception {
        jar("jei-1.21.1-19.21.0.247.jar", entries("META-INF/neoforge.mods.toml", NEOFORGE_TOML));
        jar("appleskin-neoforge-3.0.5.jar", entries("fabric.mod.json",
                "{\"schemaVersion\":1,\"id\":\"appleskin\",\"version\":\"3.0.5\",\"name\":\"AppleSkin\"}"));
        jar("voicechat-2.5.26.jar", entries("fabric.mod.json", FABRIC_JSON));
        json.write(paths.serverFilesCacheFile(), new ServerFilesCache(List.of(
                "mods/jei-1.21.1-19.21.0.247.jar", "config/server.toml")));

        List<ModInfo> mods = service.scanMods();

        assertEquals(List.of("Just Enough Items", "AppleSkin", "Simple Voice Chat"),
                mods.stream().map(ModInfo::displayName).toList());
        assertTrue(mods.get(0).serverManaged());
        assertFalse(mods.get(1).serverManaged());
        assertFalse(mods.get(2).serverManaged());
        assertEquals(java.util.Set.of("mods/jei-1.21.1-19.21.0.247.jar"), service.loadManagedModPaths());
    }

    @Test
    void recognizesDisabledModsAndPrefersEnabledCopyWhenBothExist() throws Exception {
        jar("jei-1.21.1-19.21.0.247.jar.disabled", entries("META-INF/neoforge.mods.toml", NEOFORGE_TOML));
        // Оба файла с одним базовым именем: приоритет у включённого.
        jar("dupe-1.0.jar", entries("fabric.mod.json",
                "{\"schemaVersion\":1,\"id\":\"dupe\",\"version\":\"1.0\",\"name\":\"Dupe Enabled\"}"));
        jar("dupe-1.0.jar.disabled", entries("fabric.mod.json",
                "{\"schemaVersion\":1,\"id\":\"dupe\",\"version\":\"1.0\",\"name\":\"Dupe Disabled\"}"));

        List<ModInfo> mods = service.scanMods();

        assertEquals(2, mods.size(), "Дубликаты .jar/.jar.disabled не должны задваивать список");
        ModInfo jei = find(mods, "jei-1.21.1-19.21.0.247.jar");
        assertNotNull(jei);
        assertFalse(jei.enabled());
        assertEquals("Just Enough Items", jei.displayName());
        assertTrue(jei.file().getFileName().toString().endsWith(".jar.disabled"));

        ModInfo dupe = find(mods, "dupe-1.0.jar");
        assertNotNull(dupe);
        assertTrue(dupe.enabled());
        assertEquals("Dupe Enabled", dupe.displayName());
    }

    // ------------------------------------------------------------------
    // Переключение
    // ------------------------------------------------------------------

    @Test
    void toggleRenamesJarToDisabledAndBackWithoutTouchingCache() throws Exception {
        jar("jei.jar", entries("META-INF/neoforge.mods.toml", NEOFORGE_TOML));
        jar("personal.jar", entries("fabric.mod.json", FABRIC_JSON));
        json.write(paths.serverFilesCacheFile(), new ServerFilesCache(List.of("mods/jei.jar")));
        String cacheBefore = Files.readString(paths.serverFilesCacheFile());

        ModInfo jei = find(service.scanMods(), "jei.jar");
        assertNotNull(jei);
        assertTrue(jei.enabled());
        assertTrue(jei.serverManaged());

        ModInfo disabled = service.toggleMod(jei);
        assertFalse(disabled.enabled());
        assertTrue(Files.exists(paths.modsDir().resolve("jei.jar.disabled")));
        assertFalse(Files.exists(paths.modsDir().resolve("jei.jar")));
        assertEquals("jei.jar", disabled.baseName());
        assertEquals(cacheBefore, Files.readString(paths.serverFilesCacheFile()),
                "Кэш серверных файлов не меняется при переключении мода");

        ModInfo afterDisable = find(service.scanMods(), "jei.jar");
        assertNotNull(afterDisable);
        assertFalse(afterDisable.enabled());
        assertTrue(afterDisable.serverManaged());
        assertEquals("Just Enough Items", afterDisable.displayName());

        ModInfo enabled = service.toggleMod(afterDisable);
        assertTrue(enabled.enabled());
        assertTrue(Files.exists(paths.modsDir().resolve("jei.jar")));
        assertFalse(Files.exists(paths.modsDir().resolve("jei.jar.disabled")));

        // Личный мод тоже переключается.
        ModInfo personal = find(service.scanMods(), "personal.jar");
        assertNotNull(personal);
        service.toggleMod(personal);
        assertTrue(Files.exists(paths.modsDir().resolve("personal.jar.disabled")));
        assertFalse(personal.serverManaged());
    }

    @Test
    void toggleRejectsMissingOrForeignModFile() throws Exception {
        Path outside = tmp.resolve("outside.jar");
        jar("temp.jar", entries("fabric.mod.json", FABRIC_JSON));
        ModInfo real = find(service.scanMods(), "temp.jar");
        assertNotNull(real);

        Files.delete(real.file());
        assertThrows(IOException.class, () -> service.toggleMod(real));

        ModInfo foreign = new ModInfo("outside.jar", outside, "Outside", "1", "", false, true);
        assertThrows(IOException.class, () -> service.toggleMod(foreign));
        assertThrows(IOException.class, () -> service.toggleMod(null));
    }

    @Test
    void scanHandlesMissingModsFolder() throws Exception {
        try (var stream = Files.list(paths.modsDir())) {
            for (Path p : stream.toList()) {
                Files.delete(p);
            }
        }
        Files.delete(paths.modsDir());
        assertTrue(service.scanMods().isEmpty());
    }

    // ------------------------------------------------------------------
    // Импорт личных модов перетаскиванием
    // ------------------------------------------------------------------

    private Path externalJar(Path dir, String fileName, String marker) throws IOException {
        Files.createDirectories(dir);
        Path file = dir.resolve(fileName);
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry("fabric.mod.json"));
            out.write((marker + " " + FABRIC_JSON).getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return file;
    }

    @Test
    void importPersonalModCopiesValidJarAsPersonalAndIsIdempotent() throws Exception {
        Path cacheBefore = paths.serverFilesCacheFile();
        json.write(cacheBefore, new ServerFilesCache(List.of("mods/server.jar")));
        String cacheJson = Files.readString(cacheBefore);
        Path downloads = tmp.resolve("downloads");
        Path source = externalJar(downloads, "voicechat-plus.jar", "v1");

        ModService.ImportResult first = service.importPersonalMod(source);

        assertEquals(ModService.ImportStatus.ADDED, first.status());
        assertTrue(first.ok());
        assertEquals("voicechat-plus.jar", first.fileName());
        Path imported = paths.modsDir().resolve("voicechat-plus.jar");
        assertTrue(Files.isRegularFile(imported));
        assertEquals(Files.size(source), Files.size(imported));
        assertEquals(-1L, Files.mismatch(source, imported));
        ModInfo info = find(service.scanMods(), "voicechat-plus.jar");
        assertNotNull(info);
        assertFalse(info.serverManaged());
        assertEquals("Voicechat plus", info.displayName());
        assertEquals(cacheJson, Files.readString(cacheBefore), "Кэш серверных файлов не должен меняться");

        ModService.ImportResult second = service.importPersonalMod(source);
        assertEquals(ModService.ImportStatus.SAME, second.status());

        // Если игрок отключал этот мод, повторное перетаскивание того же файла включает его обратно.
        service.toggleMod(find(service.scanMods(), "voicechat-plus.jar"));
        assertTrue(Files.exists(paths.modsDir().resolve("voicechat-plus.jar.disabled")));
        ModService.ImportResult third = service.importPersonalMod(source);
        assertEquals(ModService.ImportStatus.ADDED, third.status());
        assertTrue(Files.isRegularFile(imported));
        assertFalse(Files.exists(paths.modsDir().resolve("voicechat-plus.jar.disabled")));
    }

    @Test
    void importPersonalModReplacesSameNameAndDropsDisabledCopy() throws Exception {
        Path downloads = tmp.resolve("downloads");
        Path v1 = externalJar(downloads.resolve("a"), "example.jar", "first-version");
        Path v2 = externalJar(downloads.resolve("b"), "example.jar", "second-version-longer");
        Path v3 = externalJar(downloads.resolve("c"), "example.jar", "third-version-even-longer");
        Path imported = paths.modsDir().resolve("example.jar");
        Path disabled = paths.modsDir().resolve("example.jar.disabled");

        assertEquals(ModService.ImportStatus.ADDED, service.importPersonalMod(v1).status());

        // Одноимённый включённый мод заменяется новой версией.
        ModService.ImportResult replaced = service.importPersonalMod(v2);
        assertEquals(ModService.ImportStatus.REPLACED, replaced.status());
        assertTrue(Files.isRegularFile(imported));
        assertEquals(-1L, Files.mismatch(v2, imported));
        ModInfo info = find(service.scanMods(), "example.jar");
        assertNotNull(info);
        assertTrue(info.enabled());
        assertFalse(info.serverManaged());

        // Если игрок отключал мод, перетаскивание новой версии включает его и убирает .disabled.
        service.toggleMod(info);
        assertTrue(Files.isRegularFile(disabled));
        ModService.ImportResult addedAgain = service.importPersonalMod(v3);
        assertEquals(ModService.ImportStatus.ADDED, addedAgain.status());
        assertTrue(Files.isRegularFile(imported));
        assertEquals(-1L, Files.mismatch(v3, imported));
        assertFalse(Files.exists(disabled));
        ModInfo reenabled = find(service.scanMods(), "example.jar");
        assertNotNull(reenabled);
        assertTrue(reenabled.enabled());
        assertFalse(reenabled.serverManaged());
    }

    @Test
    void importPersonalModRejectsInvalidFiles() throws Exception {
        Path downloads = tmp.resolve("downloads");
        Files.createDirectories(downloads);
        Path txt = downloads.resolve("notes.txt");
        Files.writeString(txt, "not a mod");
        Path corrupt = downloads.resolve("broken.jar");
        Files.writeString(corrupt, "this is definitely not a zip archive");
        Path empty = downloads.resolve("empty.jar");
        Files.write(empty, new byte[0]);
        Path folder = downloads.resolve("folder.jar");
        Files.createDirectories(folder);

        assertRejected(service.importPersonalMod(null));
        assertRejected(service.importPersonalMod(txt));
        assertRejected(service.importPersonalMod(corrupt));
        assertRejected(service.importPersonalMod(empty));
        assertRejected(service.importPersonalMod(folder));
        assertRejected(service.importPersonalMod(downloads.resolve("missing.jar")));
        try (var stream = Files.list(paths.modsDir())) {
            assertEquals(0, stream.count(), "Некорректные файлы не должны попадать в mods/");
        }
    }

    private static void assertRejected(ModService.ImportResult result) {
        assertEquals(ModService.ImportStatus.REJECTED, result.status());
        assertFalse(result.ok());
        assertTrue(result.detail() != null && !result.detail().isBlank());
    }
}
