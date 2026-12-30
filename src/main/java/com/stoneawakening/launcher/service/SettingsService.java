package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.i18n.L10n;
import com.stoneawakening.launcher.model.LauncherSettings;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;

/** Загрузка и сохранение launcher_config.json. */
public final class SettingsService {

    private final LauncherPaths paths;
    private final JsonStore json;
    private LauncherSettings settings;

    public SettingsService(LauncherPaths paths, JsonStore json) {
        this.paths = paths;
        this.json = json;
        this.settings = load();
    }

    public LauncherSettings settings() {
        return settings;
    }

    private LauncherSettings load() {
        LauncherSettings loaded = null;
        try {
            loaded = json.read(paths.launcherConfigFile(), LauncherSettings.class);
        } catch (Exception e) {
            AppLog.warn("Не удалось прочитать launcher_config.json: " + e.getMessage());
            // Повреждённый конфиг сохраняем рядом, чтобы не потерять данные игрока.
            try {
                java.nio.file.Path broken = paths.launcherConfigFile()
                        .resolveSibling("launcher_config.broken.json");
                java.nio.file.Files.copy(paths.launcherConfigFile(), broken,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
                // не критично
            }
        }
        if (loaded == null) {
            loaded = new LauncherSettings();
        }
        int ram = loaded.getRamMb();
        if (ram < AppConfig.RAM_AUTO || (ram > AppConfig.RAM_AUTO && ram < AppConfig.MIN_RAM_MB)) {
            loaded.setRamMb(AppConfig.DEFAULT_RAM_MB);
        }
        if (loaded.getServerAddress() == null) {
            loaded.setServerAddress(AppConfig.DEFAULT_SERVER_ADDRESS);
        }
        loaded.setLanguage(L10n.normalizeLanguage(loaded.getLanguage()));
        return loaded;
    }

    public void save() {
        try {
            json.write(paths.launcherConfigFile(), settings);
        } catch (IOException e) {
            AppLog.error("Не удалось сохранить launcher_config.json", e);
        }
    }
}
