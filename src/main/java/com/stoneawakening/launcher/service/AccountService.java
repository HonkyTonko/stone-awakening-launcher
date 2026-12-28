package com.stoneawakening.launcher.service;

import com.google.gson.JsonObject;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.AuthResult;
import com.stoneawakening.launcher.model.Session;
import com.stoneawakening.launcher.model.SessionCheck;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.UUID;

/**
 * Авторизация через Stone Awakening Accounts API (Cloudflare Worker + D1), сохранение сессии
 * и локальный скин из PNG.
 *
 * <p>Эндпоинты: {@code POST /api/login} ({@code username}, {@code password} → {@code token}, {@code user}),
 * {@code GET /api/me} (заголовок {@code Authorization: Bearer <token>}), {@code POST /api/logout}.
 * Пароль по сети передаётся только по HTTPS и никогда не сохраняется на диск.</p>
 *
 * <p>Скин хранится локально: {@code cache\skin.png} — исходный PNG игрока,
 * {@code cache\head.png} — голова для меню, построенная из лица этого скина.</p>
 */
public final class AccountService {

    private final LauncherPaths paths;
    private final JsonStore json;
    private final NetworkClient network;
    private final SettingsService settingsService;

    public AccountService(LauncherPaths paths, JsonStore json, NetworkClient network,
                          SettingsService settingsService) {
        this.paths = paths;
        this.json = json;
        this.network = network;
        this.settingsService = settingsService;
    }

    /** Загружает сохранённую сессию, если она есть и не повреждена. */
    public Session loadSession() {
        try {
            Session session = json.read(paths.sessionFile(), Session.class);
            if (session == null || session.getAccount() == null
                    || session.getAccount().username().isBlank()) {
                return null;
            }
            return session;
        } catch (Exception e) {
            AppLog.warn("Не удалось прочитать session.json: " + e.getMessage());
            return null;
        }
    }

    /**
     * Вход по никнейму и паролю через Stone Awakening Accounts API: POST /api/login
     * с телом {@code {"username": "...", "password": "..."}}. Тот же аккаунт, что и на сайте.
     */
    public AuthResult loginOnline(String login, String password, boolean rememberMe) {
        String cleanLogin = login == null ? "" : login.trim();
        if (cleanLogin.isEmpty()) {
            return AuthResult.failure("Введите никнейм.");
        }
        if (!AppConfig.isValidNickname(cleanLogin)) {
            return AuthResult.failure("Никнейм: " + AppConfig.NICKNAME_RULE + ".");
        }
        if (password == null || password.isEmpty()) {
            return AuthResult.failure("Введите пароль.");
        }
        String base = AppConfig.workerApiUrl();
        if (AppConfig.isWorkerPlaceholder(base)) {
            return AuthResult.failure("Сервер авторизации не настроен (WORKER_API_URL). Укажите адрес API.");
        }
        JsonObject body = new JsonObject();
        body.addProperty("username", cleanLogin);
        body.addProperty("password", password);

        try {
            NetworkClient.JsonResponse response = network.postJson(base + "/api/login", body, 20);
            if (!response.ok()) {
                return AuthResult.failure(loginErrorMessage(response));
            }
            JsonObject data = response.body();
            String token = string(data, "token");
            JsonObject user = data != null && data.has("user") && data.get("user").isJsonObject()
                    ? data.getAsJsonObject("user") : null;
            String username = user == null ? "" : string(user, "username");
            if (token.isBlank() || username.isBlank()) {
                return AuthResult.failure("Сервер вернул неполные данные аккаунта.");
            }
            Account account = new Account(
                    username,
                    offlineStyleUuid(username),
                    token,
                    "online",
                    "",
                    "",
                    cleanLogin,
                    false);

            var settings = settingsService.settings();
            settings.setLastLogin(cleanLogin);
            settingsService.save();
            persistSession(account, rememberMe);
            AppLog.info("Выполнен вход через Stone Awakening Accounts API: " + username);
            return AuthResult.ok(account);
        } catch (IllegalArgumentException e) {
            return AuthResult.failure("Некорректный адрес сервера авторизации.");
        } catch (IOException e) {
            AppLog.warn("Ошибка сети при входе: " + e.getMessage());
            return AuthResult.networkFailure("Не удалось связаться с сервером авторизации. "
                    + "Проверьте подключение к интернету.");
        }
    }

    /** Понятное сообщение об ошибке входа: сначала текст сервера, затем запасные варианты. */
    private static String loginErrorMessage(NetworkClient.JsonResponse response) {
        String message = response.message("");
        if (!message.isBlank()) {
            return message;
        }
        if (response.statusCode() >= 500) {
            return "Сервер авторизации временно недоступен. Попробуйте позже.";
        }
        return "Не удалось выполнить вход. Проверьте никнейм и пароль.";
    }

    /** UUID игрока как в Minecraft для заданного ника (OfflinePlayer:<ник>). */
    static String offlineStyleUuid(String username) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + username).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /**
     * Оффлайн-вход: никнейм 3–16 символов [A-Za-z0-9_], UUID как в Minecraft (OfflinePlayer).
     */
    public AuthResult offlineLogin(String nickname, boolean rememberMe) {
        String name = nickname == null ? "" : nickname.trim();
        if (!AppConfig.isValidNickname(name)) {
            return AuthResult.failure("Никнейм для оффлайн-режима: " + AppConfig.NICKNAME_RULE + ".");
        }
        Account account = new Account(name, offlineStyleUuid(name), "0", "offline", "", "", name, true);

        var settings = settingsService.settings();
        settings.setLastLogin(name);
        settingsService.save();
        persistSession(account, rememberMe);
        AppLog.info("Выполнен оффлайн-вход: " + name);
        return AuthResult.ok(account);
    }

    /** Проверяет сохранённую сессию. Оффлайн-сессия валидна локально. */
    public SessionCheck validateSession(Session session) {
        if (session == null || session.getAccount() == null) {
            return SessionCheck.invalid("Сессия не найдена.");
        }
        Account saved = session.getAccount();
        if (saved.offline()) {
            return SessionCheck.ok(saved);
        }
        String base = AppConfig.workerApiUrl();
        if (AppConfig.isWorkerPlaceholder(base)) {
            return SessionCheck.networkFailure("Сервер авторизации не настроен. Войдите заново.");
        }
        if (saved.accessToken().isBlank()) {
            return SessionCheck.invalid("Сессия устарела. Войдите снова.");
        }
        try {
            NetworkClient.JsonResponse response = network.getJson(base + "/api/me", saved.accessToken(), 15);
            if (response.ok() && response.body() != null) {
                JsonObject user = response.body().has("user") && response.body().get("user").isJsonObject()
                        ? response.body().getAsJsonObject("user") : null;
                String username = user == null ? "" : string(user, "username");
                if (username.isBlank()) {
                    return SessionCheck.invalid("Сервер вернул неполные данные аккаунта.");
                }
                Account updated = saved.withProfile(
                        username,
                        offlineStyleUuid(username),
                        saved.skinHeadUrl(),
                        saved.skinTextureUrl());
                if (session.isRememberMe()) {
                    persistSession(updated, true);
                }
                return SessionCheck.ok(updated);
            }
            if (response.statusCode() == 401 || response.statusCode() == 403) {
                return SessionCheck.invalid(response.message("Сессия истекла. Войдите снова."));
            }
            if (response.statusCode() >= 500) {
                return SessionCheck.networkFailure("Сервер авторизации временно недоступен. Попробуйте позже.");
            }
            return SessionCheck.invalid(response.message("Не удалось подтвердить сессию. Войдите снова."));
        } catch (IllegalArgumentException e) {
            return SessionCheck.invalid("Некорректный адрес сервера авторизации.");
        } catch (IOException e) {
            AppLog.warn("Не удалось проверить сессию: " + e.getMessage());
            return SessionCheck.networkFailure("Сервер авторизации недоступен. Проверьте интернет и войдите снова.");
        }
    }

    /**
     * Удаляет session.json и в фоне отзывает токен на сервере (POST /api/logout).
     * Локальный скин в кэше сохраняется.
     */
    public void logout() {
        Session session = loadSession();
        try {
            Files.deleteIfExists(paths.sessionFile());
        } catch (IOException e) {
            AppLog.warn("Не удалось удалить session.json: " + e.getMessage());
        }
        if (session == null || session.getAccount() == null) {
            return;
        }
        Account account = session.getAccount();
        String base = AppConfig.workerApiUrl();
        if (account.offline() || account.accessToken().isBlank() || AppConfig.isWorkerPlaceholder(base)) {
            return;
        }
        String token = account.accessToken();
        Thread revoke = new Thread(() -> {
            try {
                network.postJson(base + "/api/logout", new JsonObject(), token, 5);
            } catch (Exception e) {
                AppLog.warn("Не удалось завершить сессию на сервере: " + e.getMessage());
            }
        }, "stoneawakening-logout");
        revoke.setDaemon(true);
        revoke.start();
    }

    private void persistSession(Account account, boolean rememberMe) {
        try {
            if (rememberMe) {
                json.write(paths.sessionFile(), new Session(account, true, Instant.now().toString()));
            } else {
                Files.deleteIfExists(paths.sessionFile());
            }
        } catch (IOException e) {
            AppLog.warn("Не удалось сохранить session.json: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Локальный скин из PNG
    // ------------------------------------------------------------------

    /**
     * Применяет локальный PNG-скин: проверяет размер (64×64 или 64×32),
     * сохраняет файл в cache\skin.png и строит cache\head.png из лица скина.
     *
     * @throws IllegalArgumentException если файл не подходит под формат скина Minecraft
     * @throws IOException если не удалось прочитать исходный файл или записать кэш
     */
    public void applyLocalSkin(Path sourcePng) throws IOException {
        if (sourcePng == null) {
            throw new IllegalArgumentException("файл не выбран");
        }
        byte[] bytes = Files.readAllBytes(sourcePng);
        SkinImages.applySkin(bytes, paths.cachedSkinFile(), paths.cachedHeadFile());
        AppLog.info("Применён локальный скин: " + sourcePng.getFileName());
    }

    /** Применяет скин из байтов PNG (используется тестами и QA-прогонами). */
    public void applyLocalSkin(byte[] pngBytes) throws IOException {
        SkinImages.applySkin(pngBytes, paths.cachedSkinFile(), paths.cachedHeadFile());
        AppLog.info("Применён локальный скин из PNG (" + pngBytes.length + " байт)");
    }

    /**
     * Перестраивает head.png по skin.png; если скина нет или он повреждён,
     * устаревшая голова удаляется.
     *
     * @return true, если голова построена из локального скина
     */
    public boolean ensureHeadFromSkin() {
        return SkinImages.ensureHeadFromSkin(paths.cachedSkinFile(), paths.cachedHeadFile());
    }

    /** true, если в кэше есть корректный локальный скин skin.png. */
    public boolean hasCachedSkin() {
        return SkinImages.readSkin(paths.cachedSkinFile()) != null;
    }

    /** true, если head.png существует (строится из skin.png). */
    public boolean hasCachedHead() {
        return Files.isRegularFile(paths.cachedHeadFile());
    }

    public Path cachedSkinFile() {
        return paths.cachedSkinFile();
    }

    public Path cachedHeadFile() {
        return paths.cachedHeadFile();
    }

    private static String string(JsonObject o, String key) {
        return o != null && o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }
}
