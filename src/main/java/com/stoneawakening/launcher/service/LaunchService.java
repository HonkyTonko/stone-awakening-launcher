package com.stoneawakening.launcher.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.LaunchException;
import com.stoneawakening.launcher.model.LauncherSettings;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Подготовка и запуск Minecraft 1.21.1 / NeoForge 1.21.1 на готовых assets/libraries/versions.
 *
 * <p>Лаунчер не перекачивает assets и libraries: он использует папки рядом с собой
 * (или переопределённые системными свойствами), подключает authlib-injector и перехватывает
 * stdout/stderr игры для отчёта об ошибке.</p>
 */
public final class LaunchService {

    private static final int MAX_LINES_IN_LOG = 1000;

    private final LauncherPaths paths;
    private final JsonStore json;

    public LaunchService(LauncherPaths paths, JsonStore json) {
        this.paths = paths;
        this.json = json;
    }

    /** Готовая команда запуска (используется также в тестах). */
    public static final class PreparedLaunch {
        private final List<String> command;
        private final Path workingDir;
        private final List<String> warnings;
        private final String versionId;
        private final Path assetsDir;
        private final String assetsIndexId;
        private final Path librariesDir;
        private final Path nativesDir;

        PreparedLaunch(List<String> command, Path workingDir, List<String> warnings, String versionId,
                       Path assetsDir, String assetsIndexId, Path librariesDir, Path nativesDir) {
            this.command = List.copyOf(command);
            this.workingDir = workingDir;
            this.warnings = List.copyOf(warnings);
            this.versionId = versionId;
            this.assetsDir = assetsDir;
            this.assetsIndexId = assetsIndexId;
            this.librariesDir = librariesDir;
            this.nativesDir = nativesDir;
        }

        public List<String> command() {
            return command;
        }

        public Path workingDir() {
            return workingDir;
        }

        public List<String> warnings() {
            return warnings;
        }

        public String versionId() {
            return versionId;
        }

        public Path assetsDir() {
            return assetsDir;
        }

        public String assetsIndexId() {
            return assetsIndexId;
        }

        public Path librariesDir() {
            return librariesDir;
        }

        public Path nativesDir() {
            return nativesDir;
        }
    }

    /**
     * Запускает игру и возвращает управляющий объект. Вывод игры читается в фоновом потоке.
     */
    public LaunchHandle launch(Account account, LauncherSettings settings, java.util.function.Consumer<String> liveLineConsumer)
            throws LaunchException {
        Objects.requireNonNull(account, "account");
        if (settings == null) {
            settings = new LauncherSettings();
        }
        List<String> preWarnings = new ArrayList<>();
        Path authlib = paths.authlibInjectorJar();
        boolean hasAuthlib = Files.isRegularFile(authlib);
        OfflineSkinServer offlineServer = null;
        String skinProviderUrl = "";

        // Stone Awakening Accounts API не предоставляет Yggdrasil, поэтому скин из кэша
        // (cache\skin.png или встроенный default_skin.png) раздаёт локальный сервер на 127.0.0.1
        // и для онлайн-, и для оффлайн-аккаунтов.
        if (hasAuthlib) {
            try {
                offlineServer = new OfflineSkinServer(paths.cachedSkinFile(), account.username(), account.uuid());
                skinProviderUrl = offlineServer.start();
            } catch (IOException e) {
                offlineServer = null;
                preWarnings.add("Не удалось запустить локальный сервер скинов: " + e.getMessage());
                AppLog.warn(preWarnings.get(preWarnings.size() - 1));
            }
        }

        PreparedLaunch prepared;
        try {
            prepared = prepare(account, settings, skinProviderUrl);
        } catch (LaunchException e) {
            if (offlineServer != null) {
                offlineServer.stop();
            }
            throw e;
        }
        List<String> warnings = new ArrayList<>(preWarnings);
        warnings.addAll(prepared.warnings());

        ProcessBuilder builder = new ProcessBuilder(prepared.command());
        builder.directory(prepared.workingDir().toFile());
        builder.redirectErrorStream(true);

        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            if (offlineServer != null) {
                offlineServer.stop();
            }
            throw new LaunchException("Не удалось запустить Java-процесс игры: " + e.getMessage(), e);
        }

        LaunchHandle handle = new LaunchHandle(process, offlineServer, warnings, paths.gameOutputLog());
        String header = "=== Запуск " + prepared.versionId() + " | " + java.time.LocalDateTime.now()
                + " | PID " + process.pid() + " ===";
        AppLog.appendLines(paths.gameOutputLog(),
                List.of("", header,
                        "Java: " + prepared.command().get(0),
                        "RAM: " + settings.getRamMb() + " МБ",
                        "Аккаунт: " + account.username() + (account.offline() ? " (оффлайн)" : " (онлайн)")));
        for (String warning : warnings) {
            AppLog.appendLines(paths.gameOutputLog(), List.of("[launcher] " + warning));
        }

        Thread reader = new Thread(() -> pumpOutput(handle, liveLineConsumer), "stoneawakening-game-output");
        reader.setDaemon(true);
        reader.start();
        AppLog.info("Игра запущена: " + prepared.versionId() + ", PID " + process.pid()
                + ", RAM " + settings.getRamMb() + " МБ");
        return handle;
    }

    private void pumpOutput(LaunchHandle handle, java.util.function.Consumer<String> liveLineConsumer) {
        final Process process = handleProcess(handle);
        List<String> buffer = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                handle.addLine(line);
                buffer.add(line);
                if (liveLineConsumer != null) {
                    try {
                        liveLineConsumer.accept(line);
                    } catch (RuntimeException ignored) {
                        // интерфейс не должен ломать чтение лога
                    }
                }
                if (buffer.size() >= 40) {
                    AppLog.appendLines(handle.logFile(), buffer);
                    buffer.clear();
                }
            }
        } catch (IOException e) {
            String message = "[launcher] Ошибка чтения вывода игры: " + e.getMessage();
            handle.addLine(message);
            buffer.add(message);
        } finally {
            if (!buffer.isEmpty()) {
                AppLog.appendLines(handle.logFile(), buffer);
                buffer.clear();
            }
        }
        int exitCode;
        try {
            exitCode = process.waitFor();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            process.destroyForcibly();
            exitCode = -1;
        }
        AppLog.appendLines(handle.logFile(), List.of("=== Игра завершилась с кодом " + exitCode + " ==="));
        AppLog.info("Процесс игры завершился, код: " + exitCode);
        handle.complete(exitCode);
    }

    // Process хранится в LaunchHandle; этот метод нужен, чтобы не дублировать ссылку в потоке.
    private Process handleProcess(LaunchHandle handle) {
        return handle.process();
    }

    /**
     * Собирает команду запуска, проверяет наличие профиля, библиотек, клиента и ресурсов,
     * распаковывает нативные библиотеки. Не запускает процесс.
     *
     * @param skinProviderUrl базовый URL Yggdrasil API для -javaagent (может быть пустым)
     */
    public PreparedLaunch prepare(Account account, LauncherSettings settings, String skinProviderUrl)
            throws LaunchException {
        List<String> warnings = new ArrayList<>();
        Path javaExecutable = paths.findJavaExecutable();
        if (!Files.isRegularFile(javaExecutable)) {
            throw new LaunchException("Не найден исполняемый файл Java: " + javaExecutable
                    + ". Установите runtime Java 21 рядом с лаунчером (папка runtime) или Java 21 в систему.");
        }
        Path gameDir = paths.gameDir().toAbsolutePath().normalize();
        ResolvedVersion version = resolveVersion();

        // 1. Выбор папки assets (готовые ресурсы, без перекачки).
        AssetsChoice assets = chooseAssets(version.assetsIndexId, warnings);

        // 2. Выбор папки libraries и проверка всех нужных файлов.
        Path librariesDir = pickLibrariesDir();
        RuleContext ctx = RuleContext.current();

        List<JsonObject> allowedLibraries = new ArrayList<>();
        for (JsonElement element : version.libraries) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject lib = element.getAsJsonObject();
            if (rulesAllow(lib, ctx)) {
                allowedLibraries.add(lib);
            }
        }

        List<String> missing = new ArrayList<>();
        LinkedHashSet<Path> classpath = new LinkedHashSet<>();
        List<Path> nativeJars = new ArrayList<>();
        for (JsonObject lib : allowedLibraries) {
            String artifactRel = artifactPath(lib);
            if (artifactRel != null && !artifactRel.isBlank()) {
                Path found = findInLibraries(librariesDir, artifactRel);
                if (found == null) {
                    missing.add(artifactRel);
                } else {
                    classpath.add(found.toAbsolutePath().normalize());
                }
            }
            String nativeRel = nativePath(lib, ctx);
            if (nativeRel != null && !nativeRel.isBlank()) {
                Path found = findInLibraries(librariesDir, nativeRel);
                if (found == null) {
                    missing.add(nativeRel);
                } else {
                    nativeJars.add(found.toAbsolutePath().normalize());
                }
            }
        }

        // 3. Клиентский jar (1.21.1.jar из versions/).
        Path clientJar = findClientJar(version.chainIds);
        if (clientJar == null) {
            throw new LaunchException("Не найден клиентский jar Minecraft " + AppConfig.GAME_VERSION
                    + ". Ожидается versions/" + AppConfig.GAME_VERSION + "/" + AppConfig.GAME_VERSION
                    + ".jar рядом с лаунчером (или в " + gameDir + ").");
        }
        // Для NeoForge (BootstrapLauncher/ModLauncher) ванильный client jar нужен на диске —
        // его читает production client provider FML, — но его нельзя класть в -cp: иначе
        // ModLauncher подключает непропатченный jar как автоматический модуль _1._21._1,
        // и запуск падает с ResolutionException (пакет net.minecraft.client уже есть в модуле
        // minecraft из neoforge-client). Официальный лаунчер тоже не передаёт его в classpath.
        if (!usesModLauncher(version.mainClass)) {
            classpath.add(clientJar.toAbsolutePath().normalize());
        }

        if (!missing.isEmpty()) {
            throw new LaunchException("Не хватает библиотек (" + missing.size() + ") в папке libraries: "
                    + String.join(", ", missing.subList(0, Math.min(6, missing.size())))
                    + (missing.size() > 6 ? " и ещё " + (missing.size() - 6) : "")
                    + ". Проверьте, что готовая папка libraries лежит рядом с лаунчером: " + librariesDir);
        }

        // 4. Распаковка нативных библиотек в папку, которой управляет только лаунчер.
        Path nativesDir = paths.nativesDir().toAbsolutePath().normalize();
        prepareNativesDir(nativesDir, nativeJars);

        // 5. Аргументы JVM и игры.
        String classpathString = String.join(java.io.File.pathSeparator, classpath.stream().map(Path::toString).toList());
        Map<String, String> vars = buildVariables(account, settings, version, gameDir, assets.dir,
                assets.indexId, librariesDir, nativesDir, classpathString);

        List<String> jvmArgs = evaluateArguments(version.jvmArguments, ctx, vars);
        List<String> gameArgs = new ArrayList<>(evaluateArguments(version.gameArguments, ctx, vars));
        if (version.legacyMinecraftArguments != null && !version.legacyMinecraftArguments.isBlank()) {
            for (String token : version.legacyMinecraftArguments.trim().split("\\s+")) {
                if (!token.isEmpty()) {
                    gameArgs.add(replacePlaceholders(token, vars));
                }
            }
        }
        if (settings.isAutoConnectToServer()) {
            String address = settings.getServerAddress() == null ? "" : settings.getServerAddress().trim();
            if (!address.isEmpty()) {
                gameArgs.add("--quickPlayMultiplayer");
                gameArgs.add(address);
            }
        }

        int ramMb = Math.max(512, Math.min(settings.getRamMb(), AppConfig.MAX_RAM_MB_HARD));
        List<String> command = new ArrayList<>();
        command.add(javaExecutable.toString());
        command.add("-Xms" + Math.min(512, ramMb) + "M");
        command.add("-Xmx" + ramMb + "M");
        command.add("-Dfile.encoding=UTF-8");
        command.add("-Dstdout.encoding=UTF-8");
        command.add("-Dstderr.encoding=UTF-8");
        command.add("-Dminecraft.launcher.brand=StoneAwakening");
        command.add("-Dminecraft.launcher.version=" + AppConfig.CURRENT_LAUNCHER_VERSION);

        // authlib-injector: локальный сервер скинов (кэш skin.png) для любого аккаунта.
        Path authlib = paths.authlibInjectorJar();
        if (skinProviderUrl != null && !skinProviderUrl.isBlank()) {
            if (Files.isRegularFile(authlib)) {
                command.add("-javaagent:" + authlib.toAbsolutePath().normalize() + "=" + skinProviderUrl);
            } else {
                warnings.add("authlib-injector.jar не найден рядом с лаунчером — скины в игре могут не отображаться.");
            }
        } else if (!Files.isRegularFile(authlib)) {
            warnings.add("authlib-injector.jar не найден рядом с лаунчером — скины в игре могут не отображаться.");
        }

        boolean hasLibraryPath = jvmArgs.stream().anyMatch(a -> a.contains("java.library.path"));
        if (!hasLibraryPath) {
            command.add("-Djava.library.path=" + nativesDir);
        }
        command.addAll(jvmArgs);
        boolean hasClasspath = jvmArgs.stream().anyMatch(a -> a.equals("-cp") || a.equals("-classpath")
                || a.startsWith("-Djava.class.path="));
        if (!hasClasspath) {
            command.add("-cp");
            command.add(classpathString);
        }
        command.add(version.mainClass);
        command.addAll(gameArgs);

        if (new HashSet<>(version.chainIds).stream().noneMatch(id -> id.toLowerCase(Locale.ROOT).contains("neoforge"))) {
            warnings.add("Профиль версии не содержит «neoforge» в идентификаторе: " + version.id);
        }
        return new PreparedLaunch(command, gameDir, warnings, version.id, assets.dir, assets.indexId,
                librariesDir, nativesDir);
    }

    /** true, если профиль запускается через ModLauncher/BootstrapLauncher (NeoForge, Forge). */
    static boolean usesModLauncher(String mainClass) {
        if (mainClass == null) {
            return false;
        }
        String trimmed = mainClass.trim();
        return trimmed.startsWith("cpw.mods.bootstraplauncher.") || trimmed.startsWith("cpw.mods.modlauncher.");
    }

    // ---------------------------------------------------------------------
    // Версия и профиль
    // ---------------------------------------------------------------------

    static final class FoundVersion {
        Path jsonFile;
        String folderName;
    }

    private static final class ResolvedVersion {
        String id;
        String mainClass;
        String assetsIndexId;
        String legacyMinecraftArguments;
        final List<String> chainIds = new ArrayList<>();
        final List<JsonObject> libraries = new ArrayList<>();
        final List<JsonElement> jvmArguments = new ArrayList<>();
        final List<JsonElement> gameArguments = new ArrayList<>();
    }

    private ResolvedVersion resolveVersion() throws LaunchException {
        FoundVersion found = findTargetVersion();
        LinkedHashMap<String, FoundVersion> chain = new LinkedHashMap<>();
        List<JsonObject> jsonChain = new ArrayList<>();
        FoundVersion cursor = found;
        Set<String> seen = new HashSet<>();
        while (cursor != null) {
            JsonObject obj = readJsonObject(cursor.jsonFile);
            String id = firstNonBlank(string(obj, "id"), cursor.folderName);
            if (!seen.add(id.toLowerCase(Locale.ROOT))) {
                throw new LaunchException("Циклическое наследование версий вокруг " + id);
            }
            chain.put(id, cursor);
            jsonChain.add(0, obj);
            String parent = string(obj, "inheritsFrom");
            if (parent.isBlank()) {
                break;
            }
            cursor = findVersionById(parent);
            if (cursor == null) {
                throw new LaunchException("Не найден родительский профиль «" + parent
                        + "» (inheritsFrom у " + id + "). Он должен лежать в versions/" + parent + "/"
                        + parent + ".json.");
            }
            if (seen.size() > 12) {
                throw new LaunchException("Слишком глубокая цепочка наследования версий");
            }
        }

        ResolvedVersion result = new ResolvedVersion();
        JsonObject child = jsonChain.get(jsonChain.size() - 1);
        result.id = firstNonBlank(string(child, "id"), found.folderName);
        result.mainClass = "";
        result.assetsIndexId = "";
        String assetsField = "";

        // Цепочка от родителя к child: id родителя (1.21.1) должна идти раньше id NeoForge.
        for (int i = 0; i < jsonChain.size(); i++) {
            JsonObject obj = jsonChain.get(i);
            // chain хранит в порядке child..parent, поэтому восстанавливаем порядок base..child
            String id = firstNonBlank(string(obj, "id"), "");
            if (!id.isBlank()) {
                result.chainIds.add(0, id);
            }
        }
        for (Map.Entry<String, FoundVersion> e : chain.entrySet()) {
            if (!e.getValue().folderName.isBlank() && !result.chainIds.contains(e.getValue().folderName)) {
                result.chainIds.add(e.getValue().folderName);
            }
        }
        if (!result.chainIds.contains(result.id)) {
            result.chainIds.add(result.id);
        }

        for (JsonObject obj : jsonChain) {
            String mainClass = string(obj, "mainClass");
            if (!mainClass.isBlank()) {
                result.mainClass = mainClass;
            }
            String assets = string(obj, "assets");
            if (!assets.isBlank()) {
                assetsField = assets;
            }
            if (obj.has("assetIndex") && obj.get("assetIndex").isJsonObject()) {
                String indexId = string(obj.getAsJsonObject("assetIndex"), "id");
                if (!indexId.isBlank()) {
                    result.assetsIndexId = indexId;
                }
            }
            if (obj.has("libraries") && obj.get("libraries").isJsonArray()) {
                for (JsonElement lib : obj.getAsJsonArray("libraries")) {
                    if (lib.isJsonObject()) {
                        result.libraries.add(lib.getAsJsonObject());
                    }
                }
            }
            if (obj.has("arguments") && obj.get("arguments").isJsonObject()) {
                JsonObject arguments = obj.getAsJsonObject("arguments");
                if (arguments.has("jvm") && arguments.get("jvm").isJsonArray()) {
                    result.jvmArguments.addAll(arguments.getAsJsonArray("jvm").asList());
                }
                if (arguments.has("game") && arguments.get("game").isJsonArray()) {
                    result.gameArguments.addAll(arguments.getAsJsonArray("game").asList());
                }
            }
            String legacy = string(obj, "minecraftArguments");
            if (!legacy.isBlank()) {
                result.legacyMinecraftArguments = legacy;
            }
        }
        if (result.mainClass.isBlank()) {
            throw new LaunchException("В профиле версии не указан mainClass");
        }
        if (result.assetsIndexId.isBlank()) {
            result.assetsIndexId = !assetsField.isBlank() ? assetsField : "legacy";
        }
        return result;
    }

    FoundVersion findTargetVersion() throws LaunchException {
        String target = AppConfig.TARGET_PROFILE_ID;
        List<String> searched = new ArrayList<>();
        FoundVersion best = null;
        int bestScore = -1;

        for (Path versionsRoot : paths.versionsCandidates()) {
            searched.add(versionsRoot.toString());
            if (!Files.isDirectory(versionsRoot)) {
                continue;
            }
            // Быстрый путь: versions/NeoForge 1.21.1/NeoForge 1.21.1.json
            Path exact = versionsRoot.resolve(target).resolve(target + ".json");
            if (Files.isRegularFile(exact)) {
                FoundVersion fv = new FoundVersion();
                fv.jsonFile = exact;
                fv.folderName = target;
                return fv;
            }
            // Полный поиск по versions/*/*.json: ищем NeoForge-профиль для 1.21.1.
            List<Path> dirs = new ArrayList<>();
            try (Stream<Path> stream = Files.list(versionsRoot)) {
                stream.filter(Files::isDirectory).forEach(dirs::add);
            } catch (IOException e) {
                continue;
            }
            dirs.sort(Comparator.comparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)));
            for (Path dir : dirs) {
                String folder = dir.getFileName().toString();
                List<Path> jsons = new ArrayList<>();
                try (Stream<Path> stream = Files.list(dir)) {
                    stream.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                            .forEach(jsons::add);
                } catch (IOException e) {
                    continue;
                }
                for (Path jsonFile : jsons) {
                    try {
                        if (Files.size(jsonFile) > 8L * 1024 * 1024) {
                            continue;
                        }
                        JsonObject obj = readJsonObject(jsonFile);
                        String id = firstNonBlank(string(obj, "id"), stripJson(folder));
                        String inherits = string(obj, "inheritsFrom");
                        String mainClass = string(obj, "mainClass");
                        String combined = (id + " " + folder).toLowerCase(Locale.ROOT);
                        boolean mentionsNeoForge = combined.contains("neoforge") || combined.contains("neoforged")
                                || mainClass.toLowerCase(Locale.ROOT).contains("neoforge")
                                || mainClass.toLowerCase(Locale.ROOT).contains("bootstraplauncher")
                                || jsonFile.getFileName().toString().toLowerCase(Locale.ROOT).contains("neoforge");
                        if (!mentionsNeoForge) {
                            continue;
                        }
                        int score = 100;
                        if (combined.contains("1.21.1") || inherits.equals(AppConfig.GAME_VERSION)
                                || id.equals(AppConfig.GAME_VERSION)) {
                            score += 50;
                        }
                        if (inherits.equals(AppConfig.GAME_VERSION)) {
                            score += 20;
                        }
                        if (id.equalsIgnoreCase(target) || folder.equalsIgnoreCase(target)) {
                            score += 80;
                        }
                        if (score > bestScore) {
                            bestScore = score;
                            FoundVersion fv = new FoundVersion();
                            fv.jsonFile = jsonFile;
                            fv.folderName = folder;
                            best = fv;
                        }
                    } catch (Exception ignored) {
                        // не JSON профиля — пропускаем
                    }
                }
            }
            if (best != null) {
                return best;
            }
        }
        throw new LaunchException("Не найден профиль «" + target + "». Ожидается файл versions/" + target + "/"
                + target + ".json (и versions/" + AppConfig.GAME_VERSION + "/" + AppConfig.GAME_VERSION
                + ".json) рядом с лаунчером. Проверенные папки: " + String.join("; ", searched));
    }

    FoundVersion findVersionById(String id) {
        for (Path versionsRoot : paths.versionsCandidates()) {
            if (!Files.isDirectory(versionsRoot)) {
                continue;
            }
            Path exact = versionsRoot.resolve(id).resolve(id + ".json");
            if (Files.isRegularFile(exact)) {
                FoundVersion fv = new FoundVersion();
                fv.jsonFile = exact;
                fv.folderName = id;
                return fv;
            }
            List<Path> dirs = new ArrayList<>();
            try (Stream<Path> stream = Files.list(versionsRoot)) {
                stream.filter(Files::isDirectory).forEach(dirs::add);
            } catch (IOException e) {
                continue;
            }
            for (Path dir : dirs) {
                if (dir.getFileName().toString().equalsIgnoreCase(id)) {
                    Path candidate = dir.resolve(id + ".json");
                    if (!Files.isRegularFile(candidate)) {
                        candidate = dir.resolve(dir.getFileName().toString() + ".json");
                    }
                    if (Files.isRegularFile(candidate)) {
                        FoundVersion fv = new FoundVersion();
                        fv.jsonFile = candidate;
                        fv.folderName = dir.getFileName().toString();
                        return fv;
                    }
                }
                try (Stream<Path> jsons = Files.list(dir)) {
                    for (Path jsonFile : jsons.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".json"))
                            .toList()) {
                        if (Files.size(jsonFile) > 8L * 1024 * 1024) {
                            continue;
                        }
                        try {
                            JsonObject obj = readJsonObject(jsonFile);
                            if (id.equals(string(obj, "id"))) {
                                FoundVersion fv = new FoundVersion();
                                fv.jsonFile = jsonFile;
                                fv.folderName = dir.getFileName().toString();
                                return fv;
                            }
                        } catch (Exception ignored) {
                            // не профиль
                        }
                    }
                } catch (IOException ignored) {
                    // нет доступа к папке
                }
            }
        }
        return null;
    }

    Path findClientJar(List<String> chainIds) {
        List<Path> roots = new ArrayList<>();
        for (Path candidate : paths.versionsCandidates()) {
            if (Files.isDirectory(candidate)) {
                roots.add(candidate);
            }
        }
        // Сначала ищем по id из цепочки наследования (родитель 1.21.1 -> ... -> NeoForge).
        for (String id : chainIds) {
            for (Path root : roots) {
                Path direct = root.resolve(id).resolve(id + ".jar");
                if (Files.isRegularFile(direct)) {
                    return direct;
                }
            }
        }
        // Затем — единственный jar в папке версии (на случай нестандартного имени).
        for (String id : chainIds) {
            for (Path root : roots) {
                Path dir = root.resolve(id);
                if (!Files.isDirectory(dir)) {
                    continue;
                }
                try (Stream<Path> stream = Files.list(dir)) {
                    List<Path> jars = stream.filter(Files::isRegularFile)
                            .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar"))
                            .toList();
                    if (jars.size() == 1) {
                        return jars.get(0);
                    }
                } catch (IOException ignored) {
                    // пробуем дальше
                }
            }
        }
        return null;
    }

    private static final class AssetsChoice {
        final Path dir;
        final String indexId;

        AssetsChoice(Path dir, String indexId) {
            this.dir = dir;
            this.indexId = indexId;
        }
    }

    private AssetsChoice chooseAssets(String indexId, List<String> warnings) throws LaunchException {
        List<Path> existing = new ArrayList<>();
        for (Path candidate : paths.assetsCandidates()) {
            if (Files.isDirectory(candidate) && !isEmptyDirectory(candidate)) {
                existing.add(candidate.toAbsolutePath().normalize());
            }
        }
        if (existing.isEmpty()) {
            throw new LaunchException("Не найдена папка assets с ресурсами Minecraft. Положите готовую папку assets "
                    + "рядом с лаунчером (" + paths.launcherDir().resolve("assets") + ") — перекачивать её не нужно.");
        }
        for (Path dir : existing) {
            if (Files.isRegularFile(dir.resolve("indexes").resolve(indexId + ".json"))) {
                return new AssetsChoice(dir, indexId);
            }
        }
        // Папка assets есть, но индекса нет — не блокируем запуск, но предупреждаем.
        warnings.add("В assets не найден indexes/" + indexId + ".json — проверьте целостность готовых ресурсов.");
        return new AssetsChoice(existing.get(0), indexId);
    }

    /** Пустая папка assets (например, только что созданная заготовка) не считается готовыми ресурсами. */
    private static boolean isEmptyDirectory(Path dir) {
        try (Stream<Path> stream = Files.list(dir)) {
            return stream.findAny().isEmpty();
        } catch (IOException e) {
            return true;
        }
    }

    private Path pickLibrariesDir() {
        for (Path candidate : paths.librariesCandidates()) {
            if (Files.isDirectory(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return paths.librariesDir().toAbsolutePath().normalize();
    }

    // ---------------------------------------------------------------------
    // Библиотеки и нативные файлы
    // ---------------------------------------------------------------------

    Path findInLibraries(Path primaryLibrariesDir, String relative) {
        String clean = relative.replace('\\', '/');
        Path inPrimary = primaryLibrariesDir.resolve(clean).normalize();
        if (Files.isRegularFile(inPrimary)) {
            return inPrimary;
        }
        for (Path candidate : paths.librariesCandidates()) {
            Path path = candidate.toAbsolutePath().normalize().resolve(clean).normalize();
            if (Files.isRegularFile(path)) {
                return path;
            }
        }
        return null;
    }

    static String artifactPath(JsonObject lib) {
        if (lib.has("downloads") && lib.get("downloads").isJsonObject()) {
            JsonObject downloads = lib.getAsJsonObject("downloads");
            if (downloads.has("artifact") && downloads.get("artifact").isJsonObject()) {
                String path = string(downloads.getAsJsonObject("artifact"), "path");
                if (!path.isBlank()) {
                    return path;
                }
            }
        }
        return mavenRelative(string(lib, "name"), null);
    }

    static String nativePath(JsonObject lib, RuleContext ctx) {
        JsonObject classifiers = null;
        if (lib.has("downloads") && lib.get("downloads").isJsonObject()) {
            JsonObject downloads = lib.getAsJsonObject("downloads");
            if (downloads.has("classifiers") && downloads.get("classifiers").isJsonObject()) {
                classifiers = downloads.getAsJsonObject("classifiers");
            }
        }
        String name = string(lib, "name");
        String classifier = null;

        if (lib.has("natives") && lib.get("natives").isJsonObject()) {
            JsonObject natives = lib.getAsJsonObject("natives");
            String template = string(natives, ctx.osName);
            if (!template.isBlank()) {
                classifier = template.replace("${arch}", ctx.is64Bit ? "64" : "32");
            }
        }
        if (classifier == null && classifiers != null) {
            for (String key : classifiers.keySet()) {
                if (!key.startsWith("natives-")) {
                    continue;
                }
                String lower = key.toLowerCase(Locale.ROOT);
                boolean arm64 = ctx.osArchRaw.contains("aarch64") || ctx.osArchRaw.contains("arm64");
                boolean match;
                if (ctx.osName.equals("windows")) {
                    match = arm64 ? lower.equals("natives-windows-arm64") : lower.equals("natives-windows");
                } else if (ctx.osName.equals("osx")) {
                    match = arm64 ? lower.equals("natives-macos-arm64") : lower.equals("natives-macos");
                } else {
                    match = arm64 ? lower.equals("natives-linux-arm64") : lower.equals("natives-linux");
                }
                if (match) {
                    classifier = key;
                    break;
                }
            }
            if (classifier == null && artifactsHaveClassifiers(lib)) {
                // Старые версии без поля natives, но с классификаторами нативов.
                if (ctx.osName.equals("windows") && classifiers.has("natives-windows-64")) {
                    classifier = "natives-windows-64";
                } else if (ctx.osName.equals("osx") && classifiers.has("natives-osx")) {
                    classifier = "natives-osx";
                }
            }
        }
        if (classifier == null) {
            return null;
        }
        if (classifiers != null && classifiers.has(classifier) && classifiers.get(classifier).isJsonObject()) {
            String path = string(classifiers.getAsJsonObject(classifier), "path");
            if (!path.isBlank()) {
                return path;
            }
        }
        return mavenRelative(name, classifier);
    }

    private static boolean artifactsHaveClassifiers(JsonObject lib) {
        return lib.has("downloads") && lib.get("downloads").isJsonObject()
                && lib.getAsJsonObject("downloads").has("classifiers");
    }

    /** Преобразует Maven-координаты group:artifact:version[:classifier][@ext] в путь внутри libraries/. */
    static String mavenRelative(String name, String classifierOverride) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String coordinate = name.trim();
        String ext = "jar";
        int at = coordinate.indexOf('@');
        if (at >= 0) {
            ext = coordinate.substring(at + 1);
            coordinate = coordinate.substring(0, at);
        }
        String[] parts = coordinate.split(":");
        if (parts.length < 3) {
            return null;
        }
        String group = parts[0].replace('.', '/');
        String artifact = parts[1];
        String version = parts[2];
        String classifier = classifierOverride != null ? classifierOverride : (parts.length > 3 ? parts[3] : "");
        StringBuilder rel = new StringBuilder();
        rel.append(group).append('/').append(artifact).append('/').append(version).append('/')
                .append(artifact).append('-').append(version);
        if (classifier != null && !classifier.isBlank()) {
            rel.append('-').append(classifier);
        }
        rel.append('.').append(ext);
        return rel.toString();
    }

    private void prepareNativesDir(Path nativesDir, List<Path> nativeJars) throws LaunchException {
        try {
            if (Files.exists(nativesDir)) {
                deleteRecursively(nativesDir);
            }
            Files.createDirectories(nativesDir);
        } catch (IOException e) {
            throw new LaunchException("Не удалось подготовить папку нативных библиотек " + nativesDir
                    + ": " + e.getMessage(), e);
        }
        for (Path jar : nativeJars) {
            try (JarFile jarFile = new JarFile(jar.toFile())) {
                Enumeration<JarEntry> entries = jarFile.entries();
                while (entries.hasMoreElements()) {
                    JarEntry entry = entries.nextElement();
                    String name = entry.getName().replace('\\', '/');
                    if (entry.isDirectory() || name.startsWith("META-INF/") || name.equals("META-INF")) {
                        continue;
                    }
                    Path target = nativesDir.resolve(name).normalize();
                    if (!target.startsWith(nativesDir)) {
                        throw new IOException("Подозрительный путь в нативном архиве: " + name);
                    }
                    if (target.getParent() != null) {
                        Files.createDirectories(target.getParent());
                    }
                    try (var in = jarFile.getInputStream(entry)) {
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                    }
                }
            } catch (IOException e) {
                throw new LaunchException("Не удалось распаковать нативную библиотеку " + jar.getFileName()
                        + ": " + e.getMessage(), e);
            }
        }
    }

    private static void deleteRecursively(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.deleteIfExists(path);
            }
        }
    }

    // ---------------------------------------------------------------------
    // Аргументы и правила
    // ---------------------------------------------------------------------

    private Map<String, String> buildVariables(Account account, LauncherSettings settings, ResolvedVersion version,
                                               Path gameDir, Path assetsDir, String assetsIndexId,
                                               Path librariesDir, Path nativesDir, String classpath) {
        Map<String, String> vars = new LinkedHashMap<>();
        vars.put("auth_player_name", account.username());
        vars.put("version_name", version.id);
        vars.put("game_directory", gameDir.toString());
        vars.put("assets_root", assetsDir.toString());
        vars.put("game_assets", assetsDir.toString());
        vars.put("assets_index_name", assetsIndexId);
        vars.put("auth_uuid", account.uuidWithoutDashes());
        vars.put("auth_access_token", account.accessToken() == null ? "" : account.accessToken());
        vars.put("auth_session", "token:" + (account.accessToken() == null ? "" : account.accessToken())
                + ":" + account.uuidWithoutDashes());
        vars.put("clientid", "");
        vars.put("auth_xuid", "0");
        vars.put("user_type", account.offline() ? "legacy" : "mojang");
        vars.put("version_type", "release");
        vars.put("natives_directory", nativesDir.toString());
        vars.put("launcher_name", "StoneAwakening");
        vars.put("launcher_version", AppConfig.CURRENT_LAUNCHER_VERSION);
        vars.put("classpath", classpath);
        vars.put("classpath_separator", java.io.File.pathSeparator);
        vars.put("library_directory", librariesDir.toString());
        vars.put("resolution_width", "1280");
        vars.put("resolution_height", "720");
        vars.put("quickPlayPath", "");
        vars.put("quickPlaySingleplayer", "");
        vars.put("quickPlayMultiplayer", "");
        vars.put("quickPlayRealms", "");
        return vars;
    }

    private List<String> evaluateArguments(List<JsonElement> elements, RuleContext ctx, Map<String, String> vars) {
        List<String> out = new ArrayList<>();
        for (JsonElement element : elements) {
            if (element == null) {
                continue;
            }
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                out.add(replacePlaceholders(element.getAsString(), vars));
            } else if (element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                if (!rulesAllow(obj, ctx)) {
                    continue;
                }
                JsonElement value = obj.get("value");
                if (value == null) {
                    continue;
                }
                if (value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) {
                    out.add(replacePlaceholders(value.getAsString(), vars));
                } else if (value.isJsonArray()) {
                    for (JsonElement v : value.getAsJsonArray()) {
                        if (v.isJsonPrimitive() && v.getAsJsonPrimitive().isString()) {
                            out.add(replacePlaceholders(v.getAsString(), vars));
                        }
                    }
                }
            }
        }
        return out;
    }

    private static String replacePlaceholders(String raw, Map<String, String> vars) {
        if (raw == null || raw.indexOf('$') < 0) {
            return raw == null ? "" : raw;
        }
        String result = raw;
        for (Map.Entry<String, String> entry : vars.entrySet()) {
            String token = "${" + entry.getKey() + "}";
            if (result.contains(token)) {
                result = result.replace(token, entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return result;
    }

    static boolean rulesAllow(JsonObject container, RuleContext ctx) {
        if (container == null || !container.has("rules")) {
            return true;
        }
        JsonElement rulesElement = container.get("rules");
        if (!rulesElement.isJsonArray()) {
            return true;
        }
        JsonArray rules = rulesElement.getAsJsonArray();
        if (rules.isEmpty()) {
            return true;
        }
        boolean allowed = false;
        for (JsonElement ruleElement : rules) {
            if (!ruleElement.isJsonObject()) {
                continue;
            }
            JsonObject rule = ruleElement.getAsJsonObject();
            if (ruleMatches(rule, ctx)) {
                allowed = "allow".equalsIgnoreCase(string(rule, "action"));
            }
        }
        return allowed;
    }

    private static boolean ruleMatches(JsonObject rule, RuleContext ctx) {
        if (rule.has("os") && rule.get("os").isJsonObject()) {
            JsonObject os = rule.getAsJsonObject("os");
            String name = string(os, "name");
            if (!name.isBlank() && !name.equalsIgnoreCase(ctx.osName)) {
                return false;
            }
            String arch = string(os, "arch");
            if (!arch.isBlank() && !arch.equalsIgnoreCase(ctx.osArchMojang)) {
                return false;
            }
            String version = string(os, "version");
            if (!version.isBlank()) {
                try {
                    if (!Pattern.compile(version).matcher(ctx.osVersion).find()) {
                        return false;
                    }
                } catch (RuntimeException e) {
                    return false;
                }
            }
        }
        if (rule.has("features") && rule.get("features").isJsonObject()) {
            JsonObject features = rule.getAsJsonObject("features");
            for (String key : features.keySet()) {
                boolean required;
                try {
                    required = features.get(key).getAsBoolean();
                } catch (RuntimeException e) {
                    required = false;
                }
                boolean actual = ctx.features.getOrDefault(key, false);
                if (actual != required) {
                    return false;
                }
            }
        }
        return true;
    }

    static final class RuleContext {
        final String osName;
        final String osArchRaw;
        final String osArchMojang;
        final String osVersion;
        final boolean is64Bit;
        final Map<String, Boolean> features = new HashMap<>();

        private RuleContext(String osName, String osArchRaw, String osArchMojang, String osVersion, boolean is64Bit) {
            this.osName = osName;
            this.osArchRaw = osArchRaw;
            this.osArchMojang = osArchMojang;
            this.osVersion = osVersion;
            this.is64Bit = is64Bit;
            features.put("is_demo_user", false);
            features.put("has_custom_resolution", false);
            features.put("has_quick_plays_support", false);
            features.put("is_quick_play_singleplayer", false);
            features.put("is_quick_play_multiplayer", false);
            features.put("is_quick_play_realms", false);
        }

        static RuleContext current() {
            String osNameProp = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            String osName = osNameProp.contains("win") ? "windows"
                    : (osNameProp.contains("mac") || osNameProp.contains("darwin") ? "osx" : "linux");
            String archRaw = System.getProperty("os.arch", "amd64").toLowerCase(Locale.ROOT);
            String mojangArch;
            if (archRaw.contains("aarch64") || archRaw.contains("arm64")) {
                mojangArch = "arm64";
            } else if (archRaw.equals("x86") || archRaw.equals("i386") || archRaw.equals("i686")) {
                mojangArch = "x86";
            } else {
                mojangArch = "x86_64";
            }
            boolean is64 = archRaw.contains("64") || archRaw.contains("aarch64");
            return new RuleContext(osName, archRaw, mojangArch, System.getProperty("os.version", ""), is64);
        }
    }

    // ---------------------------------------------------------------------
    // Утилиты
    // ---------------------------------------------------------------------

    JsonObject readJsonObject(Path file) throws LaunchException {
        try {
            String raw = Files.readString(file, StandardCharsets.UTF_8);
            JsonElement element = com.google.gson.JsonParser.parseString(raw);
            if (!element.isJsonObject()) {
                throw new LaunchException("Файл профиля не является JSON-объектом: " + file);
            }
            return element.getAsJsonObject();
        } catch (JsonParseException | IOException e) {
            throw new LaunchException("Не удалось прочитать JSON профиля " + file + ": " + e.getMessage(), e);
        }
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

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : (b == null ? "" : b);
    }

    private static String stripJson(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".json")
                ? name.substring(0, name.length() - 5) : name;
    }
}
