package com.stoneawakening.launcher.model;

import com.stoneawakening.launcher.i18n.Text;

import java.nio.file.Path;

/**
 * Описание мода для вкладки «Моды».
 *
 * @param baseName      имя файла без суффикса .disabled (например, create-1.21.1.jar)
 * @param file          фактический файл на диске (может заканчиваться на .jar.disabled)
 * @param displayName   человекочитаемое название из метаданных
 * @param version       версия из метаданных (может быть пустой)
 * @param description   описание из метаданных (может быть пустой)
 * @param serverManaged true, если путь есть в server_files_cache.json
 * @param enabled       true, если мод включён
 */
public record ModInfo(
        String baseName,
        Path file,
        String displayName,
        String version,
        String description,
        boolean serverManaged,
        boolean enabled) {

    public ModInfo withEnabled(boolean newEnabled, Path newFile) {
        return new ModInfo(baseName, newFile, displayName, version, description, serverManaged, newEnabled);
    }

    public String metaLine() {
        StringBuilder sb = new StringBuilder();
        if (version != null && !version.isBlank()) {
            sb.append(Text.MOD_META_VERSION.tr(version));
        }
        if (!sb.isEmpty()) {
            sb.append("  ·  ");
        }
        sb.append(baseName);
        return sb.toString();
    }
}
