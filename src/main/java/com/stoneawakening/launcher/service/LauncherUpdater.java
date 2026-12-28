package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.Hashes;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Optional;

/**
 * Автообновление лаунчера через установщик Inno Setup.
 *
 * <p>Поток: скачать установщик во временную папку → проверить SHA-256 и размер из manifest.json →
 * если лаунчер установлен (рядом есть unins000.exe), запустить скрытый PowerShell-скрипт, который
 * дождётся завершения текущего процесса, выполнит тихую установку в папку текущего пользователя
 * и перезапустит лаунчер. В режиме разработки/portable файл остаётся во временной папке.</p>
 */
public final class LauncherUpdater {

    private static final long MAX_LAUNCHER_BYTES = 1024L * 1024 * 1024;

    private final NetworkClient network;

    public LauncherUpdater(NetworkClient network) {
        this.network = network;
    }

    /** Результат подготовки обновления. */
    public record UpdateOutcome(Path downloadedFile, boolean applied, boolean selfUpdateSupported, String message) {
    }

    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(String stage, double fraction);
    }

    /**
     * Путь к текущему .exe, если лаунчер запущен как упакованное приложение.
     * В режиме разработки (java -cp ...) возвращает Optional.empty().
     */
    public Optional<Path> currentLauncherExe() {
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path candidate = Path.of(appPath).toAbsolutePath().normalize();
            if (isWindowsExe(candidate)) {
                return Optional.of(candidate);
            }
        }
        Optional<String> command = ProcessHandle.current().info().command();
        if (command.isPresent()) {
            Path candidate = Path.of(command.get()).toAbsolutePath().normalize();
            String name = candidate.getFileName().toString().toLowerCase(Locale.ROOT);
            if (isWindowsExe(candidate) && !name.equals("java.exe") && !name.equals("javaw.exe")
                    && !name.equals("javac.exe")) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    public boolean canSelfUpdate() {
        Optional<Path> exe = currentLauncherExe();
        return exe.isPresent() && isInstalledCopy(exe.get());
    }

    /**
     * Установленная копия (Inno Setup) — рядом с .exe есть unins000.exe и папка app.
     * Portable-сборка без unins000.exe обновляется вручную через скачанный установщик.
     */
    public boolean isInstalledCopy(Path exe) {
        if (exe == null || exe.getParent() == null) {
            return false;
        }
        Path dir = exe.getParent();
        return Files.isRegularFile(dir.resolve("unins000.exe"))
                && Files.isDirectory(dir.resolve("app"));
    }

    /**
     * Скачивает установщик новой версии, проверяет SHA-256/размер и (если лаунчер установлен)
     * запускает скрипт тихой установки и перезапуска. После успешного запуска скрипта
     * вызывающий код должен немедленно завершить приложение.
     */
    public UpdateOutcome downloadAndApply(Manifest manifest, ProgressListener listener) throws IOException {
        if (manifest == null) {
            throw new IOException("Манифест не загружен");
        }
        String url = manifest.getLauncherDownloadUrl();
        if (url == null || url.isBlank()) {
            throw new IOException("В manifest.json не указан launcherDownloadUrl");
        }
        if (!NetworkClient.isSecureOrLoopbackUrl(url)) {
            throw new IOException("launcherDownloadUrl должен начинаться с https://");
        }
        String expectedSha = manifest.getLauncherSha256() == null ? "" : manifest.getLauncherSha256().trim();
        if (!Hashes.isValidSha256(expectedSha)) {
            throw new IOException("В manifest.json не указан корректный launcherSha256 (64 hex-символа) — "
                    + "обновление не может быть проверено");
        }
        expectedSha = expectedSha.toLowerCase(Locale.ROOT);
        notify(listener, "Подготовка к загрузке обновления...", 0.1);
        Path workDir = Files.createTempDirectory("StoneAwakeningUpdate-");
        String version = sanitizeVersion(manifest.getLauncherVersion());
        Path downloaded = workDir.resolve("StoneAwakening-" + version + ".exe");
        final ProgressListener progressListener = listener;
        final String totalStage = "Скачивание обновления...";
        try {
            network.downloadToFile(url, downloaded, MAX_LAUNCHER_BYTES, 180, (read, total) -> {
                if (total > 0) {
                    double fraction = 0.12 + 0.63 * Math.max(0, Math.min(1, (double) read / (double) total));
                    notify(progressListener, formatProgress(totalStage, read, total), fraction);
                } else {
                    notify(progressListener, totalStage, 0.2);
                }
            });
            verifyWindowsExecutable(downloaded);
            if (manifest.getLauncherSize() > 0 && Files.size(downloaded) != manifest.getLauncherSize()) {
                throw new IOException("Размер установщика не совпадает с manifest.json (ожидалось "
                        + manifest.getLauncherSize() + " байт, получено " + Files.size(downloaded) + ")");
            }
            String actualSha = Hashes.sha256Hex(downloaded);
            if (!actualSha.equalsIgnoreCase(expectedSha)) {
                throw new IOException("SHA-256 установщика не совпадает с manifest.json (ожидалось "
                        + expectedSha + ", получено " + actualSha + ")");
            }
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(downloaded);
            } catch (IOException ignored) {
                // временный файл удалится системой/при следующем обновлении
            }
            if (e instanceof IOException io) {
                throw io;
            }
            throw new IOException(e.getMessage(), e);
        }
        notify(listener, "Загрузка обновления завершена", 0.8);
        AppLog.info("Обновление лаунчера скачано и проверено: " + downloaded);

        Optional<Path> currentExe = currentLauncherExe();
        boolean windows = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
        if (currentExe.isEmpty() || !windows || !isInstalledCopy(currentExe.get())) {
            notify(listener, "Файл обновления готов", 1.0);
            return new UpdateOutcome(downloaded, false, false,
                    "Новая версия скачана во временную папку. Автоматическая установка доступна только "
                            + "для установленного StoneAwakening.exe — установите файл вручную или скачайте "
                            + "установщик заново со страницы релизов.");
        }

        Path targetExe = currentExe.get();
        Path logFile = targetExe.getParent().resolve("update.log");
        Path script = workDir.resolve("apply-update.ps1");
        long pid = ProcessHandle.current().pid();
        Files.writeString(script, buildUpdateScript(downloaded, targetExe, pid, logFile),
                StandardCharsets.UTF_8);
        ProcessBuilder pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
                "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", script.toString());
        pb.directory(workDir.toFile());
        pb.redirectErrorStream(true);
        // Не наследуем потоки: скрипт должен пережить закрытие лаунчера.
        pb.redirectOutput(ProcessBuilder.Redirect.DISCARD);
        pb.redirectError(ProcessBuilder.Redirect.DISCARD);
        pb.start();
        notify(listener, "Лаунчер будет перезапущен...", 1.0);
        AppLog.info("Запущен скрипт обновления " + script + " для " + targetExe);
        return new UpdateOutcome(downloaded, true, true,
                "Обновление установлено. Лаунчер сейчас перезапустится.");
    }

    /**
     * PowerShell-скрипт: ждёт завершения процесса лаунчера, тихо запускает установщик,
     * перезапускает лаунчер и удаляет временные файлы. Виден для тестов.
     */
    public static String buildUpdateScript(Path installer, Path targetExe, long currentPid, Path logFile) {
        String ins = escapePowerShell(installer.toAbsolutePath().toString());
        String target = escapePowerShell(targetExe.toAbsolutePath().toString());
        String log = escapePowerShell(logFile.toAbsolutePath().toString());
        return "$ErrorActionPreference = 'Stop'\r\n"
                + "$pidToWait = " + currentPid + "\r\n"
                + "$installer = '" + ins + "'\r\n"
                + "$target = '" + target + "'\r\n"
                + "$logFile = '" + log + "'\r\n"
                + "function Write-UpdateLog([string]$message) {\r\n"
                + "    try {\r\n"
                + "        $line = (Get-Date).ToString('o') + ' ' + $message\r\n"
                + "        Add-Content -LiteralPath $logFile -Value $line -Encoding UTF8\r\n"
                + "    } catch { }\r\n"
                + "}\r\n"
                + "try {\r\n"
                + "    for ($i = 0; $i -lt 600; $i++) {\r\n"
                + "        if (-not (Get-Process -Id $pidToWait -ErrorAction SilentlyContinue)) { break }\r\n"
                + "        Start-Sleep -Milliseconds 250\r\n"
                + "    }\r\n"
                + "    Write-UpdateLog 'Launcher exited, starting silent installer'\r\n"
                + "    $installerArgs = @('/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', "
                + "'/CLOSEAPPLICATIONS', '/CURRENTUSER')\r\n"
                + "    $proc = Start-Process -FilePath $installer -ArgumentList $installerArgs -Wait -PassThru\r\n"
                + "    Write-UpdateLog ('Installer exit code: ' + $proc.ExitCode)\r\n"
                + "    if (Test-Path -LiteralPath $target) {\r\n"
                + "        Start-Process -FilePath $target\r\n"
                + "    } else {\r\n"
                + "        Write-UpdateLog 'Target executable not found after install'\r\n"
                + "    }\r\n"
                + "} catch {\r\n"
                + "    Write-UpdateLog ('Update failed: ' + $_.Exception.Message)\r\n"
                + "    if (Test-Path -LiteralPath $target) { Start-Process -FilePath $target }\r\n"
                + "} finally {\r\n"
                + "    Remove-Item -LiteralPath $installer -Force -ErrorAction SilentlyContinue\r\n"
                + "    Remove-Item -LiteralPath $MyInvocation.MyCommand.Path -Force -ErrorAction SilentlyContinue\r\n"
                + "}\r\n";
    }

    private static String formatProgress(String stage, long read, long total) {
        if (total <= 0) {
            return stage;
        }
        double readMb = read / (1024.0 * 1024.0);
        double totalMb = total / (1024.0 * 1024.0);
        return String.format(Locale.ROOT, "%s %.1f / %.1f МБ", stage, readMb, totalMb);
    }

    private static void verifyWindowsExecutable(Path file) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) < 1024) {
            throw new IOException("Скачанный файл обновления пуст или слишком мал");
        }
        try (InputStream in = Files.newInputStream(file)) {
            int b0 = in.read();
            int b1 = in.read();
            if (b0 != 'M' || b1 != 'Z') {
                throw new IOException("Файл обновления не является исполняемым файлом Windows (.exe)");
            }
        }
    }

    private static boolean isWindowsExe(Path path) {
        return Files.isRegularFile(path) && path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe");
    }

    private static String sanitizeVersion(String version) {
        if (version == null || version.isBlank()) {
            return "update";
        }
        String cleaned = version.replaceAll("[^A-Za-z0-9._-]", "_");
        cleaned = cleaned.replaceAll("_+", "_").replaceAll("\\.{2,}", ".");
        cleaned = cleaned.replaceAll("^[._-]+", "").replaceAll("[._-]+$", "");
        if (cleaned.isEmpty()) {
            return "update";
        }
        return cleaned.length() > 40 ? cleaned.substring(0, 40) : cleaned;
    }

    private static String escapePowerShell(String value) {
        return value.replace("'", "''");
    }

    private static void notify(ProgressListener listener, String stage, double fraction) {
        if (listener != null) {
            listener.onProgress(stage, fraction);
        }
    }
}
