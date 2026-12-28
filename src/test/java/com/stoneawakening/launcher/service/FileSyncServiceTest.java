package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.model.ManifestFile;
import com.stoneawakening.launcher.model.ServerFilesCache;
import com.stoneawakening.launcher.model.SyncResult;
import com.stoneawakening.launcher.util.Hashes;
import com.stoneawakening.launcher.util.JsonStore;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FileSyncServiceTest {

    @TempDir
    Path tmp;

    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final Map<String, AtomicInteger> hits = new ConcurrentHashMap<>();
    private HttpServer server;
    private String baseUrl;
    private LauncherPaths paths;
    private JsonStore json;
    private FileSyncService service;

    @BeforeEach
    void setUp() throws Exception {
        Path launcher = tmp.resolve("launcher");
        Files.createDirectories(launcher);
        paths = LauncherPaths.of(launcher, tmp.resolve("game"));
        json = new JsonStore();
        service = new FileSyncService(paths, json, new NetworkClient(json));

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String p = exchange.getRequestURI().getPath();
            hits.computeIfAbsent(p, k -> new AtomicInteger()).incrementAndGet();
            byte[] data = served.get(p);
            if (data == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(data);
            }
        });
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    // ------------------------------------------------------------------
    // Вспомогательные методы
    // ------------------------------------------------------------------

    private ManifestFile entry(String rel, String content) {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        served.put("/" + rel, bytes);
        return new ManifestFile(rel, baseUrl + "/" + rel, Hashes.sha256Hex(bytes), bytes.length);
    }

    private ManifestFile entryWithSha(String rel, String content, String sha256) {
        served.put("/" + rel, content.getBytes(StandardCharsets.UTF_8));
        return new ManifestFile(rel, baseUrl + "/" + rel, sha256);
    }

    private static Manifest manifest(ManifestFile... files) {
        return new Manifest("1.0.0", null, List.of(files));
    }

    private Path game(String rel) {
        return paths.gameDir().resolve(rel);
    }

    private void writeGameFile(String rel, String content) throws IOException {
        Path file = game(rel);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private Set<String> cachePaths() {
        return service.loadCache().pathSet();
    }

    private int hits(String path) {
        AtomicInteger counter = hits.get(path);
        return counter == null ? 0 : counter.get();
    }

    // ------------------------------------------------------------------
    // Тесты
    // ------------------------------------------------------------------

    @Test
    void firstSyncDownloadsNewFilesAndWritesCache() throws Exception {
        Manifest manifest = manifest(
                entry("mods/a.jar", "alpha"),
                entry("config/server.cfg", "server-config"),
                entry("mods/new.jar", "new-mod"));

        SyncResult result = service.sync(manifest, null);

        assertEquals(3, result.getDownloaded());
        assertEquals(0, result.getUpdated());
        assertEquals(0, result.getRemoved());
        assertEquals(0, result.getSkipped());
        assertFalse(result.hasFailures(), () -> "unexpected errors: " + result.getErrors());
        assertEquals("alpha", Files.readString(game("mods/a.jar")));
        assertEquals("server-config", Files.readString(game("config/server.cfg")));
        assertEquals("new-mod", Files.readString(game("mods/new.jar")));
        assertEquals(Set.of("mods/a.jar", "config/server.cfg", "mods/new.jar"), cachePaths());
        // Временные .part-файлы не должны оставаться после синхронизации.
        try (var stream = Files.list(paths.cacheDownloadDir())) {
            assertEquals(0, stream.count());
        }
    }

    @Test
    void repeatedSyncSkipsFilesWithMatchingSha256() throws Exception {
        Manifest manifest = manifest(entry("mods/a.jar", "alpha"), entry("config/server.cfg", "cfg"));
        service.sync(manifest, null);
        int hitsBefore = hits("/mods/a.jar");

        SyncResult second = service.sync(manifest, null);

        assertEquals(0, second.getDownloaded());
        assertEquals(0, second.getUpdated());
        assertEquals(0, second.getRemoved());
        assertEquals(2, second.getSkipped());
        assertFalse(second.hasFailures());
        assertEquals(hitsBefore, hits("/mods/a.jar"), "Совпадающий по SHA-256 файл не должен перекачиваться");
    }

    @Test
    void removesOnlyOutdatedManagedFilesAndProtectsPlayerFiles() throws Exception {
        // Файл игрока, не входящий ни в манифест, ни в кэш.
        writeGameFile("mods/personal.jar", "mine");
        // Устаревший серверный файл из белого списка.
        writeGameFile("mods/old.jar", "old-server-mod");
        // Файл вне разрешённых корней и путь с выходом из папки в кэше — не должны удаляться.
        writeGameFile("saves/world/level.dat", "player-world");
        Path outside = tmp.resolve("escape.jar");
        Files.writeString(outside, "outside");
        json.write(paths.serverFilesCacheFile(), new ServerFilesCache(List.of(
                "mods/old.jar", "saves/world/level.dat", "mods/../../escape.jar")));

        // Файл игрока по пути из манифеста (нет в кэше) — не перезаписывается.
        writeGameFile("mods/conflict.jar", "player-version");
        // Файл, совпадающий с манифестом, но созданный не лаунчером, — не присваивается.
        writeGameFile("config/preexisting.cfg", "same-content");

        Manifest manifest = manifest(
                entry("mods/a.jar", "alpha"),
                entry("mods/conflict.jar", "server-version"),
                entry("config/preexisting.cfg", "same-content"));

        SyncResult result = service.sync(manifest, null);

        // conflict.jar занят игроком, preexisting.cfg не управляется => скачан только a.jar.
        assertEquals(1, result.getDownloaded());
        assertEquals(1, result.getRemoved());
        assertEquals(2, result.getSkipped());
        assertTrue(result.getErrors().isEmpty(), () -> "errors: " + result.getErrors());

        // Файлы игрока не тронуты.
        assertEquals("mine", Files.readString(game("mods/personal.jar")));
        assertEquals("player-version", Files.readString(game("mods/conflict.jar")));
        assertEquals("same-content", Files.readString(game("config/preexisting.cfg")));
        assertEquals("player-world", Files.readString(game("saves/world/level.dat")));
        assertEquals("outside", Files.readString(outside));
        assertEquals("alpha", Files.readString(game("mods/a.jar")));

        // Удалён только устаревший серверный файл.
        assertFalse(Files.exists(game("mods/old.jar")));
        assertEquals(List.of("mods/old.jar"), result.getRemovedPaths());

        // Предупреждения: недопустимые пути в кэше (2), конфликт с файлом игрока, совпадение без кэша.
        assertEquals(4, result.getWarnings().size(), () -> "warnings: " + result.getWarnings());
        assertTrue(result.getWarnings().stream().anyMatch(w -> w.contains("mods/conflict.jar")));
        assertTrue(result.getWarnings().stream().anyMatch(w -> w.contains("config/preexisting.cfg")));

        // Белый список: только реально сопровождаемые файлы.
        assertEquals(Set.of("mods/a.jar"), cachePaths());
    }

    @Test
    void removesDisabledCopyOfOutdatedManagedMod() throws Exception {
        service.sync(manifest(entry("mods/a.jar", "alpha"), entry("mods/keep.jar", "keep")), null);
        // Игрок отключил мод, затем сервер убрал его из манифеста.
        Files.move(game("mods/a.jar"), game("mods/a.jar.disabled"));
        served.put("/mods/keep.jar", "keep".getBytes(StandardCharsets.UTF_8));

        SyncResult result = service.sync(manifest(entry("mods/keep.jar", "keep")), null);

        assertEquals(1, result.getRemoved());
        assertFalse(Files.exists(game("mods/a.jar")));
        assertFalse(Files.exists(game("mods/a.jar.disabled")));
        assertTrue(Files.exists(game("mods/keep.jar")));
        assertEquals(Set.of("mods/keep.jar"), cachePaths());
    }

    @Test
    void updatesManagedModInPlaceWhenDisabledByPlayer() throws Exception {
        service.sync(manifest(entry("mods/m.jar", "v1")), null);
        Files.move(game("mods/m.jar"), game("mods/m.jar.disabled"));

        ManifestFile v2 = entry("mods/m.jar", "v2-new-content");
        SyncResult result = service.sync(manifest(v2), null);

        assertEquals(1, result.getUpdated());
        assertEquals(0, result.getDownloaded());
        assertTrue(result.getErrors().isEmpty());
        assertFalse(Files.exists(game("mods/m.jar")), "Включённая копия не должна появиться");
        assertTrue(Files.exists(game("mods/m.jar.disabled")), "Состояние «отключён» сохраняется");
        assertEquals("v2-new-content", Files.readString(game("mods/m.jar.disabled")));
        assertEquals(Set.of("mods/m.jar"), cachePaths());
    }

    @Test
    void updatesManagedFileWhenContentChanged() throws Exception {
        service.sync(manifest(entry("config/server.cfg", "v1")), null);
        SyncResult result = service.sync(manifest(entry("config/server.cfg", "v2")), null);

        assertEquals(1, result.getUpdated());
        assertEquals("v2", Files.readString(game("config/server.cfg")));
        assertEquals(Set.of("config/server.cfg"), cachePaths());
    }

    @Test
    void sha256MismatchIsReportedAndFileIsNotWritten() throws Exception {
        served.put("/mods/bad.jar", "tampered".getBytes(StandardCharsets.UTF_8));
        ManifestFile bad = new ManifestFile("mods/bad.jar", baseUrl + "/mods/bad.jar", Hashes.sha256Hex("expected".getBytes(StandardCharsets.UTF_8)));

        SyncResult result = service.sync(manifest(bad), null);

        assertTrue(result.hasFailures());
        assertEquals(0, result.getDownloaded());
        assertTrue(result.getErrors().get(0).contains("SHA-256"), () -> result.getErrors().toString());
        assertFalse(Files.exists(game("mods/bad.jar")));
        assertTrue(cachePaths().isEmpty());
        try (var stream = Files.list(paths.cacheDownloadDir())) {
            assertEquals(0, stream.count(), "Временный файл с неверным хешем должен удаляться");
        }
    }

    @Test
    void rejectsTraversalAndDisallowedRootsWithoutTouchingDisk() throws Exception {
        served.put("/evil.txt", "evil".getBytes(StandardCharsets.UTF_8));
        String evilSha = Hashes.sha256Hex("evil".getBytes(StandardCharsets.UTF_8));
        served.put("/ok.jar", "ok".getBytes(StandardCharsets.UTF_8));
        String okSha = Hashes.sha256Hex("ok".getBytes(StandardCharsets.UTF_8));

        List<ManifestFile> files = new ArrayList<>();
        files.add(new ManifestFile("../evil.txt", baseUrl + "/evil.txt", evilSha));
        files.add(new ManifestFile("mods/../../evil2.txt", baseUrl + "/evil.txt", evilSha));
        files.add(new ManifestFile("saves/world/level.dat", baseUrl + "/evil.txt", evilSha));
        files.add(new ManifestFile("mods/evil.jar.disabled", baseUrl + "/evil.txt", evilSha));
        files.add(new ManifestFile("mods/ok.jar", baseUrl + "/ok.jar", okSha));
        files.add(new ManifestFile("mods/no-url.jar", "ftp://example.invalid/x.jar", okSha));
        files.add(new ManifestFile("mods/dup.jar", baseUrl + "/ok.jar", okSha));
        files.add(new ManifestFile("mods/dup.jar", baseUrl + "/ok.jar", okSha));

        // В кэше — недопустимые пути; соответствующие файлы на диске должны остаться.
        writeGameFile("saves/player.dat", "player-data");
        Path escape = tmp.resolve("escape.jar");
        Files.writeString(escape, "outside");
        json.write(paths.serverFilesCacheFile(), new ServerFilesCache(List.of("saves/player.dat", "mods/../../escape.jar")));

        SyncResult result = service.sync(new Manifest("1.0.0", null, files), null);

        assertEquals(2, result.getDownloaded());
        assertEquals("ok", Files.readString(game("mods/ok.jar")));
        assertEquals("ok", Files.readString(game("mods/dup.jar")));
        assertFalse(Files.exists(tmp.resolve("evil.txt")));
        assertFalse(Files.exists(game("evil2.txt")));
        assertFalse(Files.exists(game("saves/world/level.dat")));
        assertFalse(Files.exists(game("mods/evil.jar.disabled")));
        assertFalse(Files.exists(game("mods/no-url.jar")));
        assertEquals("player-data", Files.readString(game("saves/player.dat")));
        assertEquals("outside", Files.readString(escape));
        assertEquals(Set.of("mods/ok.jar", "mods/dup.jar"), cachePaths());
        assertEquals(6, result.getErrors().size(), () -> "errors: " + result.getErrors());
        assertEquals(2, result.getWarnings().size(), () -> "warnings: " + result.getWarnings());
    }

    @Test
    void invalidShaEntryForManagedPathKeepsExistingFileAndCacheEntry() throws Exception {
        service.sync(manifest(entry("mods/good.jar", "v1")), null);

        served.put("/mods/good.jar", "v2".getBytes(StandardCharsets.UTF_8));
        ManifestFile broken = new ManifestFile("mods/good.jar", baseUrl + "/mods/good.jar", "not-a-sha");

        SyncResult result = service.sync(manifest(broken), null);

        assertTrue(result.hasFailures());
        assertEquals("v1", Files.readString(game("mods/good.jar")));
        assertTrue(cachePaths().contains("mods/good.jar"), "Путь остаётся в белом списке до следующей попытки");
    }

    @Test
    void progressListenerReceivesFinalProgress() throws Exception {
        List<String> events = new ArrayList<>();
        service.sync(manifest(entry("mods/a.jar", "a"), entry("config/b.cfg", "b")),
                (done, total, path) -> events.add(done + "/" + total + ":" + path));

        assertEquals("0/2:", events.get(0));
        assertTrue(events.contains("1/2:mods/a.jar") || events.contains("1/2:config/b.cfg"), events::toString);
        assertEquals("2/2:", events.get(events.size() - 1));
    }

    @Test
    void persistsFilesRevisionInCache() throws Exception {
        Manifest manifest = manifest(entry("mods/a.jar", "alpha"));
        manifest.setFilesRevision("rev-2026-12-28");
        service.sync(manifest, null);

        ServerFilesCache cache = service.loadCache();
        assertEquals("rev-2026-12-28", cache.getRevision());
        assertEquals(Set.of("mods/a.jar"), cache.pathSet());
    }

    @Test
    void rejectsSizeMismatchAndRetriesDownload() throws Exception {
        byte[] bytes = "exact-content".getBytes(StandardCharsets.UTF_8);
        served.put("/mods/sized.jar", bytes);
        ManifestFile wrongSize = new ManifestFile("mods/sized.jar", baseUrl + "/mods/sized.jar",
                Hashes.sha256Hex(bytes), bytes.length + 5L);

        SyncResult result = service.sync(manifest(wrongSize), null);

        assertTrue(result.hasFailures());
        assertEquals(0, result.getDownloaded());
        assertTrue(result.getErrors().get(0).contains("Размер"), () -> result.getErrors().toString());
        assertFalse(Files.exists(game("mods/sized.jar")));
        assertEquals(3, hits("/mods/sized.jar"), "Должно быть три попытки скачивания");
    }

    @Test
    void acceptsMatchingSizeAndReusesCachedObjectAcrossSyncs() throws Exception {
        byte[] bytes = "cached-content".getBytes(StandardCharsets.UTF_8);
        served.put("/mods/cached.jar", bytes);
        ManifestFile entry = new ManifestFile("mods/cached.jar", baseUrl + "/mods/cached.jar",
                Hashes.sha256Hex(bytes), bytes.length);

        SyncResult first = service.sync(manifest(entry), null);
        assertTrue(first.getErrors().isEmpty(), () -> first.getErrors().toString());
        assertEquals("cached-content", Files.readString(game("mods/cached.jar")));
        Path object = paths.cacheDir().resolve("objects").resolve(Hashes.sha256Hex(bytes));
        assertTrue(Files.isRegularFile(object), "Скачанный объект должен кэшироваться по SHA-256");

        // Игрок удалил файл, а сервер отдаёт 404: файл восстанавливается из локального кэша объектов.
        Files.delete(game("mods/cached.jar"));
        served.remove("/mods/cached.jar");
        int hitsBefore = hits("/mods/cached.jar");
        SyncResult second = service.sync(manifest(entry), null);

        assertTrue(second.getErrors().isEmpty(), () -> second.getErrors().toString());
        assertEquals(1, second.getUpdated());
        assertEquals(hitsBefore, hits("/mods/cached.jar"), "Повторно скачивать не нужно — объект уже в кэше");
        assertEquals("cached-content", Files.readString(game("mods/cached.jar")));
    }

    @Test
    void rejectsPlainHttpForRemoteHosts() throws Exception {
        byte[] bytes = "x".getBytes(StandardCharsets.UTF_8);
        String sha = Hashes.sha256Hex(bytes);
        ManifestFile insecure = new ManifestFile("mods/x.jar", "http://example.com/mods/x.jar", sha);

        SyncResult result = service.sync(manifest(insecure), null);

        assertTrue(result.hasFailures());
        assertTrue(result.getErrors().get(0).contains("https://"), () -> result.getErrors().toString());
        assertFalse(Files.exists(game("mods/x.jar")));
    }
}
