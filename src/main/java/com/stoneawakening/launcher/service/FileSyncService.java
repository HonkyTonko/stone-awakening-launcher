package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.model.ManifestFile;
import com.stoneawakening.launcher.model.ServerFilesCache;
import com.stoneawakening.launcher.model.SyncResult;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.Hashes;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;
import java.net.URI;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Синхронизация серверных модов и конфигов по манифесту.
 *
 * <p>Главное правило безопасности: лаунчер работает по строгому белому списку путей из
 * {@code server_files_cache.json}. Он никогда не очищает папки целиком и не трогает файлы,
 * которых нет одновременно в манифесте и в кэше (кроме скачивания новых отсутствующих файлов).
 * Файл, существующий на диске, но отсутствующий в кэше, считается собственностью игрока
 * и не перезаписывается.</p>
 */
public final class FileSyncService {

    /** Корневые папки, файлы в которых лаунчер имеет право сопровождать по манифесту. */
    private static final Set<String> ALLOWED_ROOTS = Set.of(
            "mods", "config", "kubejs", "resourcepacks", "shaderpacks", "defaultconfigs");

    private static final long MAX_DOWNLOAD_BYTES = 1024L * 1024 * 1024; // 1 ГиБ

    private final LauncherPaths paths;
    private final JsonStore json;
    private final NetworkClient network;

    public FileSyncService(LauncherPaths paths, JsonStore json, NetworkClient network) {
        this.paths = paths;
        this.json = json;
        this.network = network;
    }

    @FunctionalInterface
    public interface ProgressListener {
        void onProgress(int done, int total, String currentPath);
    }

    public ServerFilesCache loadCache() {
        Path file = paths.serverFilesCacheFile();
        if (!Files.isRegularFile(file)) {
            return new ServerFilesCache();
        }
        try {
            ServerFilesCache cache = json.read(file, ServerFilesCache.class);
            return cache == null ? new ServerFilesCache() : cache;
        } catch (Exception e) {
            AppLog.warn("server_files_cache.json повреждён, создаю резервную копию: " + e.getMessage());
            try {
                String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
                Path backup = file.resolveSibling("server_files_cache.broken-" + stamp + ".json");
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // Резервная копия — дополнительная страховка.
            }
            return new ServerFilesCache();
        }
    }

    /**
     * Синхронизирует файлы по манифесту. Исключения IOException при загрузке отдельных файлов
     * не прерывают процесс: они попадают в {@link SyncResult#getErrors()}.
     */
    public SyncResult sync(Manifest manifest, ProgressListener listener) throws IOException {
        SyncResult result = new SyncResult();
        Path gameDir = paths.gameDir().toAbsolutePath().normalize();
        Files.createDirectories(gameDir);
        Files.createDirectories(paths.cacheDownloadDir());

        Set<String> oldManaged = sanitizeCache(loadCache(), result);
        Set<String> declaredPaths = new LinkedHashSet<>();
        LinkedHashMap<String, ManifestFile> manifestFiles = parseManifest(manifest, result, declaredPaths);

        // Сколько путей придётся удалить (для прогресса). Если путь указан в манифесте,
        // но его запись оказалась некорректной, существующий файл не удаляется.
        List<String> toRemove = new ArrayList<>();
        for (String path : oldManaged) {
            if (!declaredPaths.contains(path)) {
                toRemove.add(path);
            }
        }
        int total = manifestFiles.size() + toRemove.size();
        int done = 0;
        notify(listener, 0, total, "");

        Set<String> newManaged = new LinkedHashSet<>();
        Set<String> pendingRemovals = new LinkedHashSet<>();

        // 1. Удаляем только устаревшие файлы из белого списка (и их .disabled-варианты для mods/).
        for (String rel : toRemove) {
            Path base = resolveInside(gameDir, rel);
            boolean removedAny = false;
            try {
                if (Files.isRegularFile(base)) {
                    Files.delete(base);
                    removedAny = true;
                    AppLog.info("Удалён устаревший серверный файл: " + rel);
                }
                if (isModJar(rel)) {
                    Path disabled = disabledSibling(base);
                    if (Files.isRegularFile(disabled)) {
                        Files.delete(disabled);
                        removedAny = true;
                        AppLog.info("Удалён устаревший отключённый серверный мод: " + disabled.getFileName());
                    }
                }
                if (removedAny) {
                    result.incRemoved(rel);
                } else {
                    // Файла уже нет — просто убираем из кэша.
                    result.incSkipped(rel);
                }
            } catch (IOException e) {
                // Не смогли удалить — оставляем в кэше, попробуем в следующий раз.
                pendingRemovals.add(rel);
                result.addError("Не удалось удалить устаревший файл " + rel + ": " + e.getMessage());
                AppLog.warn("Не удалось удалить " + rel + ": " + e.getMessage());
            }
            done++;
            notify(listener, done, total, rel);
        }

        // 2. Проверяем и докачиваем файлы манифеста.
        for (Map.Entry<String, ManifestFile> entry : manifestFiles.entrySet()) {
            String rel = entry.getKey();
            ManifestFile mf = entry.getValue();
            Path base = resolveInside(gameDir, rel);
            boolean modJar = isModJar(rel);
            Path disabled = modJar ? disabledSibling(base) : null;
            boolean wasManaged = oldManaged.contains(rel);

            if (wasManaged) {
                // Отключённый игроком серверный мод обновляем прямо в .disabled, сохраняя выбор игрока.
                boolean disabledState = modJar && Files.isRegularFile(disabled) && !Files.isRegularFile(base);
                Path target = disabledState ? disabled : base;
                if (Files.isRegularFile(target) && Hashes.contentMatches(target, mf.getSha256())) {
                    result.incSkipped(rel);
                    newManaged.add(rel);
                } else {
                    try {
                        Path temp = downloadVerified(mf);
                        replaceAtomically(temp, target);
                        result.incUpdated(rel);
                        newManaged.add(rel);
                        AppLog.info("Обновлён серверный файл: " + rel + (disabledState ? " (состояние .disabled сохранено)" : ""));
                    } catch (Exception e) {
                        // Оставляем путь в белом списке, чтобы повторить попытку при следующем запуске.
                        newManaged.add(rel);
                        result.addError("Не удалось обновить " + rel + ": " + e.getMessage());
                        AppLog.warn("Не удалось обновить " + rel + ": " + e.getMessage());
                    }
                }
            } else {
                // Путь не в кэше => любой существующий файл по этому пути принадлежит игроку.
                boolean baseExists = Files.exists(base);
                boolean disabledExists = disabled != null && Files.exists(disabled);
                if (baseExists || disabledExists) {
                    result.incSkipped(rel);
                    if (baseExists && !disabledExists && Hashes.contentMatches(base, mf.getSha256())) {
                        result.addWarning("Файл " + rel + " уже существует и совпадает с манифестом; "
                                + "он не добавлен в кэш лаунчера, так как создан не лаунчером.");
                    } else {
                        result.addWarning("Файл " + rel + " уже существует и не управляется лаунчером — "
                                + "сохранён без изменений (собственность игрока).");
                    }
                } else {
                    try {
                        Path temp = downloadVerified(mf);
                        replaceAtomically(temp, base);
                        result.incDownloaded(rel);
                        newManaged.add(rel);
                        AppLog.info("Скачан новый серверный файл: " + rel);
                    } catch (Exception e) {
                        result.addError("Не удалось скачать " + rel + ": " + e.getMessage());
                        AppLog.warn("Не удалось скачать " + rel + ": " + e.getMessage());
                    }
                }
            }
            done++;
            notify(listener, done, total, rel);
        }

        // Пути, которые остаются в манифесте, но запись о них оказалась некорректной:
        // не удаляем и не перезаписываем уже сопровождаемый файл, сохраняем его в кэше.
        for (String oldPath : oldManaged) {
            if (declaredPaths.contains(oldPath) && !manifestFiles.containsKey(oldPath)) {
                newManaged.add(oldPath);
                result.incSkipped(oldPath);
            }
        }

        // 3. Сохраняем новый белый список: только реально сопровождаемые пути + не удалённые из-за ошибки.
        Set<String> cachePaths = new LinkedHashSet<>(newManaged);
        cachePaths.addAll(pendingRemovals);
        List<String> sorted = new ArrayList<>(cachePaths);
        Collections.sort(sorted);
        String revision = manifest == null || manifest.getFilesRevision() == null
                || manifest.getFilesRevision().isBlank() ? null : manifest.getFilesRevision().trim();
        json.write(paths.serverFilesCacheFile(), new ServerFilesCache(revision, sorted));
        notify(listener, total, total, "");

        AppLog.info("Синхронизация завершена: " + result.summary());
        return result;
    }

    private LinkedHashMap<String, ManifestFile> parseManifest(Manifest manifest, SyncResult result,
                                                               Set<String> declaredPaths) {
        LinkedHashMap<String, ManifestFile> files = new LinkedHashMap<>();
        if (manifest == null) {
            return files;
        }
        for (ManifestFile mf : manifest.getFiles()) {
            if (mf == null) {
                result.addError("Пустая запись в manifest.files");
                continue;
            }
            try {
                String rel = Hashes.normalizeRelativePath(mf.getPath());
                validateAllowedRoot(rel);
                declaredPaths.add(rel);
                validateUrl(mf.getUrl());
                if (!Hashes.isValidSha256(mf.getSha256())) {
                    throw new IllegalArgumentException("sha256 должен состоять из 64 hex-символов");
                }
                if (files.containsKey(rel)) {
                    throw new IllegalArgumentException("дублирующийся путь в манифесте");
                }
                files.put(rel, mf);
            } catch (IllegalArgumentException e) {
                String message = "Некорректная запись манифеста (" + mf.getPath() + "): " + e.getMessage();
                result.addError(message);
                AppLog.warn(message);
            }
        }
        return files;
    }

    private static void validateUrl(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalArgumentException("не указан URL");
        }
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("некорректный URL");
        }
        if (!NetworkClient.isSecureOrLoopbackUrl(url)) {
            throw new IllegalArgumentException("URL должен начинаться с https:// (http разрешён только для localhost)");
        }
    }

    private Set<String> sanitizeCache(ServerFilesCache cache, SyncResult result) {
        Set<String> normalized = new LinkedHashSet<>();
        for (ServerFilesCache.Entry entry : cache.getFiles()) {
            if (entry == null || entry.getPath() == null) {
                continue;
            }
            try {
                String rel = Hashes.normalizeCachePath(entry.getPath());
                validateAllowedRoot(rel);
                normalized.add(rel);
            } catch (IllegalArgumentException e) {
                result.addWarning("Пропущен недопустимый путь в server_files_cache.json: " + entry.getPath());
            }
        }
        return normalized;
    }

    private static void validateAllowedRoot(String rel) {
        int slash = rel.indexOf('/');
        String root = (slash < 0 ? rel : rel.substring(0, slash)).toLowerCase(Locale.ROOT);
        if (!ALLOWED_ROOTS.contains(root)) {
            throw new IllegalArgumentException("папка «" + root + "» не входит в белый список");
        }
    }

    private Path downloadVerified(ManifestFile mf) throws IOException {
        String expected = mf.getSha256().trim().toLowerCase(Locale.ROOT);
        Path objectsDir = paths.cacheDir().resolve("objects");
        Files.createDirectories(objectsDir);
        Path cached = objectsDir.resolve(expected);
        Path temp = paths.cacheDownloadDir().resolve(UUID.randomUUID() + ".part");
        if (Files.isRegularFile(cached) && Hashes.contentMatches(cached, expected)) {
            try {
                Files.copy(cached, temp, StandardCopyOption.REPLACE_EXISTING);
                return temp;
            } catch (IOException e) {
                Files.deleteIfExists(temp);
            }
        }
        IOException last = null;
        for (int attempt = 1; attempt <= 3; attempt++) {
            try {
                Files.deleteIfExists(temp);
                network.downloadToFile(mf.getUrl(), temp, MAX_DOWNLOAD_BYTES, 60);
                if (mf.getSize() > 0 && Files.size(temp) != mf.getSize()) {
                    throw new IOException("Размер не совпадает (ожидалось " + mf.getSize()
                            + " байт, получено " + Files.size(temp) + ")");
                }
                String actual = Hashes.sha256Hex(temp);
                if (!actual.equalsIgnoreCase(expected)) {
                    throw new IOException("SHA-256 не совпадает (ожидалось " + expected
                            + ", получено " + actual + ")");
                }
                Files.createDirectories(objectsDir);
                try {
                    Files.copy(temp, cached, StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                    // кэш объектов — оптимизация, без него синхронизация продолжает работать
                }
                return temp;
            } catch (IOException | RuntimeException e) {
                Files.deleteIfExists(temp);
                last = e instanceof IOException io ? io : new IOException(e.getMessage(), e);
                if (attempt < 3) {
                    try {
                        Thread.sleep(250L * attempt);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new IOException("Загрузка прервана", interrupted);
                    }
                }
            }
        }
        throw last == null ? new IOException("Не удалось скачать " + mf.getPath()) : last;
    }

    private static void replaceAtomically(Path temp, Path target) throws IOException {
        if (target.getParent() != null) {
            Files.createDirectories(target.getParent());
        }
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static Path resolveInside(Path gameDir, String rel) {
        Path resolved = gameDir.resolve(rel).normalize();
        if (!resolved.startsWith(gameDir)) {
            throw new IllegalArgumentException("Путь выходит за пределы папки игры: " + rel);
        }
        return resolved;
    }

    private static Path disabledSibling(Path base) {
        return base.resolveSibling(base.getFileName().toString() + ".disabled");
    }

    private static boolean isModJar(String rel) {
        String lower = rel.toLowerCase(Locale.ROOT);
        return lower.startsWith("mods/") && lower.endsWith(".jar");
    }

    private static void notify(ProgressListener listener, int done, int total, String current) {
        if (listener == null) {
            return;
        }
        try {
            listener.onProgress(done, total, current == null ? "" : current);
        } catch (RuntimeException ignored) {
            // Ошибка слушателя прогресса не должна срывать синхронизацию.
        }
    }
}
