package com.stoneawakening.launcher.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.LaunchException;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.Hashes;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Проверка и установка версии Minecraft 1.21.1 + NeoForge.
 *
 * <p>Порядок установки:</p>
 * <ol>
 *   <li>список версий Mojang ({@code version_manifest_v2.json}) → JSON и клиент 1.21.1;</li>
 *   <li>библиотеки 1.21.1 по правилам ОС (включая нативные классификаторы старого формата);</li>
 *   <li>индекс ресурсов, конфиг логирования и все объекты {@code assets/objects} (параллельно);</li>
 *   <li>официальный установщик NeoForge для Minecraft 1.21.1 ({@code --installClient}) —
 *       он ставит профиль NeoForge и его библиотеки в те же папки;</li>
 *   <li>итоговая проверка: профиль NeoForge, клиент, все библиотеки и ресурсы на месте.</li>
 * </ol>
 *
 * <p>Все скачанные файлы проверяются по SHA-1 и размеру; уже корректные файлы повторно
 * не загружаются, поэтому прерванную установку можно продолжить.</p>
 */
public final class GameInstallService {

    /** Колбэк прогресса установки (вызывается из фонового потока). */
    public interface ProgressListener {
        void onProgress(String stage, double progress, String detail);
    }

    /** Источники загрузки. По умолчанию — официальные серверы Mojang и Maven NeoForge. */
    public static final class Sources {
        private final String gameVersion;
        private final String manifestUrl;
        private final String resourcesBaseUrl;
        private final String librariesBaseUrl;
        private final String neoforgeVersion;
        private final String neoforgeInstallerUrl;
        private final String neoforgeInstallerSha1Url;

        public Sources(String gameVersion, String manifestUrl, String resourcesBaseUrl, String librariesBaseUrl,
                       String neoforgeVersion, String neoforgeInstallerUrl, String neoforgeInstallerSha1Url) {
            this.gameVersion = gameVersion;
            this.manifestUrl = manifestUrl;
            this.resourcesBaseUrl = resourcesBaseUrl;
            this.librariesBaseUrl = librariesBaseUrl;
            this.neoforgeVersion = neoforgeVersion;
            this.neoforgeInstallerUrl = neoforgeInstallerUrl;
            this.neoforgeInstallerSha1Url = neoforgeInstallerSha1Url;
        }

        public static Sources defaults() {
            return new Sources(AppConfig.GAME_VERSION, AppConfig.MOJANG_VERSION_MANIFEST_URL,
                    AppConfig.MOJANG_RESOURCES_URL, AppConfig.MOJANG_LIBRARIES_URL,
                    AppConfig.NEOFORGE_VERSION, AppConfig.NEOFORGE_INSTALLER_URL,
                    AppConfig.NEOFORGE_INSTALLER_URL + ".sha1");
        }

        public String gameVersion() {
            return gameVersion;
        }

        public String manifestUrl() {
            return manifestUrl;
        }

        public String resourcesBaseUrl() {
            return resourcesBaseUrl;
        }

        public String librariesBaseUrl() {
            return librariesBaseUrl;
        }

        public String neoforgeVersion() {
            return neoforgeVersion;
        }

        public String neoforgeInstallerUrl() {
            return neoforgeInstallerUrl;
        }

        public String neoforgeInstallerSha1Url() {
            return neoforgeInstallerSha1Url;
        }
    }

    /** Результат проверки установленной версии. */
    public static final class InstallStatus {
        private final boolean installed;
        private final String profileId;
        private final List<String> missing;

        InstallStatus(boolean installed, String profileId, List<String> missing) {
            this.installed = installed;
            this.profileId = profileId == null ? "" : profileId;
            this.missing = List.copyOf(missing);
        }

        public boolean installed() {
            return installed;
        }

        /** Идентификатор найденного профиля NeoForge (например, {@code neoforge-21.1.269}). */
        public String profileId() {
            return profileId;
        }

        public List<String> missing() {
            return missing;
        }

        /** Короткое описание нехватки файлов для сообщений об ошибке. */
        public String missingSummary() {
            if (missing.isEmpty()) {
                return "";
            }
            int limit = Math.min(4, missing.size());
            String joined = String.join("; ", missing.subList(0, limit));
            return missing.size() > limit ? joined + "; и ещё " + (missing.size() - limit) : joined;
        }
    }

    private static final int DOWNLOAD_ATTEMPTS = 3;
    private static final int DOWNLOAD_TIMEOUT_SECONDS = 60;
    private static final int ASSET_THREADS = 8;
    private static final int INSTALLER_TIMEOUT_MINUTES = 10;
    private static final long MAX_JSON_BYTES = 16L * 1024 * 1024;
    private static final long MAX_FILE_BYTES = 512L * 1024 * 1024;

    // Диапазоны общего прогресса 0..1 по этапам установки.
    private static final double P_VERSION = 0.03;
    private static final double P_CLIENT = 0.10;
    private static final double P_LIBS = 0.21;
    private static final double P_INDEX = 0.225;
    private static final double P_ASSETS = 0.71;
    private static final double P_NEOFORGE_DOWNLOAD = 0.74;
    private static final double P_NEOFORGE_RUN = 0.95;

    private final LauncherPaths paths;
    private final NetworkClient network;
    private final JsonStore json;
    private final Sources sources;

    public GameInstallService(LauncherPaths paths, NetworkClient network, JsonStore json) {
        this(paths, network, json, Sources.defaults());
    }

    public GameInstallService(LauncherPaths paths, NetworkClient network, JsonStore json, Sources sources) {
        this.paths = paths;
        this.network = network;
        this.json = json;
        this.sources = sources == null ? Sources.defaults() : sources;
    }

    public Sources sources() {
        return sources;
    }

    /** Полная проверка: профиль, клиент, библиотеки, индекс и все объекты ресурсов. */
    public InstallStatus inspect() {
        return inspect(true);
    }

    /**
     * Проверка установленной версии.
     *
     * @param checkAssetObjects проверять ли наличие каждого объекта в assets/objects
     *                          (false — быстрая проверка только по индексу ресурсов)
     */
    public InstallStatus inspect(boolean checkAssetObjects) {
        List<String> missing = new ArrayList<>();
        LaunchService locator = new LaunchService(paths, json);
        LaunchService.FoundVersion found;
        try {
            found = locator.findTargetVersion();
        } catch (LaunchException e) {
            missing.add("профиль NeoForge для Minecraft " + sources.gameVersion);
            return new InstallStatus(false, "", missing);
        }

        String profileId = found.folderName;
        List<String> chainIds = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();
        LinkedHashSet<String> libraryRelPaths = new LinkedHashSet<>();
        String assetsIndexId = "";
        LaunchService.RuleContext ctx = LaunchService.RuleContext.current();
        LaunchService.FoundVersion cursor = found;
        int depth = 0;
        while (cursor != null) {
            if (++depth > 12) {
                missing.add("слишком глубокая цепочка наследования профилей");
                break;
            }
            JsonObject obj;
            try {
                obj = locator.readJsonObject(cursor.jsonFile);
            } catch (LaunchException e) {
                missing.add("корректный JSON профиля " + cursor.folderName);
                break;
            }
            String id = firstNonBlank(string(obj, "id"), cursor.folderName);
            if (!seenIds.add(id.toLowerCase(Locale.ROOT))) {
                missing.add("циклическое наследование профилей вокруг " + id);
                break;
            }
            if (depth == 1) {
                profileId = id;
            }
            addIfAbsent(chainIds, id);
            addIfAbsent(chainIds, cursor.folderName);

            if (obj.has("assetIndex") && obj.get("assetIndex").isJsonObject()) {
                String indexId = string(obj.getAsJsonObject("assetIndex"), "id");
                if (!indexId.isBlank()) {
                    assetsIndexId = indexId;
                }
            }
            if (obj.has("libraries") && obj.get("libraries").isJsonArray()) {
                for (JsonElement element : obj.getAsJsonArray("libraries")) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject lib = element.getAsJsonObject();
                    if (!LaunchService.rulesAllow(lib, ctx)) {
                        continue;
                    }
                    addLibraryRel(libraryRelPaths, LaunchService.artifactPath(lib));
                    addLibraryRel(libraryRelPaths, LaunchService.nativePath(lib, ctx));
                }
            }
            String parent = string(obj, "inheritsFrom");
            if (parent.isBlank()) {
                break;
            }
            cursor = locator.findVersionById(parent);
            if (cursor == null) {
                missing.add("профиль " + parent + " (versions/" + parent + "/" + parent + ".json)");
                break;
            }
        }

        List<String> missingLibs = new ArrayList<>();
        for (String rel : libraryRelPaths) {
            if (libraryFile(rel) == null) {
                missingLibs.add(rel);
            }
        }
        if (!missingLibs.isEmpty()) {
            int shown = Math.min(3, missingLibs.size());
            missing.add("библиотеки (" + missingLibs.size() + "): " + String.join(", ", missingLibs.subList(0, shown))
                    + (missingLibs.size() > shown ? " и ещё " + (missingLibs.size() - shown) : ""));
        }
        if (locator.findClientJar(chainIds) == null) {
            missing.add("versions/" + sources.gameVersion + "/" + sources.gameVersion + ".jar");
        }

        if (assetsIndexId.isBlank()) {
            missing.add("индекс ресурсов Minecraft (assetIndex)");
        } else {
            Path assetsRoot = findAssetsRootWithIndex(assetsIndexId);
            if (assetsRoot == null) {
                missing.add("assets/indexes/" + assetsIndexId + ".json");
            } else if (checkAssetObjects) {
                int missingObjects = countMissingAssetObjects(assetsRoot, assetsIndexId);
                if (missingObjects > 0) {
                    missing.add("ресурсы assets/objects: отсутствует файлов — " + missingObjects);
                }
            }
        }
        return new InstallStatus(missing.isEmpty(), profileId, missing);
    }

    /**
     * Устанавливает Minecraft 1.21.1 и NeoForge в папки лаунчера. Уже корректные файлы
     * пропускаются, поэтому метод можно безопасно вызывать повторно после сбоя.
     */
    public InstallStatus install(ProgressListener listener) throws LaunchException {
        ProgressReporter reporter = new ProgressReporter(listener);
        Path versionsDir = paths.versionsDir();
        Path librariesDir = paths.librariesDir();
        Path assetsDir = paths.assetsDir();
        try {
            Files.createDirectories(versionsDir);
            Files.createDirectories(librariesDir);
            Files.createDirectories(assetsDir.resolve("indexes"));
            Files.createDirectories(assetsDir.resolve("objects"));
            Files.createDirectories(paths.logsDir());
            Files.createDirectories(paths.cacheDownloadDir());
        } catch (IOException e) {
            throw new LaunchException("Не удалось создать папки для установки: " + e.getMessage(), e);
        }

        String gameVersion = sources.gameVersion;
        String loadingStage = "Загрузка Minecraft " + gameVersion + "...";
        reporter.report(loadingStage, 0.005, "Получаем список версий Mojang", true);

        // 1. Список версий Mojang → ссылка и SHA-1 на JSON версии.
        JsonObject manifest = parseJsonObject(fetchBytes(sources.manifestUrl, "", MAX_JSON_BYTES, "version_manifest_v2.json"),
                "version_manifest_v2.json");
        VersionEntry entry = findVersionEntry(manifest, gameVersion);
        if (entry == null) {
            throw new LaunchException("В списке версий Mojang не найдена версия " + gameVersion);
        }
        reporter.report(loadingStage, 0.015, "Скачиваем описание версии " + gameVersion, false);

        // 2. JSON версии 1.21.1 → versions/1.21.1/1.21.1.json.
        byte[] versionJsonBytes = fetchBytes(entry.url, entry.sha1, MAX_JSON_BYTES, gameVersion + ".json");
        JsonObject versionJson = parseJsonObject(versionJsonBytes, gameVersion + ".json");
        Path versionDir = versionsDir.resolve(gameVersion);
        Path versionJsonFile = versionDir.resolve(gameVersion + ".json");
        try {
            Files.createDirectories(versionDir);
            writeAtomically(versionJsonFile, versionJsonBytes);
        } catch (IOException e) {
            throw new LaunchException("Не удалось сохранить " + versionJsonFile + ": " + e.getMessage(), e);
        }

        // 3. Клиентский jar → versions/1.21.1/1.21.1.jar.
        JsonObject downloads = objectOrNull(versionJson, "downloads");
        JsonObject client = downloads == null ? null : objectOrNull(downloads, "client");
        if (client == null || string(client, "url").isBlank()) {
            throw new LaunchException("В JSON версии " + gameVersion + " нет данных о клиентском jar");
        }
        long clientSize = longValue(client, "size", -1);
        String clientSha1 = string(client, "sha1");
        DownloadTask clientTask = new DownloadTask("клиент " + gameVersion + " (" + formatMb(clientSize) + ")",
                string(client, "url"), versionDir.resolve(gameVersion + ".jar"), clientSha1, clientSize,
                maxBytesFor(clientSize));
        reporter.report(loadingStage, P_VERSION, "Скачиваем клиент " + gameVersion + " (" + formatMb(clientSize) + ")", true);
        ensureFileChecked(clientTask);
        reporter.report(loadingStage, P_CLIENT, "Клиент " + gameVersion + " готов", true);

        // 4. Библиотеки 1.21.1 (с учётом правил ОС и нативных классификаторов).
        Map<String, DownloadTask> libraryTasks = new LinkedHashMap<>();
        collectLibraryTasks(versionJson, librariesDir, libraryTasks);
        List<DownloadTask> libraries = new ArrayList<>(libraryTasks.values());
        long librariesBytes = 0;
        for (DownloadTask task : libraries) {
            librariesBytes += Math.max(0, task.size);
        }
        reporter.report(loadingStage, P_CLIENT, "Библиотеки Minecraft: " + libraries.size()
                + (librariesBytes > 0 ? " (" + formatMb(librariesBytes) + ")" : ""), true);
        downloadSequential(libraries, librariesDir, loadingStage, P_CLIENT, P_LIBS - P_CLIENT,
                "Библиотеки", reporter);

        // 5. Индекс ресурсов, конфиг логирования и объекты assets/objects.
        JsonObject assetIndex = objectOrNull(versionJson, "assetIndex");
        if (assetIndex == null || string(assetIndex, "id").isBlank() || string(assetIndex, "url").isBlank()) {
            throw new LaunchException("В JSON версии " + gameVersion + " нет данных об индексе ресурсов");
        }
        String assetIndexId = string(assetIndex, "id");
        String safeIndexId = normalizeFileName(assetIndexId, "assetIndex");
        reporter.report(loadingStage, P_LIBS, "Скачиваем индекс ресурсов " + assetIndexId, true);
        byte[] assetIndexBytes = fetchBytes(string(assetIndex, "url"), string(assetIndex, "sha1"),
                MAX_JSON_BYTES, "assets/indexes/" + assetIndexId + ".json");
        JsonObject assetIndexJson = parseJsonObject(assetIndexBytes, "assets/indexes/" + assetIndexId + ".json");
        try {
            writeAtomically(assetsDir.resolve("indexes").resolve(safeIndexId + ".json"), assetIndexBytes);
        } catch (IOException e) {
            throw new LaunchException("Не удалось сохранить индекс ресурсов: " + e.getMessage(), e);
        }
        downloadLoggingConfig(versionJson, assetsDir, reporter);
        double assetsStart = Math.min(P_ASSETS - 0.01, P_INDEX + 0.005);
        reporter.report(loadingStage, assetsStart, "Ресурсы Minecraft: подготовка списка файлов", true);
        downloadAssetObjects(assetsDir, assetIndexJson, loadingStage, assetsStart, P_ASSETS - assetsStart, reporter);

        // 6. Установщик NeoForge для 1.21.1 + запуск --installClient.
        String neoForgeStage = "Установка NeoForge " + sources.neoforgeVersion + "...";
        reporter.report(neoForgeStage, P_ASSETS, "Скачиваем установщик NeoForge " + sources.neoforgeVersion, true);
        Path installerJar = downloadNeoForgeInstaller();
        reporter.report(neoForgeStage, P_NEOFORGE_DOWNLOAD, "Установщик NeoForge загружен", true);
        runNeoForgeInstaller(installerJar, neoForgeStage, P_NEOFORGE_DOWNLOAD, P_NEOFORGE_RUN, reporter);

        // 7. Итоговая проверка установленного.
        reporter.report("Проверка установки...", 0.97, "Проверяем профиль NeoForge, библиотеки и ресурсы", true);
        InstallStatus status = inspect(true);
        if (!status.installed()) {
            throw new LaunchException("Установка завершена, но файлы версии неполные: " + status.missingSummary());
        }
        reporter.report("Готово", 1.0, "Minecraft " + gameVersion + " и NeoForge " + sources.neoforgeVersion + " установлены", true);
        AppLog.info("Установка завершена: Minecraft " + gameVersion + " + NeoForge " + sources.neoforgeVersion
                + " (профиль " + status.profileId() + ")");
        return status;
    }

    // ------------------------------------------------------------------
    // Проверка установленного
    // ------------------------------------------------------------------

    private static void addIfAbsent(List<String> list, String value) {
        if (value != null && !value.isBlank() && !list.contains(value)) {
            list.add(value);
        }
    }

    private static void addLibraryRel(Set<String> relPaths, String rel) {
        if (rel == null || rel.isBlank()) {
            return;
        }
        String clean = rel.trim().replace('\\', '/');
        if (!clean.isEmpty() && !clean.startsWith("/") && !clean.contains("..")) {
            relPaths.add(clean);
        }
    }

    private Path libraryFile(String rel) {
        String clean = rel.replace('\\', '/');
        for (Path candidate : paths.librariesCandidates()) {
            Path dir = candidate.toAbsolutePath().normalize();
            Path file = dir.resolve(clean).normalize();
            if (file.startsWith(dir) && Files.isRegularFile(file)) {
                return file;
            }
        }
        return null;
    }

    private Path findAssetsRootWithIndex(String indexId) {
        for (Path candidate : paths.assetsCandidates()) {
            Path dir = candidate.toAbsolutePath().normalize();
            if (Files.isRegularFile(dir.resolve("indexes").resolve(indexId + ".json"))) {
                return dir;
            }
        }
        return null;
    }

    private static int countMissingAssetObjects(Path assetsRoot, String indexId) {
        try {
            String raw = Files.readString(assetsRoot.resolve("indexes").resolve(indexId + ".json"), StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) {
                return 1;
            }
            JsonObject objects = objectOrNull(parsed.getAsJsonObject(), "objects");
            if (objects == null) {
                return 1;
            }
            Set<String> seen = new HashSet<>();
            int missing = 0;
            for (Map.Entry<String, JsonElement> e : objects.entrySet()) {
                if (!e.getValue().isJsonObject()) {
                    continue;
                }
                String hash = string(e.getValue().getAsJsonObject(), "hash").toLowerCase(Locale.ROOT);
                if (!Hashes.isValidSha1(hash) || !seen.add(hash)) {
                    continue;
                }
                Path file = assetsRoot.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
                if (!Files.isRegularFile(file)) {
                    missing++;
                }
            }
            return missing;
        } catch (Exception e) {
            return 1;
        }
    }

    // ------------------------------------------------------------------
    // Этапы установки
    // ------------------------------------------------------------------

    private static final class VersionEntry {
        final String url;
        final String sha1;

        VersionEntry(String url, String sha1) {
            this.url = url;
            this.sha1 = sha1;
        }
    }

    private static VersionEntry findVersionEntry(JsonObject manifest, String version) {
        JsonElement versionsEl = manifest.get("versions");
        if (versionsEl == null || !versionsEl.isJsonArray()) {
            return null;
        }
        for (JsonElement element : versionsEl.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject obj = element.getAsJsonObject();
            if (version.equals(string(obj, "id"))) {
                String url = string(obj, "url");
                if (url.isBlank()) {
                    return null;
                }
                return new VersionEntry(url, string(obj, "sha1"));
            }
        }
        return null;
    }

    private void collectLibraryTasks(JsonObject versionJson, Path librariesDir, Map<String, DownloadTask> tasks)
            throws LaunchException {
        JsonElement libsEl = versionJson.get("libraries");
        if (libsEl == null || !libsEl.isJsonArray()) {
            return;
        }
        LaunchService.RuleContext ctx = LaunchService.RuleContext.current();
        for (JsonElement element : libsEl.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject lib = element.getAsJsonObject();
            if (!LaunchService.rulesAllow(lib, ctx)) {
                continue;
            }
            JsonObject downloads = objectOrNull(lib, "downloads");
            String artifactRel = LaunchService.artifactPath(lib);
            if (artifactRel != null && !artifactRel.isBlank()) {
                JsonObject artifact = downloads == null ? null : objectOrNull(downloads, "artifact");
                addLibraryTask(tasks, librariesDir, artifactRel, artifact);
            }
            String nativeRel = LaunchService.nativePath(lib, ctx);
            if (nativeRel != null && !nativeRel.isBlank()) {
                JsonObject classifierInfo = null;
                JsonObject classifiers = downloads == null ? null : objectOrNull(downloads, "classifiers");
                if (classifiers != null) {
                    for (String key : classifiers.keySet()) {
                        if (classifiers.get(key).isJsonObject()) {
                            JsonObject info = classifiers.getAsJsonObject(key);
                            if (nativeRel.equals(string(info, "path"))) {
                                classifierInfo = info;
                                break;
                            }
                        }
                    }
                }
                addLibraryTask(tasks, librariesDir, nativeRel, classifierInfo);
            }
        }
    }

    private void addLibraryTask(Map<String, DownloadTask> tasks, Path librariesDir, String rel, JsonObject info)
            throws LaunchException {
        String clean = normalizeRelativePath(rel);
        Path dest = librariesDir.resolve(clean).normalize();
        if (!dest.startsWith(librariesDir.normalize())) {
            throw new LaunchException("Подозрительный путь библиотеки: " + rel);
        }
        if (tasks.containsKey(clean)) {
            return;
        }
        String url = info == null ? "" : string(info, "url");
        if (url.isBlank()) {
            url = trimTrailingSlash(sources.librariesBaseUrl) + "/" + clean;
        }
        String sha1 = info == null ? "" : string(info, "sha1");
        long size = info == null ? -1 : longValue(info, "size", -1);
        tasks.put(clean, new DownloadTask(dest.getFileName().toString(), url, dest, sha1, size, maxBytesFor(size)));
    }

    private void downloadLoggingConfig(JsonObject versionJson, Path assetsDir, ProgressReporter reporter)
            throws LaunchException {
        JsonObject logging = objectOrNull(versionJson, "logging");
        JsonObject clientLogging = logging == null ? null : objectOrNull(logging, "client");
        JsonObject file = clientLogging == null ? null : objectOrNull(clientLogging, "file");
        if (file == null) {
            return;
        }
        String id = string(file, "id");
        String url = string(file, "url");
        if (id.isBlank() || url.isBlank()) {
            return;
        }
        String safeId = normalizeFileName(id, "logging file");
        long size = longValue(file, "size", -1);
        DownloadTask task = new DownloadTask("конфиг логирования " + safeId, url,
                assetsDir.resolve("log_configs").resolve(safeId), string(file, "sha1"), size, maxBytesFor(size));
        reporter.report("Загрузка Minecraft " + sources.gameVersion + "...", P_INDEX, "Конфиг логирования " + safeId, true);
        ensureFileChecked(task);
    }

    private Path downloadNeoForgeInstaller() throws LaunchException {
        Path dest = paths.cacheDownloadDir().resolve("neoforge-" + sources.neoforgeVersion + "-installer.jar");
        String sha1 = "";
        try {
            String raw = network.getString(sources.neoforgeInstallerSha1Url, 4096, 30);
            String token = raw == null ? "" : raw.trim().split("\\s+")[0];
            if (Hashes.isValidSha1(token)) {
                sha1 = token;
            } else {
                AppLog.warn("Не удалось разобрать SHA-1 установщика NeoForge: " + raw);
            }
        } catch (IOException e) {
            AppLog.warn("Не удалось получить SHA-1 установщика NeoForge: " + e.getMessage());
        }
        DownloadTask task = new DownloadTask("установщик NeoForge " + sources.neoforgeVersion,
                sources.neoforgeInstallerUrl, dest, sha1, -1, MAX_FILE_BYTES);
        ensureFileChecked(task);
        return dest;
    }

    private void runNeoForgeInstaller(Path installerJar, String stage, double base, double span,
                                      ProgressReporter reporter) throws LaunchException {
        Path javaExecutable = paths.findJavaExecutable();
        if (!Files.isRegularFile(javaExecutable)) {
            throw new LaunchException("Не найден исполняемый файл Java для запуска установщика NeoForge: "
                    + javaExecutable + ". Установите Java 21 или добавьте папку runtime с java.exe рядом с лаунчером.");
        }
        Path gameDir = paths.gameDir();
        Path launcherProfiles = gameDir.resolve("launcher_profiles.json");
        try {
            Files.createDirectories(gameDir);
            Files.createDirectories(paths.logsDir());
            if (!Files.isRegularFile(launcherProfiles)) {
                Files.writeString(launcherProfiles, "{\n  \"profiles\": {}\n}\n", StandardCharsets.UTF_8);
            }
        } catch (IOException e) {
            throw new LaunchException("Не удалось подготовить папку для установщика NeoForge: " + e.getMessage(), e);
        }
        Path installerLog = paths.logsDir().resolve("neoforge-install.log");
        List<String> command = List.of(javaExecutable.toString(), "-Djava.awt.headless=true", "-jar",
                installerJar.toAbsolutePath().toString(), "--installClient", gameDir.toAbsolutePath().toString());
        Process process;
        try {
            ProcessBuilder builder = new ProcessBuilder(command);
            builder.directory(paths.logsDir().toFile());
            builder.redirectErrorStream(true);
            process = builder.start();
        } catch (IOException e) {
            throw new LaunchException("Не удалось запустить установщик NeoForge: " + e.getMessage(), e);
        }
        reporter.report(stage, base + 0.01, "Установщик NeoForge запущен", true);

        List<String> logBuffer = new ArrayList<>();
        List<String> tail = new ArrayList<>();
        final double runStart = base + 0.02;
        final double runEnd = base + span - 0.02;
        Thread reader = new Thread(() -> {
            double progress = runStart;
            String detail = "Установщик NeoForge работает...";
            int lineCount = 0;
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    logBuffer.add(line);
                    if (tail.size() >= 40) {
                        tail.remove(0);
                    }
                    tail.add(line);
                    lineCount++;
                    String described = describeInstallerLine(line);
                    if (described != null) {
                        detail = described;
                    } else if (lineCount % 5 == 0) {
                        progress = Math.min(runEnd, progress + 0.0015);
                    }
                    reporter.report(stage, progress, detail, false);
                }
            } catch (IOException ignored) {
                // процесс завершился и закрыл поток вывода
            }
            try {
                Files.write(installerLog, logBuffer, StandardCharsets.UTF_8);
            } catch (IOException e) {
                AppLog.warn("Не удалось сохранить лог установщика NeoForge: " + e.getMessage());
            }
        }, "stoneawakening-neoforge-install");
        reader.setDaemon(true);
        reader.start();

        boolean finished;
        try {
            finished = process.waitFor(INSTALLER_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            throw new LaunchException("Установка NeoForge прервана");
        }
        if (!finished) {
            process.destroyForcibly();
            throw new LaunchException("Установщик NeoForge не завершился за " + INSTALLER_TIMEOUT_MINUTES
                    + " минут. Подробности в " + installerLog);
        }
        int exitCode = process.exitValue();
        try {
            reader.join(4000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        AppLog.info("Установщик NeoForge завершился с кодом " + exitCode + ", лог: " + installerLog);
        if (exitCode != 0) {
            throw new LaunchException("Установщик NeoForge завершился с кодом " + exitCode
                    + lastLinesSuffix(tail) + ". Подробности в " + installerLog);
        }
    }

    private static String describeInstallerLine(String line) {
        if (line == null) {
            return null;
        }
        String trimmed = line.trim();
        if (trimmed.startsWith("Downloading library from ")) {
            String url = trimmed.substring("Downloading library from ".length()).trim();
            int slash = url.lastIndexOf('/');
            String name = slash >= 0 ? url.substring(slash + 1) : url;
            return "Загрузка библиотеки NeoForge: " + name;
        }
        if (trimmed.startsWith("Extracting json")) {
            return "Подготовка файлов NeoForge...";
        }
        if (trimmed.startsWith("Processor:") || trimmed.startsWith("Applying:")) {
            return "Применение патчей NeoForge...";
        }
        if (trimmed.startsWith("Done:") || trimmed.startsWith("Successfully")) {
            return "Завершение установки NeoForge...";
        }
        return null;
    }

    private static String lastLinesSuffix(List<String> lines) {
        List<String> last = new ArrayList<>();
        for (int i = lines.size() - 1; i >= 0 && last.size() < 3; i--) {
            String line = lines.get(i);
            if (line != null && !line.isBlank()) {
                String trimmed = line.trim();
                last.add(0, trimmed.length() > 140 ? trimmed.substring(0, 140) + "…" : trimmed);
            }
        }
        return last.isEmpty() ? "" : ": " + String.join(" | ", last);
    }

    // ------------------------------------------------------------------
    // Загрузка файлов
    // ------------------------------------------------------------------

    private static final class DownloadTask {
        final String label;
        final String url;
        final Path destination;
        final String sha1;
        final long size;
        final long maxBytes;

        DownloadTask(String label, String url, Path destination, String sha1, long size, long maxBytes) {
            this.label = label;
            this.url = url;
            this.destination = destination;
            this.sha1 = sha1 == null ? "" : sha1.trim();
            this.size = size;
            this.maxBytes = maxBytes;
        }
    }

    private void downloadSequential(List<DownloadTask> tasks, Path baseDir, String stage,
                                    double base, double span, String detailPrefix,
                                    ProgressReporter reporter) throws LaunchException {
        long totalBytes = 0;
        for (DownloadTask task : tasks) {
            totalBytes += Math.max(1, task.size);
        }
        long doneBytes = 0;
        int done = 0;
        for (DownloadTask task : tasks) {
            ensureFileChecked(task);
            done++;
            doneBytes += Math.max(1, task.size);
            double p = base + span * ((double) doneBytes / Math.max(1, totalBytes));
            String detail = detailPrefix + ": " + done + " из " + tasks.size()
                    + (totalBytes > 0 ? "  ·  " + formatMb(doneBytes) + " / " + formatMb(totalBytes) : "");
            reporter.report(stage, p, detail, false);
        }
    }

    private void downloadAssetObjects(Path assetsDir, JsonObject index, String stage,
                                      double base, double span, ProgressReporter reporter) throws LaunchException {
        JsonObject objects = objectOrNull(index, "objects");
        if (objects == null) {
            throw new LaunchException("Индекс ресурсов Minecraft повреждён: отсутствует список objects");
        }
        Map<String, Long> unique = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> e : objects.entrySet()) {
            if (!e.getValue().isJsonObject()) {
                continue;
            }
            JsonObject obj = e.getValue().getAsJsonObject();
            String hash = string(obj, "hash").toLowerCase(Locale.ROOT);
            if (!Hashes.isValidSha1(hash)) {
                throw new LaunchException("Индекс ресурсов Minecraft содержит некорректный хэш: " + hash);
            }
            unique.putIfAbsent(hash, longValue(obj, "size", -1));
        }
        List<DownloadTask> tasks = new ArrayList<>(unique.size());
        String resourcesBase = trimTrailingSlash(sources.resourcesBaseUrl);
        for (Map.Entry<String, Long> e : unique.entrySet()) {
            String hash = e.getKey();
            long size = e.getValue();
            Path dest = assetsDir.resolve("objects").resolve(hash.substring(0, 2)).resolve(hash);
            String url = resourcesBase + "/" + hash.substring(0, 2) + "/" + hash;
            tasks.add(new DownloadTask(hash, url, dest, hash, size, maxBytesFor(size)));
        }
        if (tasks.isEmpty()) {
            return;
        }
        // Крупные файлы начинаем первыми, чтобы не оставлять их в хвосте параллельной загрузки.
        tasks.sort((a, b) -> Long.compare(b.size, a.size));
        long totalBytes = 0;
        for (DownloadTask task : tasks) {
            totalBytes += Math.max(1, task.size);
        }
        final int total = tasks.size();
        final long totalForProgress = totalBytes;
        final AtomicInteger completed = new AtomicInteger();
        final AtomicLong doneBytes = new AtomicLong();
        final AtomicReference<Throwable> firstError = new AtomicReference<>();
        final AtomicBoolean failed = new AtomicBoolean(false);
        reporter.report(stage, base, "Ресурсы Minecraft: " + total + " файлов (" + formatMb(totalForProgress) + ")", true);

        int workers = Math.max(1, Math.min(ASSET_THREADS, total));
        ExecutorService pool = Executors.newFixedThreadPool(workers, r -> {
            Thread t = new Thread(r, "stoneawakening-assets");
            t.setDaemon(true);
            return t;
        });
        for (DownloadTask task : tasks) {
            pool.execute(() -> {
                if (failed.get()) {
                    return;
                }
                try {
                    ensureFile(task);
                } catch (Throwable error) {
                    failed.set(true);
                    firstError.compareAndSet(null, error);
                } finally {
                    long done = doneBytes.addAndGet(Math.max(1, task.size));
                    int count = completed.incrementAndGet();
                    double p = base + span * Math.min(1.0, (double) done / totalForProgress);
                    String detail = "Ресурсы Minecraft: " + count + " из " + total + "  ·  "
                            + formatMb(done) + " / " + formatMb(totalForProgress);
                    reporter.report(stage, p, detail, false);
                }
            });
        }
        pool.shutdown();
        boolean interrupted = false;
        while (true) {
            try {
                if (pool.awaitTermination(200, TimeUnit.MILLISECONDS)) {
                    break;
                }
            } catch (InterruptedException e) {
                interrupted = true;
                pool.shutdownNow();
                break;
            }
            if (failed.get()) {
                pool.shutdownNow();
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
            throw new LaunchException("Установка прервана");
        }
        Throwable error = firstError.get();
        if (error != null) {
            String message = error.getMessage() == null ? error.toString() : error.getMessage();
            throw new LaunchException(message, error);
        }
    }

    private void ensureFileChecked(DownloadTask task) throws LaunchException {
        try {
            ensureFile(task);
        } catch (IOException e) {
            String message = e.getMessage() == null ? e.toString() : e.getMessage();
            throw new LaunchException(message, e);
        }
    }

    /** Скачивает файл, если его нет или он повреждён (размер/SHA-1 не совпали). */
    private void ensureFile(DownloadTask task) throws IOException {
        Path dest = task.destination;
        if (Files.isRegularFile(dest) && matchesExisting(dest, task)) {
            return;
        }
        IOException last = null;
        for (int attempt = 1; attempt <= DOWNLOAD_ATTEMPTS; attempt++) {
            Path part = partFile(dest);
            try {
                downloadOnce(task, part);
                return;
            } catch (IOException e) {
                last = e;
                deleteQuietly(part);
                AppLog.warn("Загрузка " + task.label + " не удалась (попытка " + attempt + "/" + DOWNLOAD_ATTEMPTS
                        + "): " + e.getMessage());
                if (attempt < DOWNLOAD_ATTEMPTS) {
                    sleepQuietly(200L * attempt);
                }
            }
        }
        String reason = last == null || last.getMessage() == null ? "неизвестная ошибка" : last.getMessage();
        throw new IOException("Не удалось скачать " + task.label + ": " + reason, last);
    }

    private static boolean matchesExisting(Path file, DownloadTask task) {
        try {
            if (task.size > 0 && Files.size(file) != task.size) {
                return false;
            }
            if (Hashes.isValidSha1(task.sha1)) {
                return Hashes.sha1Hex(file).equalsIgnoreCase(task.sha1);
            }
            return task.sha1.isBlank();
        } catch (IOException e) {
            return false;
        }
    }

    private void downloadOnce(DownloadTask task, Path part) throws IOException {
        if (task.url == null || task.url.isBlank()) {
            throw new IOException("не задан адрес загрузки для " + task.label);
        }
        if (!Hashes.isValidSha1(task.sha1) && !task.sha1.isBlank()) {
            throw new IOException("некорректная контрольная сумма для " + task.label);
        }
        Path dest = task.destination;
        if (dest.getParent() != null) {
            Files.createDirectories(dest.getParent());
        }
        Files.deleteIfExists(part);
        network.downloadToFile(task.url, part, task.maxBytes, DOWNLOAD_TIMEOUT_SECONDS);
        long actualSize = Files.size(part);
        if (task.size > 0 && actualSize != task.size) {
            throw new IOException("размер " + task.label + " не совпал: ожидалось " + task.size
                    + " байт, получено " + actualSize);
        }
        if (Hashes.isValidSha1(task.sha1)) {
            String actualSha1 = Hashes.sha1Hex(part);
            if (!task.sha1.equalsIgnoreCase(actualSha1)) {
                throw new IOException("контрольная сумма SHA-1 не совпала для " + task.label);
            }
        }
        moveAtomically(part, dest);
    }

    private static Path partFile(Path dest) {
        return dest.resolveSibling(dest.getFileName().toString() + ".part");
    }

    private byte[] fetchBytes(String url, String expectedSha1, long maxBytes, String label) throws LaunchException {
        IOException last = null;
        for (int attempt = 1; attempt <= DOWNLOAD_ATTEMPTS; attempt++) {
            try {
                byte[] bytes = network.getBytes(url, maxBytes, DOWNLOAD_TIMEOUT_SECONDS);
                if (Hashes.isValidSha1(expectedSha1) && !Hashes.sha1Hex(bytes).equalsIgnoreCase(expectedSha1)) {
                    throw new IOException("контрольная сумма SHA-1 не совпала для " + label);
                }
                return bytes;
            } catch (IOException e) {
                last = e;
                AppLog.warn("Загрузка " + label + " не удалась (попытка " + attempt + "/" + DOWNLOAD_ATTEMPTS
                        + "): " + e.getMessage());
                if (attempt < DOWNLOAD_ATTEMPTS) {
                    sleepQuietly(200L * attempt);
                }
            }
        }
        String reason = last == null || last.getMessage() == null ? "неизвестная ошибка" : last.getMessage();
        throw new LaunchException("Не удалось скачать " + label + ": " + reason, last);
    }

    private static JsonObject parseJsonObject(byte[] bytes, String label) throws LaunchException {
        try {
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) {
                throw new LaunchException("Файл " + label + " не является JSON-объектом");
            }
            return parsed.getAsJsonObject();
        } catch (JsonParseException e) {
            throw new LaunchException("Некорректный JSON в " + label + ": " + e.getMessage(), e);
        }
    }

    private static void writeAtomically(Path dest, byte[] bytes) throws IOException {
        if (dest.getParent() != null) {
            Files.createDirectories(dest.getParent());
        }
        Path part = partFile(dest);
        Files.write(part, bytes);
        moveAtomically(part, dest);
    }

    private static void moveAtomically(Path source, Path dest) throws IOException {
        try {
            Files.move(source, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(source, dest, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void deleteQuietly(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
            // временный файл удалится при следующей попытке
        }
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------
    // Прогресс и утилиты
    // ------------------------------------------------------------------

    /** Сглаживает поток обновлений прогресса, чтобы не перегружать UI-поток. */
    private static final class ProgressReporter {
        private final ProgressListener listener;
        private String lastStage = "";
        private double lastProgress = -1;
        private long lastNanos;

        ProgressReporter(ProgressListener listener) {
            this.listener = listener;
        }

        synchronized void report(String stage, double progress, String detail, boolean force) {
            if (listener == null) {
                return;
            }
            String safeStage = stage == null ? "" : stage;
            double clamped = Math.max(0.0, Math.min(1.0, progress));
            long now = System.nanoTime();
            boolean stageChanged = !safeStage.equals(lastStage);
            if (!force && !stageChanged && clamped < lastProgress + 0.002
                    && (now - lastNanos) < 200_000_000L) {
                return;
            }
            if (!force && clamped < lastProgress - 0.001) {
                return;
            }
            lastStage = safeStage;
            lastProgress = clamped;
            lastNanos = now;
            try {
                listener.onProgress(safeStage, clamped, detail == null ? "" : detail);
            } catch (RuntimeException ignored) {
                // интерфейс не должен ломать установку
            }
        }
    }

    private static JsonObject objectOrNull(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) {
            return null;
        }
        JsonElement el = obj.get(key);
        return el != null && el.isJsonObject() ? el.getAsJsonObject() : null;
    }

    private static String string(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) {
            return "";
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return "";
        }
        try {
            return el.getAsString();
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static long longValue(JsonObject obj, String key, long fallback) {
        if (obj == null || !obj.has(key)) {
            return fallback;
        }
        JsonElement el = obj.get(key);
        if (el == null || el.isJsonNull() || !el.isJsonPrimitive()) {
            return fallback;
        }
        try {
            return el.getAsLong();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : (b == null ? "" : b);
    }

    private static String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        String out = value.trim();
        while (out.endsWith("/")) {
            out = out.substring(0, out.length() - 1);
        }
        return out;
    }

    private static String normalizeRelativePath(String raw) throws LaunchException {
        if (raw == null) {
            throw new LaunchException("Пустой путь библиотеки");
        }
        String value = raw.trim().replace('\\', '/');
        if (value.isEmpty() || value.startsWith("/") || value.contains(":") || value.indexOf('\0') >= 0) {
            throw new LaunchException("Недопустимый путь библиотеки: " + raw);
        }
        StringBuilder sb = new StringBuilder();
        for (String part : value.split("/")) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new LaunchException("Недопустимый путь библиотеки: " + raw);
            }
            if (!sb.isEmpty()) {
                sb.append('/');
            }
            sb.append(part);
        }
        return sb.toString();
    }

    private static String normalizeFileName(String raw, String what) throws LaunchException {
        if (raw == null) {
            throw new LaunchException("Пустое имя для " + what);
        }
        String value = raw.trim();
        if (value.isEmpty() || value.contains("/") || value.contains("\\") || value.contains("..")
                || value.contains(":") || value.indexOf('\0') >= 0) {
            throw new LaunchException("Недопустимое имя для " + what + ": " + raw);
        }
        return value;
    }

    private static long maxBytesFor(long expectedSize) {
        if (expectedSize <= 0) {
            return MAX_FILE_BYTES;
        }
        return Math.min(MAX_FILE_BYTES, expectedSize + 1);
    }

    private static String formatMb(long bytes) {
        if (bytes <= 0) {
            return "0 МБ";
        }
        if (bytes < 1024L * 1024) {
            return String.format(Locale.ROOT, "%.0f КБ", bytes / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f МБ", bytes / (1024.0 * 1024.0));
    }
}
