package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.LaunchException;
import com.stoneawakening.launcher.model.LauncherSettings;
import com.stoneawakening.launcher.util.JsonStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LaunchServiceTest {

    @TempDir
    Path tmp;

    private LauncherPaths paths;
    private LaunchService service;
    private boolean windows;

    private static final String PROFILE = AppConfig.TARGET_PROFILE_ID; // NeoForge 1.21.1
    private static final String UUID = "36532b5e-c442-3dbb-a24c-c7e55d0f979a";
    private static final String UUID_NO_DASHES = "36532b5ec4423dbba24cc7e55d0f979a";

    @BeforeEach
    void setUp() throws Exception {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        windows = os.contains("win");
        Path launcher = tmp.resolve("launcher");
        Files.createDirectories(launcher);
        paths = LauncherPaths.of(launcher, tmp.resolve("game"));
        service = new LaunchService(paths, new JsonStore());

        // ---- Готовые assets ----
        writeString(launcher.resolve("assets/indexes/17.json"), "{\"objects\":{}}");

        // ---- Клиентский jar и профили версий ----
        launcher.resolve("versions/1.21.1").toFile().mkdirs();
        Files.write(launcher.resolve("versions/1.21.1/1.21.1.jar"), new byte[]{1, 2, 3});

        Path profiles = launcher.resolve("versions");
        writeString(profiles.resolve("1.21.1/1.21.1.json"), """
                {
                  "id": "1.21.1",
                  "type": "release",
                  "mainClass": "net.minecraft.client.main.Main",
                  "assets": "17",
                  "assetIndex": {"id": "17"},
                  "libraries": [
                    {"name": "com.example:base-lib:1.0"},
                    {"name": "com.example:win-lib:2.0",
                     "rules": [{"action": "allow", "os": {"name": "windows"}}]},
                    {"name": "com.example:linux-lib:2.1",
                     "rules": [{"action": "allow", "os": {"name": "linux"}}]},
                    {"name": "com.example:natives:3.0",
                     "natives": {"windows": "natives-windows", "linux": "natives-linux", "osx": "natives-macos"},
                     "downloads": {"classifiers": {
                        "natives-windows": {"path": "com/example/natives/3.0/natives-3.0-natives-windows.jar"},
                        "natives-linux": {"path": "com/example/natives/3.0/natives-3.0-natives-linux.jar"},
                        "natives-macos": {"path": "com/example/natives/3.0/natives-3.0-natives-macos.jar"}
                     }}}
                  ],
                  "arguments": {
                    "jvm": [
                      "-Djava.library.path=${natives_directory}",
                      "-Dlauncher.brand=${launcher_name}",
                      "-Dlauncher.version=${launcher_version}",
                      "-cp", "${classpath}",
                      {"rules": [{"action": "allow", "os": {"name": "windows"}}], "value": "-Dos.marker=windows"},
                      {"rules": [{"action": "allow", "os": {"name": "linux"}}], "value": "-Dos.marker=linux"}
                    ],
                    "game": [
                      "--username", "${auth_player_name}",
                      "--version", "${version_name}",
                      "--gameDir", "${game_directory}",
                      "--assetsDir", "${game_assets}",
                      "--assetIndex", "${assets_index_name}",
                      "--uuid", "${auth_uuid}",
                      "--accessToken", "${auth_access_token}",
                      "--clientId", "${clientid}",
                      "--userType", "${user_type}",
                      "--versionType", "${version_type}",
                      {"rules": [{"action": "allow", "features": {"is_demo_user": true}}], "value": "--demo"},
                      {"rules": [{"action": "allow", "features": {"has_custom_resolution": true}}],
                       "value": ["--width", "${resolution_width}", "--height", "${resolution_height}"]}
                    ]
                  }
                }
                """);
        writeString(profiles.resolve(PROFILE + "/" + PROFILE + ".json"), """
                {
                  "id": "NeoForge 1.21.1",
                  "inheritsFrom": "1.21.1",
                  "mainClass": "cpw.mods.bootstraplauncher.BootstrapLauncher",
                  "libraries": [
                    {"name": "net.neoforged:neoforge:21.1.1"}
                  ],
                  "arguments": {
                    "game": ["--fml.neoForgeVersion", "21.1.1"]
                  }
                }
                """);

        // ---- Готовые libraries ----
        Path libs = launcher.resolve("libraries");
        writeString(libs.resolve("com/example/base-lib/1.0/base-lib-1.0.jar"), "base");
        writeString(libs.resolve("com/example/win-lib/2.0/win-lib-2.0.jar"), "win");
        writeString(libs.resolve("com/example/linux-lib/2.1/linux-lib-2.1.jar"), "linux");
        writeString(libs.resolve("com/example/natives/3.0/natives-3.0.jar"), "natives-artifact");
        writeString(libs.resolve("net/neoforged/neoforge/21.1.1/neoforge-21.1.1.jar"), "neoforge");

        writeNativeJar(libs.resolve("com/example/natives/3.0/natives-3.0-natives-windows.jar"), "test-native-windows.dll");
        writeNativeJar(libs.resolve("com/example/natives/3.0/natives-3.0-natives-linux.jar"), "test-native-linux.so");
        writeNativeJar(libs.resolve("com/example/natives/3.0/natives-3.0-natives-macos.jar"), "test-native-macos.dylib");

        // ---- authlib-injector ----
        writeString(launcher.resolve("authlib-injector.jar"), "dummy-agent");
    }

    private static void writeString(Path file, String content) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void writeNativeJar(Path file, String nativeEntry) throws IOException {
        Files.createDirectories(file.getParent());
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry("META-INF/MANIFEST.MF"));
            out.write("Manifest-Version: 1.0\r\n\r\n".getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.putNextEntry(new JarEntry(nativeEntry));
            out.write(new byte[]{7, 7, 7});
            out.closeEntry();
        }
    }

    private static Account onlineAccount() {
        return new Account("Alex", UUID, "tok-123", "online", "", "", "alex@example.com", false);
    }

    private static Account offlineAccount() {
        return new Account("Alex", UUID, "0", "offline", "", "", "Alex", true);
    }

    private static int indexOf(List<String> list, String value) {
        return list.indexOf(value);
    }

    private static String valueAfter(List<String> command, String flag) {
        int i = command.indexOf(flag);
        assertTrue(i >= 0 && i + 1 < command.size(), "В команде нет флага " + flag + ": " + command);
        return command.get(i + 1);
    }

    private static String classpathArg(List<String> command) {
        return valueAfter(command, "-cp");
    }

    // ------------------------------------------------------------------
    // Тесты
    // ------------------------------------------------------------------

    @Test
    void autoRamModeAllocatesHalfOfPhysicalMemory() throws Exception {
        LauncherSettings settings = new LauncherSettings();
        settings.setRamMb(AppConfig.RAM_AUTO);
        assertTrue(settings.isAutoRam());

        int expected = AppConfig.autoRamMb(AppConfig.totalRamMb());
        LaunchService.PreparedLaunch prepared = service.prepare(onlineAccount(), settings,
                "https://worker.example/api/yggdrasil");
        List<String> cmd = prepared.command();
        assertTrue(cmd.contains("-Xmx" + expected + "M"), cmd.toString());
        assertTrue(cmd.contains("-Xms" + Math.min(512, expected) + "M"), cmd.toString());
    }

    @Test
    void preparesOnlineNeoForgeLaunchWithInheritancePlaceholdersAndAuthlib() throws Exception {
        LauncherSettings settings = new LauncherSettings();
        settings.setRamMb(6144);
        settings.setAutoConnectToServer(true);
        settings.setServerAddress("play.example.org");

        LaunchService.PreparedLaunch prepared = service.prepare(onlineAccount(), settings,
                "https://worker.example/api/yggdrasil");
        List<String> cmd = prepared.command();

        assertEquals(PROFILE, prepared.versionId());
        assertEquals(paths.gameDir(), prepared.workingDir());
        assertEquals(paths.assetsDir(), prepared.assetsDir());
        assertEquals("17", prepared.assetsIndexId());
        assertEquals(paths.librariesDir(), prepared.librariesDir());
        assertTrue(prepared.warnings().isEmpty(), () -> "warnings: " + prepared.warnings());

        // Java и память
        assertTrue(cmd.get(0).toLowerCase(Locale.ROOT).endsWith(windows ? "java.exe" : "java"), cmd.get(0));
        assertTrue(cmd.contains("-Xmx6144M"));
        assertTrue(cmd.contains("-Xms512M"));
        assertTrue(cmd.contains("-Dfile.encoding=UTF-8"));
        assertTrue(cmd.contains("-Dminecraft.launcher.brand=StoneAwakening"));

        // authlib-injector
        String agent = "-javaagent:" + paths.launcherDir().resolve("authlib-injector.jar") + "=https://worker.example/api/yggdrasil";
        assertTrue(cmd.stream().anyMatch(a -> a.startsWith("-javaagent:")), cmd.toString());
        assertTrue(cmd.stream().anyMatch(a -> a.replace('\\', '/').equals(agent.replace('\\', '/')))
                , () -> "Ожидался " + agent + " в " + cmd);

        // Наследование: mainClass переопределён дочерним профилем, аргументы обоих применены.
        int mainIndex = indexOf(cmd, "cpw.mods.bootstraplauncher.BootstrapLauncher");
        assertTrue(mainIndex > 0, "mainClass NeoForge должен быть в команде");
        assertFalse(cmd.contains("net.minecraft.client.main.Main"), "mainClass родителя не должен попадать в команду");
        assertEquals("21.1.1", valueAfter(cmd, "--fml.neoForgeVersion"));
        assertEquals("17", valueAfter(cmd, "--assetIndex"));
        assertTrue(indexOf(cmd, "-Dlauncher.brand=StoneAwakening") < mainIndex);
        assertTrue(indexOf(cmd, "--username") > mainIndex, "Игровые аргументы идут после mainClass");

        // Плейсхолдеры
        assertEquals("Alex", valueAfter(cmd, "--username"));
        assertEquals(UUID_NO_DASHES, valueAfter(cmd, "--uuid"));
        assertEquals("tok-123", valueAfter(cmd, "--accessToken"));
        assertEquals("mojang", valueAfter(cmd, "--userType"));
        assertEquals("release", valueAfter(cmd, "--versionType"));
        assertEquals(PROFILE, valueAfter(cmd, "--version"));
        assertEquals("", valueAfter(cmd, "--clientId"));
        assertEquals(paths.gameDir().toString(), valueAfter(cmd, "--gameDir"));
        assertEquals(paths.assetsDir().toString(), valueAfter(cmd, "--assetsDir"));
        String brand = cmd.stream().filter(a -> a.startsWith("-Dlauncher.version=")).findFirst().orElse("");
        assertEquals("-Dlauncher.version=" + AppConfig.CURRENT_LAUNCHER_VERSION, brand);

        // Правила: условные аргументы с выключенными features не попадают в команду.
        assertFalse(cmd.contains("--demo"));
        assertFalse(cmd.contains("--width"));
        assertFalse(cmd.contains("--height"));
        // Правила ОС для JVM-аргументов.
        assertEquals(windows, cmd.contains("-Dos.marker=windows"));
        assertFalse(cmd.contains("-Dos.marker=linux"));

        // Автоподключение к серверу
        assertEquals("play.example.org", valueAfter(cmd, "--quickPlayMultiplayer"));

        // Classpath: ровно один -cp, содержит neoforge, базовую библиотеку и библиотеку текущей ОС.
        // Ванильный client jar в classpath не попадает: при запуске через BootstrapLauncher его
        // подключает сам NeoForge, иначе непропатченный jar конфликтует с модулем minecraft.
        assertEquals(1, cmd.stream().filter("-cp"::equals).count());
        String cp = classpathArg(cmd);
        Path clientJar = paths.launcherDir().resolve("versions/1.21.1/1.21.1.jar").toAbsolutePath().normalize();
        assertFalse(cp.contains(clientJar.toString()), cp);
        assertFalse(cp.contains("1.21.1.jar"), cp);
        assertTrue(cp.contains("neoforge-21.1.1.jar"), cp);
        assertTrue(cp.contains("base-lib-1.0.jar"), cp);
        assertTrue(cp.contains("natives-3.0.jar"), cp);
        assertEquals(windows, cp.contains("win-lib-2.0.jar"), cp);
        assertFalse(cp.contains("linux-lib-2.1.jar"), cp);
        assertFalse(cp.contains("natives-3.0-natives-windows.jar"), "Нативные jar не должны попадать в classpath");

        // JVM-аргументы: -Djava.library.path не дублируется (он уже есть в профиле).
        assertEquals(1, cmd.stream().filter(a -> a.startsWith("-Djava.library.path=")).count());
        assertTrue(cmd.stream().anyMatch(a -> a.startsWith("-Djava.library.path=") && a.contains("natives")));

        // Нативные библиотеки распакованы в natives/, META-INF пропущен.
        Path natives = paths.nativesDir().toAbsolutePath().normalize();
        String osName = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String marker = osName.contains("win") ? "test-native-windows.dll"
                : (osName.contains("mac") ? "test-native-macos.dylib" : "test-native-linux.so");
        assertTrue(Files.isRegularFile(natives.resolve(marker)), "Должен быть распакован " + marker);
        assertFalse(Files.exists(natives.resolve("META-INF")), "META-INF не распаковывается");
        assertEquals(1, countRegularFiles(natives));
    }

    @Test
    void detectsModLauncherMainClasses() {
        assertTrue(LaunchService.usesModLauncher("cpw.mods.bootstraplauncher.BootstrapLauncher"));
        assertTrue(LaunchService.usesModLauncher("cpw.mods.modlauncher.Launcher"));
        assertFalse(LaunchService.usesModLauncher("net.minecraft.client.main.Main"));
        assertFalse(LaunchService.usesModLauncher(""));
        assertFalse(LaunchService.usesModLauncher(null));
    }

    @Test
    void offlineAccountUsesLegacyUserTypeAndNoAuthlibWhenProviderEmpty() throws Exception {
        LauncherSettings settings = new LauncherSettings();
        settings.setAutoConnectToServer(false);

        LaunchService.PreparedLaunch prepared = service.prepare(offlineAccount(), settings, "");

        List<String> cmd = prepared.command();
        assertTrue(cmd.stream().noneMatch(a -> a.startsWith("-javaagent:")), "Без URL скинов javaagent не добавляется");
        assertTrue(cmd.stream().noneMatch(a -> a.startsWith("--quickPlayMultiplayer")));
        assertEquals("legacy", valueAfter(cmd, "--userType"));
        assertEquals("0", valueAfter(cmd, "--accessToken"));
        assertEquals(paths.gameDir(), prepared.workingDir());
    }

    @Test
    void addsOwnClasspathAndLibraryPathWhenProfileOmitsThem() throws Exception {
        // Упрощённый профиль без -cp и без -Djava.library.path в аргументах JVM.
        String simplified = """
                {
                  "id": "NeoForge 1.21.1",
                  "inheritsFrom": "1.21.1",
                  "mainClass": "cpw.mods.bootstraplauncher.BootstrapLauncher",
                  "arguments": {"jvm": ["-XX:+UseG1GC"], "game": []}
                }
                """;
        writeString(paths.launcherDir().resolve("versions/" + PROFILE + "/" + PROFILE + ".json"), simplified);
        String parent = """
                {
                  "id": "1.21.1",
                  "mainClass": "net.minecraft.client.main.Main",
                  "assetIndex": {"id": "17"},
                  "libraries": [{"name": "com.example:base-lib:1.0"}],
                  "arguments": {"jvm": [], "game": []}
                }
                """;
        writeString(paths.launcherDir().resolve("versions/1.21.1/1.21.1.json"), parent);

        LaunchService.PreparedLaunch prepared = service.prepare(offlineAccount(), new LauncherSettings(), "");

        List<String> cmd = prepared.command();
        assertEquals(1, cmd.stream().filter("-cp"::equals).count());
        assertTrue(classpathArg(cmd).contains("base-lib-1.0.jar"));
        assertTrue(cmd.stream().anyMatch(a -> a.startsWith("-Djava.library.path=")));
        assertTrue(cmd.contains("-XX:+UseG1GC"));
        // Предупреждение о том, что authlib-injector отсутствует, не появляется: файл на месте, а URL пуст.
        assertTrue(prepared.warnings().isEmpty(), () -> prepared.warnings().toString());
    }

    @Test
    void warnsWhenAuthlibInjectorIsMissing() throws Exception {
        Files.delete(paths.launcherDir().resolve("authlib-injector.jar"));

        LaunchService.PreparedLaunch prepared = service.prepare(onlineAccount(), new LauncherSettings(),
                "https://worker.example/api/yggdrasil");

        assertTrue(prepared.warnings().stream().anyMatch(w -> w.contains("authlib-injector.jar")),
                () -> prepared.warnings().toString());
        assertTrue(prepared.command().stream().noneMatch(a -> a.startsWith("-javaagent:")));
    }

    @Test
    void failsWithClearMessageWhenLibraryIsMissing() throws Exception {
        Files.delete(paths.launcherDir().resolve("libraries/net/neoforged/neoforge/21.1.1/neoforge-21.1.1.jar"));

        LaunchException error = assertThrows(LaunchException.class,
                () -> service.prepare(onlineAccount(), new LauncherSettings(), ""));

        assertTrue(error.getMessage().contains("Не хватает библиотек"), error.getMessage());
        assertTrue(error.getMessage().contains("neoforge-21.1.1.jar"), error.getMessage());
    }

    @Test
    void failsWhenProfileIsMissing() throws Exception {
        Files.delete(paths.launcherDir().resolve("versions/" + PROFILE + "/" + PROFILE + ".json"));

        LaunchException error = assertThrows(LaunchException.class,
                () -> service.prepare(onlineAccount(), new LauncherSettings(), ""));

        assertTrue(error.getMessage().contains("Не найден профиль"), error.getMessage());
    }

    @Test
    void findsNeoForgeProfileWithoutExactFolderName() throws Exception {
        // Папка называется иначе, но внутри NeoForge-профиль для 1.21.1.
        Path exactDir = paths.launcherDir().resolve("versions/" + PROFILE);
        Path altDir = paths.launcherDir().resolve("versions/neoforge-21.1.1-custom");
        Files.move(exactDir, altDir);
        Files.move(altDir.resolve(PROFILE + ".json"), altDir.resolve("neoforge-21.1.1-custom.json"));
        String json = Files.readString(altDir.resolve("neoforge-21.1.1-custom.json"));
        Files.writeString(altDir.resolve("neoforge-21.1.1-custom.json"), json.replace("\"id\": \"NeoForge 1.21.1\"", "\"id\": \"neoforge-21.1.1-custom\""));

        LaunchService.PreparedLaunch prepared = service.prepare(offlineAccount(), new LauncherSettings(), "");

        assertEquals("neoforge-21.1.1-custom", prepared.versionId());
        assertTrue(prepared.command().contains("cpw.mods.bootstraplauncher.BootstrapLauncher"));
    }

    @Test
    void failsWhenAssetsDirectoryIsMissing() throws Exception {
        deleteRecursively(paths.launcherDir().resolve("assets"));

        LaunchException error = assertThrows(LaunchException.class,
                () -> service.prepare(offlineAccount(), new LauncherSettings(), ""));

        assertTrue(error.getMessage().contains("assets"), error.getMessage());
    }

    // ------------------------------------------------------------------
    // Maven-координаты
    // ------------------------------------------------------------------

    @Test
    void convertsMavenCoordinatesToLibraryRelativePaths() {
        assertEquals("org/ow2/asm/asm/9.6/asm-9.6.jar",
                LaunchService.mavenRelative("org.ow2.asm:asm:9.6", null));
        assertEquals("com/example/natives/3.0/natives-3.0-natives-windows.jar",
                LaunchService.mavenRelative("com.example:natives:3.0", "natives-windows"));
        assertEquals("com/example/natives/3.0/natives-3.0-natives-windows.zip",
                LaunchService.mavenRelative("com.example:natives:3.0:natives-linux@zip", "natives-windows"));
        assertEquals("com/example/lib/1.0/lib-1.0.zip",
                LaunchService.mavenRelative("com.example:lib:1.0@zip", null));
        assertEquals("com/example/lib/1.0/lib-1.0-sources.jar",
                LaunchService.mavenRelative("com.example:lib:1.0:sources", null));
        assertEquals(null, LaunchService.mavenRelative("too-short:only2", null));
        assertEquals(null, LaunchService.mavenRelative("", null));
        assertEquals(null, LaunchService.mavenRelative(null, null));
    }

    private static long countRegularFiles(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile).count();
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            for (Path p : stream.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }
}
