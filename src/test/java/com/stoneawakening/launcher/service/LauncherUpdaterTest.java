package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.model.Manifest;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LauncherUpdaterTest {

    @TempDir
    Path tmp;

    private HttpServer server;
    private String baseUrl;
    private LauncherUpdater updater;
    private final AtomicReference<byte[]> responseBody = new AtomicReference<>();
    private final AtomicReference<Integer> responseStatus = new AtomicReference<>(200);

    @BeforeEach
    void setUp() throws Exception {
        updater = new LauncherUpdater(new NetworkClient(new JsonStore()));
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            exchange.getRequestBody().readAllBytes();
            byte[] data = responseBody.get();
            int status = responseStatus.get();
            if (data == null) {
                exchange.sendResponseHeaders(404, -1);
                exchange.close();
                return;
            }
            exchange.sendResponseHeaders(status, data.length);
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

    private static byte[] fakeExe(int size) {
        byte[] data = new byte[size];
        data[0] = 'M';
        data[1] = 'Z';
        for (int i = 2; i < size; i++) {
            data[i] = (byte) (i & 0xFF);
        }
        return data;
    }

    private static Manifest manifest(String version, String url, String sha256, long size) {
        Manifest manifest = new Manifest(version, url, List.of());
        manifest.setLauncherSha256(sha256);
        manifest.setLauncherSize(size);
        return manifest;
    }

    @Test
    void buildsSilentInstallerPowerShellScript() {
        String script = LauncherUpdater.buildUpdateScript(
                Path.of("C:\\Temp\\upd\\StoneAwakening-2.0.0.exe"),
                Path.of("C:\\Users\\Player\\AppData\\Roaming\\StoneAwakening\\StoneAwakening.exe"),
                4242L,
                Path.of("C:\\Users\\Player\\AppData\\Roaming\\StoneAwakening\\update.log"));

        assertTrue(script.contains("$pidToWait = 4242"), script);
        assertTrue(script.contains("$installer = 'C:\\Temp\\upd\\StoneAwakening-2.0.0.exe'"), script);
        assertTrue(script.contains(
                "$target = 'C:\\Users\\Player\\AppData\\Roaming\\StoneAwakening\\StoneAwakening.exe'"), script);
        assertTrue(script.contains("$logFile = 'C:\\Users\\Player\\AppData\\Roaming\\StoneAwakening\\update.log'"), script);
        assertTrue(script.contains("Get-Process -Id $pidToWait"), script);
        assertTrue(script.contains("'/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', "
                + "'/CLOSEAPPLICATIONS', '/CURRENTUSER'"), script);
        assertTrue(script.contains("Start-Process -FilePath $installer -ArgumentList $installerArgs -Wait -PassThru"), script);
        assertTrue(script.indexOf("Get-Process -Id $pidToWait") < script.indexOf("Start-Process -FilePath $installer"),
                "Сначала ожидание завершения лаунчера, затем запуск установщика");
        assertTrue(script.indexOf("Start-Process -FilePath $installer") < script.indexOf("Start-Process -FilePath $target"),
                "Сначала установка, затем перезапуск лаунчера");
        assertTrue(script.contains("Remove-Item -LiteralPath $installer"), script);
        assertTrue(script.contains("Remove-Item -LiteralPath $MyInvocation.MyCommand.Path"), script);
        assertTrue(script.contains("Add-Content -LiteralPath $logFile"), script);
    }

    @Test
    void escapesSingleQuotesInPowerShellPaths() {
        String script = LauncherUpdater.buildUpdateScript(
                Path.of("C:\\O'Brien\\upd.exe"),
                Path.of("D:\\Player's Files\\StoneAwakening.exe"),
                7L,
                Path.of("D:\\Player's Files\\update.log"));
        assertTrue(script.contains("$installer = 'C:\\O''Brien\\upd.exe'"), script);
        assertTrue(script.contains("$target = 'D:\\Player''s Files\\StoneAwakening.exe'"), script);
        assertTrue(script.contains("$logFile = 'D:\\Player''s Files\\update.log'"), script);
    }

    @Test
    void rejectsInvalidManifestAndUrls() {
        IOException nullManifest = assertThrows(IOException.class, () -> updater.downloadAndApply(null, null));
        assertTrue(nullManifest.getMessage().contains("Манифест"));

        Manifest noUrl = manifest("2.0.0", "  ", "a".repeat(64), 0);
        IOException emptyUrl = assertThrows(IOException.class, () -> updater.downloadAndApply(noUrl, null));
        assertTrue(emptyUrl.getMessage().contains("launcherDownloadUrl"));

        Manifest ftp = manifest("2.0.0", "ftp://example.org/app.exe", "a".repeat(64), 0);
        IOException badScheme = assertThrows(IOException.class, () -> updater.downloadAndApply(ftp, null));
        assertTrue(badScheme.getMessage().contains("https://"));

        Manifest noSha = new Manifest("2.0.0", baseUrl + "/app.exe", List.of());
        IOException missingSha = assertThrows(IOException.class, () -> updater.downloadAndApply(noSha, null));
        assertTrue(missingSha.getMessage().contains("launcherSha256"), missingSha.getMessage());
    }

    @Test
    void downloadsVerifiedInstallerInDevelopmentMode() throws Exception {
        byte[] exe = fakeExe(4096);
        responseBody.set(exe);
        Manifest manifest = manifest("2.0.0", baseUrl + "/StoneAwakening-Setup-2.0.0.exe",
                Hashes.sha256Hex(exe), exe.length);
        List<String> stages = new ArrayList<>();

        LauncherUpdater.UpdateOutcome outcome = updater.downloadAndApply(manifest,
                (stage, fraction) -> stages.add(stage + "@" + fraction));

        boolean packaged = System.getProperty("jpackage.app-path") != null
                || updater.currentLauncherExe().isPresent();
        if (packaged) {
            // В упакованном приложении обновление применяется скриптом; в тестовом окружении это не запускаем.
            assertTrue(outcome.applied() || !outcome.selfUpdateSupported());
            return;
        }
        assertFalse(outcome.applied());
        assertFalse(outcome.selfUpdateSupported());
        assertEquals("StoneAwakening-2.0.0.exe", outcome.downloadedFile().getFileName().toString());
        assertTrue(Files.exists(outcome.downloadedFile()));
        org.junit.jupiter.api.Assertions.assertArrayEquals(exe, Files.readAllBytes(outcome.downloadedFile()));
        assertTrue(outcome.message().contains("вручную"), outcome.message());
        assertNotNull(stages);
        assertTrue(stages.stream().anyMatch(s -> s.startsWith("Загрузка обновления завершена@0.8")), stages::toString);
        assertTrue(stages.get(stages.size() - 1).endsWith("@1.0"), stages::toString);
        assertTrue(stages.stream().anyMatch(s -> s.startsWith("Скачивание обновления...")), stages::toString);
    }

    @Test
    void rejectsSha256AndSizeMismatch() {
        byte[] exe = fakeExe(4096);
        responseBody.set(exe);

        Manifest wrongHash = manifest("2.0.0", baseUrl + "/app.exe", "0".repeat(64), exe.length);
        IOException hashError = assertThrows(IOException.class, () -> updater.downloadAndApply(wrongHash, null));
        assertTrue(hashError.getMessage().contains("SHA-256"), hashError.getMessage());

        Manifest wrongSize = manifest("2.0.0", baseUrl + "/app.exe", Hashes.sha256Hex(exe), exe.length + 1);
        IOException sizeError = assertThrows(IOException.class, () -> updater.downloadAndApply(wrongSize, null));
        assertTrue(sizeError.getMessage().contains("Размер"), sizeError.getMessage());
    }

    @Test
    void sanitizesVersionInDownloadedFileName() throws Exception {
        byte[] exe = fakeExe(2048);
        responseBody.set(exe);
        Manifest manifest = manifest("../2.0 beta?", baseUrl + "/app.exe", Hashes.sha256Hex(exe), exe.length);

        LauncherUpdater.UpdateOutcome outcome = updater.downloadAndApply(manifest, null);

        String name = outcome.downloadedFile().getFileName().toString();
        assertTrue(name.startsWith("StoneAwakening-"), name);
        assertTrue(name.endsWith(".exe"), name);
        assertFalse(name.contains(".."), name);
        assertFalse(name.contains(" "), name);
        assertFalse(name.contains("?"), name);
        assertEquals(outcome.downloadedFile().getParent().resolve(name), outcome.downloadedFile(),
                "Файл не должен выйти за пределы временной папки");
    }

    @Test
    void blankVersionFallsBackToUpdateName() throws Exception {
        byte[] exe = fakeExe(2048);
        responseBody.set(exe);
        Manifest manifest = manifest("", baseUrl + "/app.exe", Hashes.sha256Hex(exe), exe.length);

        LauncherUpdater.UpdateOutcome outcome = updater.downloadAndApply(manifest, null);

        assertEquals("StoneAwakening-update.exe", outcome.downloadedFile().getFileName().toString());
    }

    @Test
    void rejectsNonExecutableAndTooSmallDownloads() {
        byte[] notExe = "this is not a windows binary but is long enough".repeat(100).getBytes(StandardCharsets.UTF_8);
        responseBody.set(notExe);
        Manifest nonExe = manifest("2.0.0", baseUrl + "/app.exe", Hashes.sha256Hex(notExe), notExe.length);
        IOException notExeError = assertThrows(IOException.class, () -> updater.downloadAndApply(nonExe, null));
        assertTrue(notExeError.getMessage().contains("исполняемым файлом"), notExeError.getMessage());

        byte[] tiny = new byte[]{(byte) 'M', (byte) 'Z', 1, 2};
        responseBody.set(tiny);
        Manifest tooSmall = manifest("2.0.0", baseUrl + "/app.exe", Hashes.sha256Hex(tiny), tiny.length);
        IOException tooSmallError = assertThrows(IOException.class, () -> updater.downloadAndApply(tooSmall, null));
        assertTrue(tooSmallError.getMessage().contains("слишком мал"), tooSmallError.getMessage());

        responseBody.set(null);
        Manifest notFound = manifest("2.0.0", baseUrl + "/app.exe", "a".repeat(64), 0);
        IOException notFoundError = assertThrows(IOException.class, () -> updater.downloadAndApply(notFound, null));
        assertTrue(notFoundError.getMessage().contains("404"), notFoundError.getMessage());
    }

    @Test
    void currentLauncherExeIsNotDetectedUnderPlainJava() {
        if (System.getProperty("jpackage.app-path") == null) {
            assertTrue(updater.currentLauncherExe().isEmpty());
            assertFalse(updater.canSelfUpdate());
        }
    }

    @Test
    void detectsInstalledCopyByUninstallerAndAppFolder() throws Exception {
        Path installDir = tmp.resolve("StoneAwakening");
        Files.createDirectories(installDir.resolve("app"));
        Path exe = installDir.resolve("StoneAwakening.exe");
        Files.writeString(exe, "MZ");
        assertFalse(updater.isInstalledCopy(exe), "Без unins000.exe это portable-копия");
        Files.writeString(installDir.resolve("unins000.exe"), "MZ");
        assertTrue(updater.isInstalledCopy(exe));
    }
}
