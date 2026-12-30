package com.stoneawakening.launcher.service;

import com.google.gson.JsonParseException;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;
import com.stoneawakening.launcher.util.VersionComparator;

import java.io.IOException;

/** Загрузка и разбор manifest.json с GitHub. */
public final class ManifestService {

    private final NetworkClient network;
    private final JsonStore json;

    public ManifestService(NetworkClient network, JsonStore json) {
        this.network = network;
        this.json = json;
    }

    public Manifest fetchManifest() throws IOException {
        String url = AppConfig.manifestUrl();
        if (url == null || url.isBlank()) {
            throw new IOException(Text.MANIFEST_ERR_NO_URL.tr());
        }
        AppLog.info("Загрузка манифеста: " + url);
        String raw;
        try {
            raw = network.getString(url, AppConfig.MAX_MANIFEST_BYTES,
                    AppConfig.MANIFEST_REQUEST_TIMEOUT_SECONDS);
        } catch (IllegalArgumentException e) {
            throw new IOException(Text.MANIFEST_ERR_BAD_URL.tr(url), e);
        }
        Manifest manifest;
        try {
            manifest = json.fromJson(raw, Manifest.class);
        } catch (JsonParseException e) {
            throw new IOException(Text.MANIFEST_ERR_BAD_JSON.tr(e.getMessage()), e);
        }
        if (manifest == null) {
            throw new IOException(Text.MANIFEST_ERR_EMPTY.tr());
        }
        if (manifest.getLauncherVersion() == null || manifest.getLauncherVersion().isBlank()) {
            throw new IOException(Text.MANIFEST_ERR_NO_VERSION.tr());
        }
        manifest.setFiles(manifest.getFiles());
        return manifest;
    }

    /** true, если версия лаунчера в манифесте новее текущей. */
    public boolean isUpdateAvailable(Manifest manifest) {
        return manifest != null
                && VersionComparator.isNewer(AppConfig.CURRENT_LAUNCHER_VERSION, manifest.getLauncherVersion());
    }

    /**
     * true, если текущая версия лаунчера ниже минимально поддерживаемой ({@code minLauncherVersion}).
     * В этом случае обновление обязательно, кнопка «Позже» не показывается.
     */
    public boolean isUpdateRequired(Manifest manifest) {
        return manifest != null
                && manifest.getMinLauncherVersion() != null
                && !manifest.getMinLauncherVersion().isBlank()
                && VersionComparator.isNewer(AppConfig.CURRENT_LAUNCHER_VERSION, manifest.getMinLauncherVersion());
    }
}
