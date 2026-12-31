package com.stoneawakening.launcher.model;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.i18n.L10n;

/**
 * Настройки лаунчера (launcher_config.json в %APPDATA%\.stoneawakening).
 */
public class LauncherSettings {

    private int ramMb = AppConfig.DEFAULT_RAM_MB;
    private boolean autoConnectToServer = false;
    private String serverAddress = AppConfig.DEFAULT_SERVER_ADDRESS;
    private boolean rememberMe = true;
    private String lastLogin = "";
    private boolean hideLauncherInGame = true;
    private String language = L10n.DEFAULT_LANGUAGE;
    private int windowWidth = AppConfig.DEFAULT_WINDOW_WIDTH;
    private int windowHeight = AppConfig.DEFAULT_WINDOW_HEIGHT;

    public LauncherSettings() {
    }

    public int getRamMb() {
        return ramMb;
    }

    public void setRamMb(int ramMb) {
        this.ramMb = ramMb <= AppConfig.RAM_AUTO ? AppConfig.RAM_AUTO : Math.max(AppConfig.MIN_RAM_MB, ramMb);
    }

    /** true, если выбран режим «Авто» (50% оперативной памяти компьютера). */
    public boolean isAutoRam() {
        return ramMb <= AppConfig.RAM_AUTO;
    }

    public boolean isAutoConnectToServer() {
        return autoConnectToServer;
    }

    public void setAutoConnectToServer(boolean autoConnectToServer) {
        this.autoConnectToServer = autoConnectToServer;
    }

    public String getServerAddress() {
        return serverAddress;
    }

    public void setServerAddress(String serverAddress) {
        this.serverAddress = serverAddress == null ? "" : serverAddress.trim();
    }

    public boolean isRememberMe() {
        return rememberMe;
    }

    public void setRememberMe(boolean rememberMe) {
        this.rememberMe = rememberMe;
    }

    public String getLastLogin() {
        return lastLogin;
    }

    public void setLastLogin(String lastLogin) {
        this.lastLogin = lastLogin == null ? "" : lastLogin.trim();
    }

    /** true, если окно лаунчера скрывается, пока запущена игра (включено по умолчанию). */
    public boolean isHideLauncherInGame() {
        return hideLauncherInGame;
    }

    public void setHideLauncherInGame(boolean hideLauncherInGame) {
        this.hideLauncherInGame = hideLauncherInGame;
    }

    /** Код языка интерфейса: {@code ru} (по умолчанию) или {@code en}. */
    public String getLanguage() {
        return L10n.normalizeLanguage(language);
    }

    public void setLanguage(String language) {
        this.language = L10n.normalizeLanguage(language);
    }

    public int getWindowWidth() {
        return windowWidth;
    }

    public void setWindowWidth(int windowWidth) {
        this.windowWidth = windowWidth > 0 ? windowWidth : AppConfig.DEFAULT_WINDOW_WIDTH;
    }

    public int getWindowHeight() {
        return windowHeight;
    }

    public void setWindowHeight(int windowHeight) {
        this.windowHeight = windowHeight > 0 ? windowHeight : AppConfig.DEFAULT_WINDOW_HEIGHT;
    }
}
