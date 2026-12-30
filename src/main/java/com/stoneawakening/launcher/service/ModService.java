package com.stoneawakening.launcher.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.ModInfo;
import com.stoneawakening.launcher.model.ServerFilesCache;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.Hashes;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.AccessDeniedException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Просмотр установленных модов, разделение на серверные и личные, включение/выключение.
 */
public final class ModService {

    private static final int MAX_META_BYTES = 128 * 1024;
    /** Максимальный размер .jar-мода, добавляемого перетаскиванием (256 МБ). */
    private static final long MAX_IMPORT_BYTES = 256L * 1024L * 1024L;
    private static final Pattern VERSION_IN_NAME = Pattern.compile(
            "(?i)(?:^|[-_+])(v?\\d+(?:\\.\\d+)+(?:[-+][A-Za-z0-9._-]+)?)$");

    /** Итог добавления личного мода перетаскиванием. */
    public enum ImportStatus { ADDED, REPLACED, SAME, REJECTED }

    /** Результат добавления одного .jar-файла в папку mods. */
    public record ImportResult(String fileName, ImportStatus status, String detail) {
        public boolean ok() {
            return status != ImportStatus.REJECTED;
        }
    }

    private final LauncherPaths paths;
    private final JsonStore json;

    public ModService(LauncherPaths paths, JsonStore json) {
        this.paths = paths;
        this.json = json;
    }

    /** Сканирует mods/ и возвращает все моды (и .jar, и .jar.disabled). */
    public List<ModInfo> scanMods() {
        Path modsDir = paths.modsDir();
        if (!Files.isDirectory(modsDir)) {
            return List.of();
        }
        Set<String> managed = loadManagedModPaths();

        class Found {
            Path file;
            boolean enabled;
        }
        Map<String, Found> byBaseName = new LinkedHashMap<>();
        try (var stream = Files.list(modsDir)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                String fileName = file.getFileName().toString();
                String lower = fileName.toLowerCase(Locale.ROOT);
                boolean disabled = lower.endsWith(".jar.disabled");
                boolean enabled = lower.endsWith(".jar");
                if (!disabled && !enabled) {
                    return;
                }
                String baseName = disabled ? fileName.substring(0, fileName.length() - ".disabled".length()) : fileName;
                Found existing = byBaseName.get(baseName.toLowerCase(Locale.ROOT));
                if (existing == null || (enabled && !existing.enabled)) {
                    Found found = new Found();
                    found.file = file;
                    found.enabled = enabled;
                    byBaseName.put(baseName.toLowerCase(Locale.ROOT), found);
                }
            });
        } catch (IOException e) {
            AppLog.warn("Не удалось прочитать папку mods: " + e.getMessage());
            return List.of();
        }

        List<ModInfo> mods = new ArrayList<>();
        for (Found found : byBaseName.values()) {
            String fileName = found.file.getFileName().toString();
            String baseName = found.enabled
                    ? fileName
                    : fileName.substring(0, fileName.length() - ".disabled".length());
            Metadata meta = readMetadata(found.file, baseName);
            boolean serverManaged = managed.contains("mods/" + baseName);
            mods.add(new ModInfo(baseName, found.file, meta.name, meta.version, meta.description,
                    serverManaged, found.enabled));
        }
        mods.sort(Comparator
                .comparing(ModInfo::serverManaged).reversed()
                .thenComparing(m -> m.displayName().toLowerCase(Locale.ROOT)));
        return mods;
    }

    /** Переключает мод, переименовывая .jar <-> .jar.disabled. Кэш серверных файлов не меняется. */
    public ModInfo toggleMod(ModInfo mod) throws IOException {
        if (mod == null) {
            throw new IOException(Text.MOD_ERROR_NOT_SELECTED.tr());
        }
        Path modsDir = paths.modsDir().toAbsolutePath().normalize();
        Path current = mod.file().toAbsolutePath().normalize();
        if (!current.startsWith(modsDir) || !Files.isRegularFile(current)) {
            throw new IOException(Text.MOD_ERROR_FILE_NOT_FOUND.tr(mod.baseName()));
        }
        Path enabledPath = modsDir.resolve(mod.baseName());
        Path disabledPath = modsDir.resolve(mod.baseName() + ".disabled");
        Path target;
        boolean newEnabled;
        if (mod.enabled()) {
            target = disabledPath;
            newEnabled = false;
        } else {
            target = enabledPath;
            newEnabled = true;
        }
        Files.move(current, target, StandardCopyOption.REPLACE_EXISTING);
        AppLog.info((newEnabled ? "Включён" : "Отключён") + " мод: " + mod.baseName()
                + (mod.serverManaged() ? " (серверный, состояние сохранено)" : " (личный)"));
        return mod.withEnabled(newEnabled, target);
    }

    /**
     * Добавляет личный мод из .jar-файла (например, перетащенного в список вкладки «Моды»).
     * Файл проверяется как JAR и атомарно копируется в mods/ под своим именем; в белый список
     * серверных файлов он не попадает и остаётся личным. Одноимённый файл заменяется,
     * парный .jar.disabled удаляется, повторное добавление того же файла ничего не меняет.
     */
    public ImportResult importPersonalMod(Path source) {
        if (source == null || source.getFileName() == null) {
            return new ImportResult("", ImportStatus.REJECTED, Text.MOD_IMPORT_NO_FILE.tr());
        }
        String fileName = source.getFileName().toString();
        if (!fileName.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_ONLY_JAR.tr());
        }
        Path src = source.toAbsolutePath().normalize();
        try {
            if (!Files.isRegularFile(src)) {
                return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_NOT_FOUND.tr());
            }
            long size = Files.size(src);
            if (size <= 0) {
                return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_EMPTY.tr());
            }
            if (size > MAX_IMPORT_BYTES) {
                return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_TOO_BIG.tr());
            }
            if (!isReadableJar(src)) {
                return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_CORRUPT.tr());
            }
            Path modsDir = paths.modsDir().toAbsolutePath().normalize();
            Files.createDirectories(modsDir);
            Path target = modsDir.resolve(fileName).normalize();
            if (!modsDir.equals(target.getParent())) {
                return new ImportResult(fileName, ImportStatus.REJECTED, Text.MOD_IMPORT_BAD_NAME.tr());
            }
            Path disabled = modsDir.resolve(fileName + ".disabled");
            if (Files.isRegularFile(target) && sameContent(src, target)) {
                Files.deleteIfExists(disabled);
                return new ImportResult(fileName, ImportStatus.SAME, Text.MOD_IMPORT_ALREADY.tr());
            }
            boolean replace = Files.isRegularFile(target);
            Path tmp = Files.createTempFile(modsDir, ".mod-import-", ".tmp");
            try {
                Files.copy(src, tmp, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(tmp);
            }
            Files.deleteIfExists(disabled);
            ImportStatus status = replace ? ImportStatus.REPLACED : ImportStatus.ADDED;
            AppLog.info((replace ? "Заменён" : "Добавлен") + " личный мод: " + fileName);
            return new ImportResult(fileName, status, "");
        } catch (AccessDeniedException e) {
            return new ImportResult(fileName, ImportStatus.REJECTED,
                    Text.MOD_IMPORT_ACCESS_DENIED.tr());
        } catch (IOException | RuntimeException e) {
            String message = e.getMessage();
            return new ImportResult(fileName, ImportStatus.REJECTED,
                    message == null || message.isBlank() ? Text.MOD_IMPORT_COPY_ERROR.tr() : message);
        }
    }

    /** true, если файл открывается как JAR/ZIP-архив. */
    private static boolean isReadableJar(Path file) {
        try (JarFile ignored = new JarFile(file.toFile())) {
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean sameContent(Path a, Path b) {
        try {
            return Files.size(a) == Files.size(b) && Files.mismatch(a, b) == -1L;
        } catch (IOException e) {
            return false;
        }
    }

    /** Пути серверных модов из белого списка (для тестов и интерфейса). */
    public Set<String> loadManagedModPaths() {
        Set<String> managed = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        try {
            ServerFilesCache cache = json.read(paths.serverFilesCacheFile(), ServerFilesCache.class);
            if (cache != null) {
                for (ServerFilesCache.Entry entry : cache.getFiles()) {
                    if (entry == null || entry.getPath() == null) {
                        continue;
                    }
                    try {
                        String rel = Hashes.normalizeCachePath(entry.getPath());
                        if (rel.toLowerCase(Locale.ROOT).startsWith("mods/")
                                && rel.toLowerCase(Locale.ROOT).endsWith(".jar")) {
                            managed.add(rel);
                        }
                    } catch (IllegalArgumentException ignored) {
                        // некорректный путь в кэше не считаем модом
                    }
                }
            }
        } catch (Exception e) {
            AppLog.warn("Не удалось прочитать кэш серверных файлов для списка модов: " + e.getMessage());
        }
        return managed;
    }

    private Metadata readMetadata(Path file, String baseName) {
        String manifestTitle = "";
        String manifestVersion = "";
        try (JarFile jar = new JarFile(file.toFile())) {
            if (jar.getManifest() != null) {
                Attributes attrs = jar.getManifest().getMainAttributes();
                manifestTitle = safe(attrs.getValue("Implementation-Title"));
                manifestVersion = safe(attrs.getValue("Implementation-Version"));
            }

            // Fabric / Quilt
            JarEntry fabric = jar.getJarEntry("fabric.mod.json");
            if (fabric != null) {
                try (InputStream in = jar.getInputStream(fabric)) {
                    String raw = readLimited(in, MAX_META_BYTES);
                    JsonElement parsed = JsonParser.parseString(raw);
                    if (parsed.isJsonObject()) {
                        JsonObject obj = parsed.getAsJsonObject();
                        String name = primitive(obj, "name");
                        String version = primitive(obj, "version");
                        String description = primitive(obj, "description");
                        if (name.isBlank()) {
                            name = manifestTitle;
                        }
                        return new Metadata(
                                name.isBlank() ? prettyName(baseName) : name,
                                version.isBlank() ? manifestVersion : version,
                                cleanDescription(description));
                    }
                } catch (Exception ignored) {
                    // пробуем следующие источники
                }
            }

            // NeoForge / Forge (META-INF/neoforge.mods.toml или META-INF/mods.toml)
            for (String entryName : new String[]{"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
                JarEntry toml = jar.getJarEntry(entryName);
                if (toml != null) {
                    try (InputStream in = jar.getInputStream(toml)) {
                        String raw = readLimited(in, MAX_META_BYTES);
                        Metadata meta = parseTomlMetadata(raw, manifestTitle, manifestVersion, baseName);
                        if (meta != null) {
                            return meta;
                        }
                    } catch (Exception ignored) {
                        // пробуем fallback
                    }
                }
            }
        } catch (Exception e) {
            // повреждённый или не-zip файл — используем имя файла
        }
        return new Metadata(
                manifestTitle.isBlank() ? prettyName(baseName) : manifestTitle,
                manifestVersion.isBlank() ? extractVersion(baseName) : manifestVersion,
                "");
    }

    private Metadata parseTomlMetadata(String raw, String manifestTitle, String manifestVersion, String baseName) {
        boolean inMods = false;
        String name = "";
        String version = "";
        String description = "";
        for (String rawLine : raw.split("\\R")) {
            String line = rawLine.trim();
            if (line.startsWith("[[")) {
                inMods = line.replace(" ", "").equalsIgnoreCase("[[mods]]");
                continue;
            }
            if (!inMods || line.startsWith("#") || line.isEmpty() || line.startsWith("[")) {
                continue;
            }
            int eq = line.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = line.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String value = stripTomlValue(line.substring(eq + 1).trim());
            switch (key) {
                case "displayname" -> {
                    if (name.isEmpty()) {
                        name = value;
                    }
                }
                case "version" -> {
                    if (version.isEmpty()) {
                        version = value;
                    }
                }
                case "description" -> {
                    if (description.isEmpty()) {
                        description = value;
                    }
                }
                default -> {
                }
            }
        }
        if (name.isBlank() && version.isBlank() && description.isBlank()) {
            return null;
        }
        if (name.isBlank()) {
            name = manifestTitle.isBlank() ? prettyName(baseName) : manifestTitle;
        }
        if (version.isBlank() || version.contains("${file.jarVersion}")) {
            version = manifestVersion.isBlank() ? extractVersion(baseName) : manifestVersion;
        }
        if (version.startsWith("${") && version.endsWith("}")) {
            version = extractVersion(baseName);
        }
        return new Metadata(name, version, cleanDescription(description));
    }

    private static String stripTomlValue(String value) {
        String v = value.trim();
        // Убираем комментарий вне кавычек (упрощённо: до первого #, если строка не в кавычках).
        if (v.startsWith("\"\"\"") || v.startsWith("'''")) {
            String q = v.substring(0, 3);
            v = v.substring(3);
            int end = v.indexOf(q);
            if (end >= 0) {
                v = v.substring(0, end);
            }
            return v.trim();
        }
        if (v.startsWith("\"") || v.startsWith("'")) {
            char q = v.charAt(0);
            StringBuilder sb = new StringBuilder();
            for (int i = 1; i < v.length(); i++) {
                char c = v.charAt(i);
                if (c == '\\' && q == '"' && i + 1 < v.length()) {
                    i++;
                    sb.append(v.charAt(i));
                    continue;
                }
                if (c == q) {
                    break;
                }
                sb.append(c);
            }
            return sb.toString().trim();
        }
        int hash = v.indexOf('#');
        if (hash >= 0) {
            v = v.substring(0, hash).trim();
        }
        return v;
    }

    private static String cleanDescription(String description) {
        if (description == null) {
            return "";
        }
        String cleaned = description.replaceAll("\\s+", " ").trim();
        return cleaned.length() > 260 ? cleaned.substring(0, 257) + "…" : cleaned;
    }

    private static String primitive(JsonObject obj, String key) {
        if (obj == null || !obj.has(key)) {
            return "";
        }
        JsonElement el = obj.get(key);
        return el.isJsonPrimitive() ? el.getAsString().trim() : "";
    }

    private static String prettyName(String baseName) {
        String s = baseName;
        if (s.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            s = s.substring(0, s.length() - 4);
        }
        s = s.replace('_', ' ').replace('-', ' ').replaceAll("\\s+", " ").trim();
        if (s.isEmpty()) {
            return baseName;
        }
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String extractVersion(String baseName) {
        String s = baseName;
        if (s.toLowerCase(Locale.ROOT).endsWith(".jar")) {
            s = s.substring(0, s.length() - 4);
        }
        Matcher matcher = VERSION_IN_NAME.matcher(s);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static String readLimited(InputStream in, int maxBytes) throws IOException {
        byte[] bytes = in.readNBytes(maxBytes + 1);
        if (bytes.length > maxBytes) {
            throw new IOException(Text.MOD_ERR_META_TOO_BIG.tr());
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private record Metadata(String name, String version, String description) {
    }
}
