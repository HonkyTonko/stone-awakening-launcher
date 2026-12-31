package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.i18n.L10n;
import com.stoneawakening.launcher.model.LauncherSettings;
import com.stoneawakening.launcher.util.JsonStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SettingsServiceTest {

    @TempDir
    Path tmp;

    @AfterEach
    void restoreDefaultLanguage() {
        L10n.setLanguage(L10n.RUSSIAN);
    }

    @Test
    void autoRamModeIsSavedAndRestored() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        JsonStore json = new JsonStore();
        SettingsService first = new SettingsService(paths, json);
        assertFalse(first.settings().isAutoRam());
        assertEquals(AppConfig.DEFAULT_RAM_MB, first.settings().getRamMb());

        first.settings().setRamMb(AppConfig.RAM_AUTO);
        assertTrue(first.settings().isAutoRam());
        first.save();

        SettingsService reloaded = new SettingsService(paths, json);
        assertTrue(reloaded.settings().isAutoRam());
        assertEquals(AppConfig.RAM_AUTO, reloaded.settings().getRamMb());
    }

    @Test
    void oldConfigWithoutRamFieldUsesDefaultManualMemory() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        Files.writeString(paths.launcherConfigFile(), "{\"autoConnectToServer\":true}",
                StandardCharsets.UTF_8);
        SettingsService service = new SettingsService(paths, new JsonStore());
        assertFalse(service.settings().isAutoRam());
        assertEquals(AppConfig.DEFAULT_RAM_MB, service.settings().getRamMb());
        assertTrue(service.settings().isAutoConnectToServer());
    }

    @Test
    void manualRamBelowMinimumFallsBackToDefault() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        Files.writeString(paths.launcherConfigFile(), "{\"ramMb\":512}", StandardCharsets.UTF_8);
        SettingsService service = new SettingsService(paths, new JsonStore());
        LauncherSettings settings = service.settings();
        assertFalse(settings.isAutoRam());
        assertEquals(AppConfig.DEFAULT_RAM_MB, settings.getRamMb());
    }

    @Test
    void languageIsRussianByDefaultAndSavedAcrossReload() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        JsonStore json = new JsonStore();
        SettingsService first = new SettingsService(paths, json);
        assertEquals(L10n.RUSSIAN, first.settings().getLanguage());

        first.settings().setLanguage(L10n.ENGLISH);
        first.save();

        SettingsService reloaded = new SettingsService(paths, json);
        assertEquals(L10n.ENGLISH, reloaded.settings().getLanguage());
    }

    @Test
    void hideLauncherInGameIsEnabledByDefaultAndSavedAcrossReload() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        JsonStore json = new JsonStore();
        SettingsService first = new SettingsService(paths, json);
        assertTrue(first.settings().isHideLauncherInGame());

        // Старый конфиг без нового поля: поведение по умолчанию — скрывать лаунчер в игре.
        Files.writeString(paths.launcherConfigFile(), "{\"ramMb\":8192}", StandardCharsets.UTF_8);
        SettingsService old = new SettingsService(paths, json);
        assertTrue(old.settings().isHideLauncherInGame());

        old.settings().setHideLauncherInGame(false);
        old.save();
        SettingsService reloaded = new SettingsService(paths, json);
        assertFalse(reloaded.settings().isHideLauncherInGame());
        assertTrue(Files.readString(paths.launcherConfigFile(), StandardCharsets.UTF_8)
                .contains("\"hideLauncherInGame\": false"));

        reloaded.settings().setHideLauncherInGame(true);
        reloaded.save();
        assertTrue(new SettingsService(paths, json).settings().isHideLauncherInGame());
    }

    @Test
    void oldConfigWithoutLanguageFieldUsesRussianAndUnknownLanguageIsNormalized() throws Exception {
        LauncherPaths paths = LauncherPaths.of(tmp.resolve("launcher"), tmp.resolve("game"));
        Files.writeString(paths.launcherConfigFile(), "{\"ramMb\":8192}", StandardCharsets.UTF_8);
        SettingsService old = new SettingsService(paths, new JsonStore());
        assertEquals(L10n.RUSSIAN, old.settings().getLanguage());

        Files.writeString(paths.launcherConfigFile(), "{\"language\":\"de\"}", StandardCharsets.UTF_8);
        SettingsService unknown = new SettingsService(paths, new JsonStore());
        assertEquals(L10n.RUSSIAN, unknown.settings().getLanguage());
    }

}
