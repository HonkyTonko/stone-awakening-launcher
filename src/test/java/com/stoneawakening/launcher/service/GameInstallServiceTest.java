package com.stoneawakening.launcher.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.LaunchException;
import com.stoneawakening.launcher.model.LauncherSettings;
import com.stoneawakening.launcher.util.Hashes;
import com.stoneawakening.launcher.util.JsonStore;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Сквозная проверка {@link GameInstallService} на локальном HTTP-сервере, имитирующем
 * Mojang и Maven NeoForge, и настоящем Java-процессе фейкового установщика NeoForge.
 */
class GameInstallServiceTest {

    @TempDir
    Path tmp;

    private MockMojang server;
    private LauncherPaths paths;
    private Path gameDir;
    private GameInstallService service;

    private byte[] clientJar;
    private byte[] assetA;
    private byte[] assetB;
    private String hashA;
    private String hashB;

    private static byte[] successfulInstallerJar;
    private static byte[] failingInstallerJar;

    private static final String PROFILE_ID = "neoforge-21.1.269";

    // ------------------------------------------------------------------
    // Фейковые установщики NeoForge
    // ------------------------------------------------------------------

    @BeforeAll
    static void compileFakeInstallers() throws Exception {
        Path work = Files.createTempDirectory("stoneawakening-fake-installer-");
        Path src = work.resolve("src");
        Path classes = work.resolve("classes");
        Files.createDirectories(src);
        Files.createDirectories(classes);
        Path sourceFile = src.resolve("FakeInstaller.java");
        Files.writeString(sourceFile, """
                import java.nio.charset.StandardCharsets;
                import java.nio.file.Files;
                import java.nio.file.Path;
                import java.nio.file.Paths;

                public class FakeInstaller {
                    public static void main(String[] args) throws Exception {
                        if (args.length < 2 || !"--installClient".equals(args[0])) {
                            System.err.println("Usage: --installClient <dir>");
                            System.exit(2);
                        }
                        Path gameDir = Paths.get(args[1]);
                        if (!Files.isRegularFile(gameDir.resolve("launcher_profiles.json"))) {
                            System.out.println("Error: launcher_profiles.json not found in " + gameDir);
                            System.exit(3);
                        }
                        System.out.println("Downloading library from https://maven.neoforged.net/releases/net/neoforged/fake-loader/1.0/fake-loader-1.0.jar");
                        Path lib = gameDir.resolve("libraries").resolve("net/neoforged/fake-loader/1.0/fake-loader-1.0.jar");
                        Files.createDirectories(lib.getParent());
                        Files.writeString(lib, "fake-neoforge-library", StandardCharsets.UTF_8);
                        Path dir = gameDir.resolve("versions").resolve("neoforge-21.1.269");
                        Files.createDirectories(dir);
                        String json = "{\\"id\\": \\"neoforge-21.1.269\\", \\"inheritsFrom\\": \\"1.21.1\\", \\"type\\": \\"release\\", "
                                + "\\"mainClass\\": \\"cpw.mods.bootstraplauncher.BootstrapLauncher\\", "
                                + "\\"libraries\\": [{\\"name\\": \\"net.neoforged:fake-loader:1.0\\", \\"downloads\\": {\\"artifact\\": "
                                + "{\\"path\\": \\"net/neoforged/fake-loader/1.0/fake-loader-1.0.jar\\", \\"url\\": \\"\\", \\"sha1\\": \\"\\", \\"size\\": 21}}}], "
                                + "\\"arguments\\": {\\"jvm\\": [\\"-p\\", \\"${library_directory}/net/neoforged/fake-loader/1.0/fake-loader-1.0.jar\\"], "
                                + "\\"game\\": [\\"--fml.neoForgeVersion\\", \\"21.1.269\\", \\"--fml.mcVersion\\", \\"1.21.1\\"]}}";
                        Files.writeString(dir.resolve("neoforge-21.1.269.json"), json, StandardCharsets.UTF_8);
                        System.out.println("Done: installed neoforge-21.1.269");
                    }
                }
                """, StandardCharsets.UTF_8);

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        assertNotNull(compiler, "Для теста нужен JDK (javac)");
        int code = compiler.run(null, null, null, "-d", classes.toString(), sourceFile.toString());
        assertEquals(0, code, "Фейковый установщик NeoForge должен скомпилироваться");

        successfulInstallerJar = buildJar("FakeInstaller", classes, null);
        // Класс отсутствует в jar: java -jar завершится с ненулевым кодом и текстом ошибки.
        failingInstallerJar = buildJar("MissingInstallerMain", classes, "installer-main-marker");
    }

    private static byte[] buildJar(String mainClass, Path classesDir, String markerEntry) throws IOException {
        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
        manifest.getMainAttributes().put(Attributes.Name.MAIN_CLASS, mainClass);
        java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        try (JarOutputStream out = new JarOutputStream(buffer, manifest)) {
            try (var stream = Files.list(classesDir)) {
                for (Path classFile : stream.filter(Files::isRegularFile).toList()) {
                    out.putNextEntry(new JarEntry(classFile.getFileName().toString()));
                    out.write(Files.readAllBytes(classFile));
                    out.closeEntry();
                }
            }
            if (markerEntry != null) {
                out.putNextEntry(new JarEntry(markerEntry));
                out.write(new byte[]{1, 2, 3});
                out.closeEntry();
            }
        }
        return buffer.toByteArray();
    }

    // ------------------------------------------------------------------
    // Локальный «Mojang + NeoForge Maven»
    // ------------------------------------------------------------------

    private final class MockMojang implements AutoCloseable {
        final HttpServer server;
        final String base;
        final Map<String, byte[]> files = new ConcurrentHashMap<>();
        final Map<String, AtomicInteger> hits = new ConcurrentHashMap<>();

        MockMojang() throws IOException {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", this::handle);
            server.start();
            base = "http://127.0.0.1:" + server.getAddress().getPort();
        }

        private void handle(HttpExchange exchange) throws IOException {
            String path = exchange.getRequestURI().getPath();
            hits.computeIfAbsent(path, k -> new AtomicInteger()).incrementAndGet();
            byte[] body = files.get(path);
            if (body == null) {
                byte[] message = ("not found: " + path).getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(404, message.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(message);
                }
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "application/octet-stream");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        }

        int hitCount(String path) {
            AtomicInteger counter = hits.get(path);
            return counter == null ? 0 : counter.get();
        }

        void resetHits() {
            hits.clear();
        }

        @Override
        public void close() {
            server.stop(0);
        }
    }

    // ------------------------------------------------------------------
    // Подготовка стенда
    // ------------------------------------------------------------------

    @BeforeEach
    void setUp() throws Exception {
        gameDir = tmp.resolve("game");
        paths = LauncherPaths.of(gameDir, gameDir);
        server = new MockMojang();

        clientJar = new byte[4096];
        for (int i = 0; i < clientJar.length; i++) {
            clientJar[i] = (byte) (i * 31 + 7);
        }
        byte[] alpha = "alpha-lib-content".getBytes(StandardCharsets.UTF_8);
        byte[] beta = "beta-lib-content".getBytes(StandardCharsets.UTF_8);
        byte[] fallback = "fallback-lib-content".getBytes(StandardCharsets.UTF_8);
        byte[] otherOs = "other-os-lib-content".getBytes(StandardCharsets.UTF_8);
        assetA = "asset-A-content;".repeat(40).getBytes(StandardCharsets.UTF_8);
        assetB = "asset-B-different-content;".repeat(60).getBytes(StandardCharsets.UTF_8);
        hashA = Hashes.sha1Hex(assetA);
        hashB = Hashes.sha1Hex(assetB);
        byte[] logConfig = "<Configuration status=\"ERROR\"/>\n".getBytes(StandardCharsets.UTF_8);

        String base = server.base;

        // Индекс ресурсов: два уникальных объекта, один из которых встречается дважды.
        JsonObject objects = new JsonObject();
        objects.add("sounds/a.ogg", assetEntry(hashA, assetA.length));
        objects.add("sounds/b.ogg", assetEntry(hashB, assetB.length));
        objects.add("sounds/a_copy.ogg", assetEntry(hashA, assetA.length));
        JsonObject assetIndex = new JsonObject();
        assetIndex.add("objects", objects);
        byte[] assetIndexBytes = assetIndex.toString().getBytes(StandardCharsets.UTF_8);
        server.files.put("/assets/indexes/17.json", assetIndexBytes);
        server.files.put("/assets/" + hashA.substring(0, 2) + "/" + hashA, assetA);
        server.files.put("/assets/" + hashB.substring(0, 2) + "/" + hashB, assetB);
        server.files.put("/log_configs/client-1.12.xml", logConfig);
        server.files.put("/client.jar", clientJar);

        // Библиотеки Minecraft 1.21.1.
        JsonArray libraries = new JsonArray();
        libraries.add(libraryWithArtifact("com.example:alpha:1.0", "com/example/alpha/1.0/alpha-1.0.jar",
                base + "/libraries/com/example/alpha/1.0/alpha-1.0.jar", alpha));
        libraries.add(libraryWithArtifact("com.example:beta:2.0", "com/example/beta/2.0/beta-2.0.jar",
                base + "/libraries/com/example/beta/2.0/beta-2.0.jar", beta));
        server.files.put("/libraries/com/example/alpha/1.0/alpha-1.0.jar", alpha);
        server.files.put("/libraries/com/example/beta/2.0/beta-2.0.jar", beta);

        JsonObject otherOsLib = libraryWithArtifact("com.example:other-os:3.0", "com/example/other-os/3.0/other-os-3.0.jar",
                base + "/libraries/com/example/other-os/3.0/other-os-3.0.jar", otherOs);
        JsonArray rules = new JsonArray();
        JsonObject allowOtherOs = new JsonObject();
        allowOtherOs.addProperty("action", "allow");
        JsonObject os = new JsonObject();
        os.addProperty("name", "plan9");
        allowOtherOs.add("os", os);
        rules.add(allowOtherOs);
        otherOsLib.add("rules", rules);
        libraries.add(otherOsLib);
        server.files.put("/libraries/com/example/other-os/3.0/other-os-3.0.jar", otherOs);

        // Библиотека без downloads — скачивается по запасному адресу librariesBaseUrl/path.
        JsonObject fallbackLib = new JsonObject();
        fallbackLib.addProperty("name", "com.example:fallback:4.0");
        libraries.add(fallbackLib);
        server.files.put("/libraries/com/example/fallback/4.0/fallback-4.0.jar", fallback);

        // JSON версии 1.21.1.
        JsonObject versionJson = new JsonObject();
        versionJson.addProperty("id", "1.21.1");
        versionJson.addProperty("type", "release");
        versionJson.addProperty("mainClass", "net.minecraft.client.main.Main");
        versionJson.addProperty("assets", "17");

        JsonObject assetIndexRef = new JsonObject();
        assetIndexRef.addProperty("id", "17");
        assetIndexRef.addProperty("sha1", Hashes.sha1Hex(assetIndexBytes));
        assetIndexRef.addProperty("size", assetIndexBytes.length);
        assetIndexRef.addProperty("totalSize", assetA.length + assetB.length);
        assetIndexRef.addProperty("url", base + "/assets/indexes/17.json");
        versionJson.add("assetIndex", assetIndexRef);

        JsonObject clientDownload = new JsonObject();
        clientDownload.addProperty("sha1", Hashes.sha1Hex(clientJar));
        clientDownload.addProperty("size", clientJar.length);
        clientDownload.addProperty("url", base + "/client.jar");
        JsonObject downloads = new JsonObject();
        downloads.add("client", clientDownload);
        versionJson.add("downloads", downloads);

        JsonObject logFile = new JsonObject();
        logFile.addProperty("id", "client-1.12.xml");
        logFile.addProperty("sha1", Hashes.sha1Hex(logConfig));
        logFile.addProperty("size", logConfig.length);
        logFile.addProperty("url", base + "/log_configs/client-1.12.xml");
        JsonObject logClient = new JsonObject();
        logClient.add("file", logFile);
        JsonObject logging = new JsonObject();
        logging.add("client", logClient);
        versionJson.add("logging", logging);
        versionJson.add("libraries", libraries);

        JsonArray jvmArgs = new JsonArray();
        jvmArgs.add("-Djava.library.path=${natives_directory}");
        jvmArgs.add("-cp");
        jvmArgs.add("${classpath}");
        JsonArray gameArgs = new JsonArray();
        gameArgs.add("--username");
        gameArgs.add("${auth_player_name}");
        gameArgs.add("--version");
        gameArgs.add("${version_name}");
        JsonObject arguments = new JsonObject();
        arguments.add("jvm", jvmArgs);
        arguments.add("game", gameArgs);
        versionJson.add("arguments", arguments);

        byte[] versionJsonBytes = versionJson.toString().getBytes(StandardCharsets.UTF_8);
        String versionSha1 = Hashes.sha1Hex(versionJsonBytes);
        String versionPath = "/v1/packages/" + versionSha1 + "/1.21.1.json";
        server.files.put(versionPath, versionJsonBytes);

        JsonObject entry = new JsonObject();
        entry.addProperty("id", "1.21.1");
        entry.addProperty("type", "release");
        entry.addProperty("url", base + versionPath);
        entry.addProperty("sha1", versionSha1);
        entry.addProperty("complianceLevel", 1);
        JsonArray versions = new JsonArray();
        versions.add(entry);
        JsonObject manifest = new JsonObject();
        JsonObject latest = new JsonObject();
        latest.addProperty("release", "1.21.1");
        latest.addProperty("snapshot", "1.21.1");
        manifest.add("latest", latest);
        manifest.add("versions", versions);
        server.files.put("/version_manifest_v2.json", manifest.toString().getBytes(StandardCharsets.UTF_8));

        useInstaller(successfulInstallerJar);

        service = new GameInstallService(paths, new NetworkClient(new JsonStore()), new JsonStore(),
                new GameInstallService.Sources("1.21.1",
                        base + "/version_manifest_v2.json",
                        base + "/assets",
                        base + "/libraries",
                        "21.1.269",
                        base + "/neoforge-installer.jar",
                        base + "/neoforge-installer.jar.sha1"));
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    private void useInstaller(byte[] jar) {
        server.files.put("/neoforge-installer.jar", jar);
        server.files.put("/neoforge-installer.jar.sha1",
                (Hashes.sha1Hex(jar) + "  neoforge-21.1.269-installer.jar\n").getBytes(StandardCharsets.UTF_8));
    }

    private static JsonObject assetEntry(String hash, long size) {
        JsonObject entry = new JsonObject();
        entry.addProperty("hash", hash);
        entry.addProperty("size", size);
        return entry;
    }

    private static JsonObject libraryWithArtifact(String name, String relPath, String url, byte[] data) {
        JsonObject artifact = new JsonObject();
        artifact.addProperty("path", relPath);
        artifact.addProperty("sha1", Hashes.sha1Hex(data));
        artifact.addProperty("size", data.length);
        artifact.addProperty("url", url);
        JsonObject downloads = new JsonObject();
        downloads.add("artifact", artifact);
        JsonObject lib = new JsonObject();
        lib.addProperty("name", name);
        lib.add("downloads", downloads);
        return lib;
    }

    private static Account account() {
        return new Account("Alex", "36532b5e-c442-3dbb-a24c-c7e55d0f979a", "tok-qa", "online", "", "", "Alex", false);
    }

    private Path gameFile(String relative) {
        return gameDir.resolve(relative.replace('/', java.io.File.separatorChar));
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            for (Path p : stream.sorted(java.util.Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(p);
            }
        }
    }

    private static long countPartFiles(Path dir) throws IOException {
        try (var stream = Files.walk(dir)) {
            return stream.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().endsWith(".part"))
                    .count();
        }
    }

    // ------------------------------------------------------------------
    // Тесты
    // ------------------------------------------------------------------

    @Test
    void installsMinecraftAndNeoForgeThenLaunchServicePreparesTheVersion() throws Exception {
        List<Double> progress = Collections.synchronizedList(new ArrayList<>());
        List<String> stages = Collections.synchronizedList(new ArrayList<>());
        List<String> details = Collections.synchronizedList(new ArrayList<>());

        GameInstallService.InstallStatus status = service.install((stage, p, detail) -> {
            stages.add(stage);
            progress.add(p);
            details.add(detail);
        });

        // Итоговый статус и файлы
        assertTrue(status.installed(), () -> "missing: " + status.missing());
        assertEquals(PROFILE_ID, status.profileId());
        assertTrue(status.missing().isEmpty());
        assertTrue(Files.isRegularFile(gameFile("versions/1.21.1/1.21.1.json")));
        assertTrue(Files.isRegularFile(gameFile("versions/1.21.1/1.21.1.jar")));
        assertTrue(java.util.Arrays.equals(clientJar, Files.readAllBytes(gameFile("versions/1.21.1/1.21.1.jar"))));
        assertTrue(Files.isRegularFile(gameFile("libraries/com/example/alpha/1.0/alpha-1.0.jar")));
        assertTrue(Files.isRegularFile(gameFile("libraries/com/example/beta/2.0/beta-2.0.jar")));
        assertTrue(Files.isRegularFile(gameFile("libraries/com/example/fallback/4.0/fallback-4.0.jar")));
        assertFalse(Files.exists(gameFile("libraries/com/example/other-os/3.0/other-os-3.0.jar")),
                "Библиотека для другой ОС не скачивается");
        assertTrue(Files.isRegularFile(gameFile("assets/indexes/17.json")));
        assertTrue(Files.isRegularFile(gameFile("assets/objects/" + hashA.substring(0, 2) + "/" + hashA)));
        assertTrue(Files.isRegularFile(gameFile("assets/objects/" + hashB.substring(0, 2) + "/" + hashB)));
        assertTrue(Files.isRegularFile(gameFile("assets/log_configs/client-1.12.xml")));
        assertTrue(Files.isRegularFile(gameFile("cache/downloads/neoforge-21.1.269-installer.jar")));

        // Установщик NeoForge получил launcher_profiles.json и поставил профиль
        assertTrue(Files.isRegularFile(gameFile("launcher_profiles.json")));
        assertTrue(Files.readString(gameFile("launcher_profiles.json")).contains("profiles"));
        assertTrue(Files.isRegularFile(gameFile("versions/" + PROFILE_ID + "/" + PROFILE_ID + ".json")));
        assertTrue(Files.isRegularFile(gameFile("libraries/net/neoforged/fake-loader/1.0/fake-loader-1.0.jar")));
        assertTrue(Files.isRegularFile(gameFile("logs/neoforge-install.log")));
        assertTrue(Files.readString(gameFile("logs/neoforge-install.log")).contains("Done: installed " + PROFILE_ID));

        // Каждый уникальный объект ресурсов скачан один раз (дубликат по имени — нет)
        assertEquals(1, server.hitCount("/assets/" + hashA.substring(0, 2) + "/" + hashA));
        assertEquals(1, server.hitCount("/assets/" + hashB.substring(0, 2) + "/" + hashB));
        assertEquals(0, server.hitCount("/libraries/com/example/other-os/3.0/other-os-3.0.jar"));
        assertEquals(0, countPartFiles(gameDir));

        // Прогресс: не убывает, в пределах 0..1, доходит до 1.0, есть стадия установки NeoForge
        assertFalse(progress.isEmpty());
        double previous = 0.0;
        for (double p : progress) {
            assertTrue(p >= 0.0 && p <= 1.0, "прогресс вне диапазона: " + p);
            assertTrue(p >= previous - 0.001, "прогресс уменьшился: " + previous + " -> " + p);
            previous = p;
        }
        assertEquals(1.0, progress.get(progress.size() - 1), 1e-9);
        assertTrue(stages.stream().anyMatch(s -> s.startsWith("Установка NeoForge")), stages.toString());
        assertTrue(stages.stream().anyMatch(s -> s.startsWith("Загрузка Minecraft 1.21.1")), stages.toString());
        assertTrue(details.stream().anyMatch(d -> d.contains("Загрузка библиотеки NeoForge")),
                "Детали должны показывать строки установщика NeoForge");

        // Повторная проверка и подготовка запуска существующим LaunchService
        assertTrue(service.inspect().installed());
        LaunchService launchService = new LaunchService(paths, new JsonStore());
        LaunchService.PreparedLaunch prepared = launchService.prepare(account(), new LauncherSettings(), "");
        assertEquals(PROFILE_ID, prepared.versionId());
        List<String> command = prepared.command();
        assertTrue(command.contains("cpw.mods.bootstraplauncher.BootstrapLauncher"), command.toString());
        assertTrue(command.contains("--fml.neoForgeVersion"));
        assertTrue(command.contains("21.1.269"));
        int cpIndex = command.indexOf("-cp");
        assertTrue(cpIndex > 0 && cpIndex + 1 < command.size());
        String classpath = command.get(cpIndex + 1);
        assertTrue(classpath.contains("alpha-1.0.jar"), classpath);
        assertTrue(classpath.contains("beta-2.0.jar"), classpath);
        assertTrue(classpath.contains("fallback-4.0.jar"), classpath);
        assertTrue(classpath.contains("fake-loader-1.0.jar"), classpath);
        assertFalse(classpath.contains("1.21.1.jar"), "BootstrapLauncher не получает ванильный client jar в -cp");
        assertFalse(classpath.contains("other-os"), classpath);
        assertEquals(1, command.stream().filter("-p"::equals).count());
    }

    @Test
    void resumesInstallSkippingValidFilesAndRepairingDamagedOnes() throws Exception {
        assertTrue(service.install(null).installed());

        Path assetBPath = gameFile("assets/objects/" + hashB.substring(0, 2) + "/" + hashB);
        Files.delete(assetBPath);
        Files.writeString(gameFile("libraries/com/example/beta/2.0/beta-2.0.jar"), "broken-beta");
        server.resetHits();

        GameInstallService.InstallStatus second = service.install(null);

        assertTrue(second.installed(), () -> "missing: " + second.missing());
        // Клиент, целая библиотека alpha и библиотека без SHA-1 не перекачиваются
        assertEquals(0, server.hitCount("/client.jar"));
        assertEquals(0, server.hitCount("/libraries/com/example/alpha/1.0/alpha-1.0.jar"));
        assertEquals(0, server.hitCount("/libraries/com/example/fallback/4.0/fallback-4.0.jar"));
        // Повреждённая библиотека и удалённый объект ресурсов скачаны заново
        assertEquals(1, server.hitCount("/libraries/com/example/beta/2.0/beta-2.0.jar"));
        assertEquals(1, server.hitCount("/assets/" + hashB.substring(0, 2) + "/" + hashB));
        assertEquals(0, server.hitCount("/assets/" + hashA.substring(0, 2) + "/" + hashA));
        // Установщик уже скачан и проверен по SHA-1 — jar не перекачивается
        assertEquals(0, server.hitCount("/neoforge-installer.jar"));
        assertEquals("beta-lib-content", Files.readString(gameFile("libraries/com/example/beta/2.0/beta-2.0.jar")));
        assertEquals(hashB, Hashes.sha1Hex(assetBPath));
        assertEquals(0, countPartFiles(gameDir));
    }

    @Test
    void rejectsClientWhoseSha1DoesNotMatch() throws Exception {
        byte[] corrupted = clientJar.clone();
        corrupted[0] ^= 0x55;
        server.files.put("/client.jar", corrupted);

        LaunchException error = assertThrows(LaunchException.class, () -> service.install(null));

        assertTrue(error.getMessage().contains("SHA-1"), error.getMessage());
        assertTrue(error.getMessage().contains("клиент 1.21.1"), error.getMessage());
        assertEquals(3, server.hitCount("/client.jar"), "Должно быть 3 попытки загрузки");
        assertFalse(Files.exists(gameFile("versions/1.21.1/1.21.1.jar")), "Повреждённый клиент не сохраняется");
        assertTrue(Files.isRegularFile(gameFile("versions/1.21.1/1.21.1.json")), "JSON версии уже сохранён");
        assertEquals(0, countPartFiles(gameDir));
        assertFalse(service.inspect().installed());
    }

    @Test
    void reportsClearErrorWhenLibraryIsMissingOnServer() throws Exception {
        server.files.remove("/libraries/com/example/beta/2.0/beta-2.0.jar");

        LaunchException error = assertThrows(LaunchException.class, () -> service.install(null));

        assertTrue(error.getMessage().contains("Не удалось скачать"), error.getMessage());
        assertTrue(error.getMessage().contains("beta-2.0.jar"), error.getMessage());
        assertTrue(error.getMessage().contains("404"), error.getMessage());
        assertFalse(Files.exists(gameFile("libraries/com/example/beta/2.0/beta-2.0.jar")));
        assertEquals(0, countPartFiles(gameDir));
        assertFalse(service.inspect().installed());
    }

    @Test
    void failsWithInstallerLogWhenNeoForgeInstallerExitsWithError() throws Exception {
        useInstaller(failingInstallerJar);

        LaunchException error = assertThrows(LaunchException.class, () -> service.install(null));

        assertTrue(error.getMessage().contains("Установщик NeoForge завершился с кодом"), error.getMessage());
        assertTrue(Files.isRegularFile(gameFile("logs/neoforge-install.log")));
        String log = Files.readString(gameFile("logs/neoforge-install.log"));
        assertTrue(log.contains("MissingInstallerMain"), log);
        assertTrue(Files.isRegularFile(gameFile("launcher_profiles.json")));
        // Ванильная часть уже скачана, но профиля NeoForge нет
        assertTrue(Files.isRegularFile(gameFile("versions/1.21.1/1.21.1.jar")));
        assertFalse(Files.exists(gameFile("versions/" + PROFILE_ID)));
        assertFalse(service.inspect().installed());
    }

    @Test
    void inspectDistinguishesQuickAndFullChecks() throws Exception {
        // До установки: нет профиля NeoForge
        GameInstallService.InstallStatus fresh = service.inspect();
        assertFalse(fresh.installed());
        assertTrue(fresh.missingSummary().contains("профиль NeoForge"), fresh.missingSummary());
        assertEquals("", fresh.profileId());

        assertTrue(service.install(null).installed());

        // Пропала библиотека NeoForge и один объект ресурсов
        Path loader = gameFile("libraries/net/neoforged/fake-loader/1.0/fake-loader-1.0.jar");
        Path assetBPath = gameFile("assets/objects/" + hashB.substring(0, 2) + "/" + hashB);
        Files.delete(loader);
        Files.delete(assetBPath);

        GameInstallService.InstallStatus broken = service.inspect();
        assertFalse(broken.installed());
        assertEquals(PROFILE_ID, broken.profileId());
        assertTrue(broken.missingSummary().contains("fake-loader-1.0.jar"), broken.missingSummary());
        assertTrue(broken.missingSummary().contains("assets/objects"), broken.missingSummary());
        assertTrue(broken.missingSummary().contains("1"), broken.missingSummary());

        // Возвращаем библиотеку: быстрая проверка проходит, полная — замечает нехватку ресурсов
        Files.writeString(loader, "fake-neoforge-library");
        assertTrue(service.inspect(false).installed());
        GameInstallService.InstallStatus full = service.inspect(true);
        assertFalse(full.installed());
        assertTrue(full.missingSummary().contains("assets/objects"), full.missingSummary());
        assertFalse(full.missingSummary().contains("fake-loader"), full.missingSummary());

        // Докачка чинит установку
        assertTrue(service.install(null).installed());
        assertEquals(hashB, Hashes.sha1Hex(assetBPath));
        assertTrue(Files.isRegularFile(loader));

        // Удалили всё — снова не установлено
        deleteRecursively(gameDir.resolve("versions"));
        GameInstallService.InstallStatus removed = service.inspect();
        assertFalse(removed.installed());
        assertTrue(removed.missingSummary().contains("профиль NeoForge"), removed.missingSummary());
    }
}
