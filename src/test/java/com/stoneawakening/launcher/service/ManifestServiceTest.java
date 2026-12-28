package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.model.ManifestFile;
import com.stoneawakening.launcher.util.JsonStore;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ManifestServiceTest {

    private HttpServer server;
    private String manifestUrl;
    private String previousManifestUrl;
    private ManifestService service;
    private final AtomicReference<String> body = new AtomicReference<>();
    private final AtomicReference<Integer> status = new AtomicReference<>(200);

    @BeforeEach
    void setUp() throws Exception {
        previousManifestUrl = System.getProperty(AppConfig.PROP_MANIFEST_URL);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            int code = status.get();
            byte[] data = (body.get() == null ? "" : body.get()).getBytes(StandardCharsets.UTF_8);
            if (code == 200) {
                exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
                exchange.sendResponseHeaders(200, data.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(data);
                }
            } else {
                exchange.sendResponseHeaders(code, data.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(data);
                }
            }
        });
        server.start();
        manifestUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/manifest.json";
        System.setProperty(AppConfig.PROP_MANIFEST_URL, manifestUrl);
        service = new ManifestService(new NetworkClient(new JsonStore()), new JsonStore());
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (previousManifestUrl == null) {
            System.clearProperty(AppConfig.PROP_MANIFEST_URL);
        } else {
            System.setProperty(AppConfig.PROP_MANIFEST_URL, previousManifestUrl);
        }
    }

    @Test
    void fetchesAndParsesManifest() throws Exception {
        body.set("""
                {
                  "launcherVersion": "1.2.0",
                  "launcherDownloadUrl": "https://github.com/BlueScreen120/NEW_REPO/releases/download/v1.2.0/StoneAwakening.exe",
                  "files": [
                    {"path": "mods/jei.jar", "url": "https://cdn.example/jei.jar", "sha256": "%s"},
                    {"path": "config/server.toml", "url": "https://cdn.example/server.toml", "sha256": "%s"}
                  ]
                }
                """.formatted("a".repeat(64), "b".repeat(64)));

        Manifest manifest = service.fetchManifest();

        assertEquals("1.2.0", manifest.getLauncherVersion());
        assertTrue(manifest.getLauncherDownloadUrl().endsWith("StoneAwakening.exe"));
        assertEquals(2, manifest.getFiles().size());
        ManifestFile first = manifest.getFiles().get(0);
        assertEquals("mods/jei.jar", first.getPath());
        assertEquals("https://cdn.example/jei.jar", first.getUrl());
        assertEquals("a".repeat(64), first.getSha256());
    }

    @Test
    void handlesManifestWithoutFilesAndDownloadUrl() throws Exception {
        body.set("{\"launcherVersion\":\"1.0.0\"}");

        Manifest manifest = service.fetchManifest();

        assertEquals("1.0.0", manifest.getLauncherVersion());
        assertTrue(manifest.getFiles().isEmpty());
        assertFalse(service.isUpdateAvailable(manifest));
    }

    @Test
    void rejectsManifestWithoutLauncherVersion() {
        body.set("{\"files\": []}");

        IOException error = assertThrows(IOException.class, () -> service.fetchManifest());

        assertTrue(error.getMessage().contains("launcherVersion"), error.getMessage());
    }

    @Test
    void rejectsInvalidJsonAndHttpErrors() {
        body.set("{ broken json");
        IOException invalid = assertThrows(IOException.class, () -> service.fetchManifest());
        assertTrue(invalid.getMessage().contains("некорректный JSON"), invalid.getMessage());

        body.set("null");
        IOException empty = assertThrows(IOException.class, () -> service.fetchManifest());
        assertTrue(empty.getMessage().contains("пуст"), empty.getMessage());

        body.set("<html>Not Found</html>");
        status.set(404);
        IOException http = assertThrows(IOException.class, () -> service.fetchManifest());
        assertTrue(http.getMessage().contains("404"), http.getMessage());
    }

    @Test
    void parsesSchema2Fields() throws Exception {
        body.set("""
                {
                  "schema": 2,
                  "generatedAt": "2026-12-28T18:00:00Z",
                  "launcherVersion": "9.8.7",
                  "launcherDownloadUrl": "https://github.com/BlueScreen120/stone-awakening-launcher/releases/download/v9.8.7/StoneAwakening-Setup-9.8.7.exe",
                  "launcherSha256": "%s",
                  "launcherSize": 31133046,
                  "launcherNotes": "Что нового",
                  "minLauncherVersion": "9.0.0",
                  "filesRevision": "0123456789abcdef",
                  "files": [
                    {"path": "mods/jei.jar", "url": "https://raw.githubusercontent.com/BlueScreen120/stone-awakening-updates/abc/server-files/mods/jei.jar", "sha256": "%s", "size": 1234}
                  ]
                }
                """.formatted("c".repeat(64), "d".repeat(64)));

        Manifest manifest = service.fetchManifest();

        assertEquals(2, manifest.getSchema());
        assertEquals("2026-12-28T18:00:00Z", manifest.getGeneratedAt());
        assertEquals("9.8.7", manifest.getLauncherVersion());
        assertEquals("c".repeat(64), manifest.getLauncherSha256());
        assertEquals(31133046L, manifest.getLauncherSize());
        assertEquals("Что нового", manifest.getLauncherNotes());
        assertEquals("9.0.0", manifest.getMinLauncherVersion());
        assertEquals("0123456789abcdef", manifest.getFilesRevision());
        assertEquals(1234L, manifest.getFiles().get(0).getSize());
    }

    private static String versionWith(int major, int minor, int patch) {
        return major + "." + minor + "." + patch;
    }

    private static int[] currentVersionParts() {
        String[] parts = AppConfig.CURRENT_LAUNCHER_VERSION.split("\\.");
        int[] result = new int[3];
        for (int i = 0; i < 3; i++) {
            if (i < parts.length) {
                try {
                    result[i] = Integer.parseInt(parts[i].replaceAll("[^0-9].*", ""));
                } catch (NumberFormatException ignored) {
                    result[i] = 0;
                }
            }
        }
        return result;
    }

    @Test
    void isUpdateAvailableComparesVersionsNumerically() {
        int[] cur = currentVersionParts();
        assertTrue(service.isUpdateAvailable(new Manifest(versionWith(cur[0], cur[1], cur[2] + 1), null, null)));
        assertTrue(service.isUpdateAvailable(new Manifest(versionWith(cur[0], cur[1] + 1, 0), null, null)));
        assertTrue(service.isUpdateAvailable(new Manifest(versionWith(cur[0] + 1, 0, 0), null, null)));
        assertFalse(service.isUpdateAvailable(new Manifest(versionWith(cur[0], cur[1], cur[2]), null, null)));
        assertFalse(service.isUpdateAvailable(new Manifest("0.0.1", null, null)));
        assertFalse(service.isUpdateAvailable(null));
    }

    @Test
    void isUpdateRequiredComparesMinLauncherVersion() {
        int[] cur = currentVersionParts();
        Manifest newerMin = new Manifest(versionWith(cur[0] + 1, 0, 0), null, null);
        newerMin.setMinLauncherVersion(versionWith(cur[0], cur[1], cur[2] + 1));
        assertTrue(service.isUpdateRequired(newerMin));

        Manifest equalMin = new Manifest(versionWith(cur[0] + 1, 0, 0), null, null);
        equalMin.setMinLauncherVersion(AppConfig.CURRENT_LAUNCHER_VERSION);
        assertFalse(service.isUpdateRequired(equalMin));

        Manifest olderMin = new Manifest(versionWith(cur[0] + 1, 0, 0), null, null);
        olderMin.setMinLauncherVersion("0.0.1");
        assertFalse(service.isUpdateRequired(olderMin));

        Manifest noMin = new Manifest(versionWith(cur[0] + 1, 0, 0), null, null);
        assertFalse(service.isUpdateRequired(noMin));
        assertFalse(service.isUpdateRequired(null));
    }
}
