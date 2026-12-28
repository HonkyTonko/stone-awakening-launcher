package com.stoneawakening.launcher;

import com.stoneawakening.launcher.util.AppLog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Все пути лаунчера.
 *
 * <p>Каталог программы (лаунчера): exe/jar, runtime, authlib-injector.jar, готовые assets/,
 * libraries/, versions/. Рабочая папка игры: %APPDATA%\.stoneawakening.</p>
 */
public final class LauncherPaths {

    private final Path launcherDir;
    private final Path gameDir;
    private final Path assetsDir;
    private final Path librariesDir;
    private final Path versionsDir;
    private final Path modsDir;
    private final Path configDir;
    private final Path kubejsDir;
    private final Path resourcePacksDir;
    private final Path shaderPacksDir;
    private final Path savesDir;
    private final Path logsDir;
    private final Path cacheDir;
    private final Path nativesDir;

    private LauncherPaths(Path launcherDir, Path gameDir, Path assetsDir, Path librariesDir, Path versionsDir) {
        this.launcherDir = launcherDir.toAbsolutePath().normalize();
        this.gameDir = gameDir.toAbsolutePath().normalize();
        this.assetsDir = assetsDir.toAbsolutePath().normalize();
        this.librariesDir = librariesDir.toAbsolutePath().normalize();
        this.versionsDir = versionsDir.toAbsolutePath().normalize();

        this.modsDir = this.gameDir.resolve("mods");
        this.configDir = this.gameDir.resolve("config");
        this.kubejsDir = this.gameDir.resolve("kubejs");
        this.resourcePacksDir = this.gameDir.resolve("resourcepacks");
        this.shaderPacksDir = this.gameDir.resolve("shaderpacks");
        this.savesDir = this.gameDir.resolve("saves");
        this.logsDir = this.gameDir.resolve("logs");
        this.cacheDir = this.gameDir.resolve("cache");
        this.nativesDir = this.gameDir.resolve("natives").resolve("1.21.1-neoforge");
    }

    public static LauncherPaths createDefault() {
        Path launcherDir = resolveLauncherDir();
        Path gameDir = resolveGameDir();
        Path assetsDir = resolveBundledDir(AppConfig.PROP_ASSETS_DIR, "assets", launcherDir, gameDir);
        Path librariesDir = resolveBundledDir(AppConfig.PROP_LIBRARIES_DIR, "libraries", launcherDir, gameDir);
        Path versionsDir = resolveBundledDir(AppConfig.PROP_VERSIONS_DIR, "versions", launcherDir, gameDir);
        LauncherPaths paths = new LauncherPaths(launcherDir, gameDir, assetsDir, librariesDir, versionsDir);
        paths.ensureGameDirectories();
        return paths;
    }

    /** Удобный конструктор для тестов и нестандартных сборок. */
    public static LauncherPaths of(Path launcherDir, Path gameDir) {
        LauncherPaths paths = new LauncherPaths(
                launcherDir,
                gameDir,
                launcherDir.resolve("assets"),
                launcherDir.resolve("libraries"),
                launcherDir.resolve("versions"));
        paths.ensureGameDirectories();
        return paths;
    }

    private static Path resolveLauncherDir() {
        String override = AppConfig.firstNonBlank(
                System.getProperty(AppConfig.PROP_LAUNCHER_DIR),
                System.getenv(AppConfig.ENV_LAUNCHER_DIR));
        if (!override.isEmpty()) {
            return Path.of(override);
        }
        // jpackage выставляет jpackage.app-path на путь к .exe лаунчера.
        String appPath = System.getProperty("jpackage.app-path");
        if (appPath != null && !appPath.isBlank()) {
            Path exe = Path.of(appPath).toAbsolutePath().normalize();
            Path parent = exe.getParent();
            if (parent != null) {
                return parent;
            }
        }
        return Path.of(System.getProperty("user.dir", "."));
    }

    private static Path resolveGameDir() {
        String override = System.getProperty(AppConfig.PROP_GAME_DIR);
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        String appData = System.getenv("APPDATA");
        if (appData == null || appData.isBlank()) {
            appData = System.getProperty("user.home", ".");
        }
        return Path.of(appData, AppConfig.APP_DIR_NAME);
    }

    private static Path resolveBundledDir(String property, String folderName, Path launcherDir, Path gameDir) {
        String override = System.getProperty(property);
        if (override != null && !override.isBlank()) {
            return Path.of(override);
        }
        // Готовые assets/libraries/versions рядом с лаунчером используются напрямую.
        // Если их нет (обычная установка), версия Minecraft и NeoForge скачиваются
        // в папку игры — там же, где моды, конфиги и миры.
        Path local = launcherDir.resolve(folderName);
        if (Files.isDirectory(local)) {
            return local;
        }
        return gameDir.resolve(folderName);
    }

    public void ensureGameDirectories() {
        try {
            Files.createDirectories(gameDir);
            for (Path dir : List.of(gameDir.resolve("versions"), gameDir.resolve("assets"),
                    gameDir.resolve("libraries"), modsDir, configDir, kubejsDir, resourcePacksDir,
                    shaderPacksDir, savesDir, logsDir, cacheDir, cacheDir.resolve("downloads"))) {
                Files.createDirectories(dir);
            }
        } catch (IOException e) {
            AppLog.error("Не удалось создать рабочие папки игры", e);
        }
    }

    /** Все возможные места, где могут лежать готовые assets (по приоритету). */
    public List<Path> assetsCandidates() {
        return candidateDirs(AppConfig.PROP_ASSETS_DIR, "assets");
    }

    public List<Path> librariesCandidates() {
        return candidateDirs(AppConfig.PROP_LIBRARIES_DIR, "libraries");
    }

    public List<Path> versionsCandidates() {
        return candidateDirs(AppConfig.PROP_VERSIONS_DIR, "versions");
    }

    private List<Path> candidateDirs(String property, String folderName) {
        Set<Path> dirs = new LinkedHashSet<>();
        String override = System.getProperty(property);
        if (override != null && !override.isBlank()) {
            dirs.add(Path.of(override).toAbsolutePath().normalize());
        }
        dirs.add(launcherDir.resolve(folderName));
        dirs.add(gameDir.resolve(folderName));
        return new ArrayList<>(dirs);
    }

    /** Путь к authlib-injector.jar: сначала рядом с лаунчером, затем в папке игры. */
    public Path authlibInjectorJar() {
        Path local = launcherDir.resolve("authlib-injector.jar");
        if (Files.isRegularFile(local)) {
            return local;
        }
        Path game = gameDir.resolve("authlib-injector.jar");
        if (Files.isRegularFile(game)) {
            return game;
        }
        return local;
    }

    /**
     * Исполняемый файл Java для запуска игры и установщика NeoForge: встроенная runtime лаунчера,
     * runtime в папке игры, текущая Java, затем установленные в системе JDK 21 (и другие).
     */
    public Path findJavaExecutable() {
        boolean windows = System.getProperty("os.name", "").toLowerCase().contains("win");
        String exe = windows ? "java.exe" : "java";
        List<Path> bundled = new ArrayList<>();
        bundled.add(launcherDir.resolve("runtime").resolve("bin").resolve(exe));
        bundled.add(gameDir.resolve("runtime").resolve("bin").resolve(exe));
        String javaHome = System.getProperty("java.home");
        if (javaHome != null && !javaHome.isBlank()) {
            bundled.add(Path.of(javaHome, "bin", exe));
        }
        for (Path candidate : bundled) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        for (Path candidate : systemJavaCandidates(windows, exe)) {
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return bundled.get(bundled.size() - 1);
    }

    /**
     * Поиск Java в системе: JAVA_HOME, стандартные каталоги JDK/JRE (сначала версии 21),
     * затем каталоги из PATH. Нужен, если лаунчер запущен без встроенного java.exe.
     */
    private static List<Path> systemJavaCandidates(boolean windows, String exe) {
        LinkedHashSet<Path> result = new LinkedHashSet<>();
        String envJavaHome = System.getenv("JAVA_HOME");
        if (envJavaHome != null && !envJavaHome.isBlank()) {
            result.add(Path.of(envJavaHome, "bin", exe));
        }
        List<Path> homes = new ArrayList<>();
        if (windows) {
            List<Path> roots = new ArrayList<>();
            for (String base : new String[]{System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)")}) {
                if (base == null || base.isBlank()) {
                    continue;
                }
                for (String vendor : new String[]{"Java", "Eclipse Adoptium", "AdoptOpenJDK", "Microsoft", "Zulu",
                        "BellSoft", "Amazon Corretto", "Semeru", "OpenJDK", "Temurin"}) {
                    roots.add(Path.of(base, vendor));
                }
            }
            String localAppData = System.getenv("LOCALAPPDATA");
            if (localAppData != null && !localAppData.isBlank()) {
                roots.add(Path.of(localAppData, "Programs", "Eclipse Adoptium"));
                roots.add(Path.of(localAppData, "Programs", "Java"));
            }
            String userProfile = System.getenv("USERPROFILE");
            if (userProfile != null && !userProfile.isBlank()) {
                roots.add(Path.of(userProfile, ".jdks"));
            }
            collectJavaHomes(roots, exe, homes);
        } else if (System.getProperty("os.name", "").toLowerCase().contains("mac")) {
            collectJavaHomes(List.of(Path.of("/Library/Java/JavaVirtualMachines")), exe, homes, "Contents/Home");
            result.add(Path.of("/usr/bin", exe));
        } else {
            collectJavaHomes(List.of(Path.of("/usr/lib/jvm"), Path.of("/usr/java")), exe, homes);
            result.add(Path.of("/usr/bin", exe));
        }
        // JDK 21 в приоритете (Minecraft 1.21.1 и NeoForge 21.1.x), остальные — по убыванию имени.
        homes.sort((a, b) -> {
            String na = a.getFileName() == null ? "" : a.getFileName().toString();
            String nb = b.getFileName() == null ? "" : b.getFileName().toString();
            boolean a21 = na.contains("21");
            boolean b21 = nb.contains("21");
            if (a21 != b21) {
                return a21 ? -1 : 1;
            }
            return nb.compareToIgnoreCase(na);
        });
        for (Path home : homes) {
            result.add(home.resolve("bin").resolve(exe));
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv != null) {
            for (String entry : pathEnv.split(java.util.regex.Pattern.quote(java.io.File.pathSeparator))) {
                if (entry == null || entry.isBlank()) {
                    continue;
                }
                try {
                    Path dir = Path.of(entry.trim());
                    if (Files.isRegularFile(dir.resolve(exe))) {
                        result.add(dir.resolve(exe));
                    }
                } catch (RuntimeException ignored) {
                    // некорректная запись PATH
                }
            }
        }
        return new ArrayList<>(result);
    }

    private static void collectJavaHomes(List<Path> roots, String exe, List<Path> homes) {
        collectJavaHomes(roots, exe, homes, "");
    }

    private static void collectJavaHomes(List<Path> roots, String exe, List<Path> homes, String suffix) {
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (var stream = Files.list(root)) {
                for (Path dir : stream.filter(Files::isDirectory).toList()) {
                    Path home = suffix.isEmpty() ? dir : dir.resolve(suffix);
                    if (Files.isRegularFile(home.resolve("bin").resolve(exe))) {
                        homes.add(home);
                    }
                }
            } catch (IOException ignored) {
                // каталог недоступен
            }
        }
    }

    public Path launcherDir() {
        return launcherDir;
    }

    public Path gameDir() {
        return gameDir;
    }

    public Path assetsDir() {
        return assetsDir;
    }

    public Path librariesDir() {
        return librariesDir;
    }

    public Path versionsDir() {
        return versionsDir;
    }

    public Path modsDir() {
        return modsDir;
    }

    public Path configDir() {
        return configDir;
    }

    public Path kubejsDir() {
        return kubejsDir;
    }

    public Path resourcePacksDir() {
        return resourcePacksDir;
    }

    public Path shaderPacksDir() {
        return shaderPacksDir;
    }

    public Path savesDir() {
        return savesDir;
    }

    public Path logsDir() {
        return logsDir;
    }

    public Path cacheDir() {
        return cacheDir;
    }

    public Path cachedSkinFile() {
        return cacheDir.resolve("skin.png");
    }

    public Path cachedHeadFile() {
        return cacheDir.resolve("head.png");
    }

    public Path cacheDownloadDir() {
        return cacheDir.resolve("downloads");
    }

    public Path nativesDir() {
        return nativesDir;
    }

    public Path launcherConfigFile() {
        return gameDir.resolve("launcher_config.json");
    }

    public Path sessionFile() {
        return gameDir.resolve("session.json");
    }

    public Path serverFilesCacheFile() {
        return gameDir.resolve("server_files_cache.json");
    }

    public Path gameOutputLog() {
        return logsDir.resolve("launcher-game.log");
    }

    /** Закреплённое имя профиля для логов и интерфейса. */
    public String gameDirectoryDisplay() {
        return gameDir.toString();
    }
}
