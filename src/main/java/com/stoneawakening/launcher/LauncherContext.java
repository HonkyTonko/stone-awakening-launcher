package com.stoneawakening.launcher;

import com.stoneawakening.launcher.i18n.L10n;
import com.stoneawakening.launcher.service.AccountService;
import com.stoneawakening.launcher.service.FileSyncService;
import com.stoneawakening.launcher.service.GameInstallService;
import com.stoneawakening.launcher.service.LaunchService;
import com.stoneawakening.launcher.service.LauncherUpdater;
import com.stoneawakening.launcher.service.ManifestService;
import com.stoneawakening.launcher.service.ModService;
import com.stoneawakening.launcher.service.NetworkClient;
import com.stoneawakening.launcher.service.SettingsService;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;

/** Ручная сборка зависимостей приложения (без сторонних DI-контейнеров). */
public final class LauncherContext {

    public final LauncherPaths paths;
    public final JsonStore json;
    public final NetworkClient network;
    public final SettingsService settingsService;
    public final AccountService accountService;
    public final ManifestService manifestService;
    public final FileSyncService fileSyncService;
    public final ModService modService;
    public final LauncherUpdater launcherUpdater;
    public final LaunchService launchService;
    public final GameInstallService gameInstallService;

    private LauncherContext(LauncherPaths paths) {
        this.paths = paths;
        this.json = new JsonStore();
        this.network = new NetworkClient(json);
        this.settingsService = new SettingsService(paths, json);
        L10n.setLanguage(settingsService.settings().getLanguage());
        this.accountService = new AccountService(paths, json, network, settingsService);
        this.manifestService = new ManifestService(network, json);
        this.fileSyncService = new FileSyncService(paths, json, network);
        this.modService = new ModService(paths, json);
        this.launcherUpdater = new LauncherUpdater(network);
        this.launchService = new LaunchService(paths, json);
        this.gameInstallService = new GameInstallService(paths, network, json);
    }

    public static LauncherContext create(LauncherPaths paths) {
        AppLog.init(paths.logsDir());
        return new LauncherContext(paths);
    }

    public com.stoneawakening.launcher.model.LauncherSettings settings() {
        return settingsService.settings();
    }
}
