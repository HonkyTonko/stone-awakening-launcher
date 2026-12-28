package com.stoneawakening.launcher.service;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.AuthResult;
import com.stoneawakening.launcher.model.Session;
import com.stoneawakening.launcher.model.SessionCheck;
import com.stoneawakening.launcher.util.JsonStore;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AccountServiceTest {

    /** UUID как в Minecraft для ника Alex: OfflinePlayer:Alex. */
    private static final String UUID = "36532b5e-c442-3dbb-a24c-c7e55d0f979a";

    @TempDir
    Path tmp;

    private HttpServer server;
    private String baseUrl;
    private String previousWorkerUrl;
    private LauncherPaths paths;
    private JsonStore json;
    private SettingsService settingsService;
    private AccountService service;
    private volatile CountDownLatch logoutLatch = new CountDownLatch(0);
    private volatile String lastLogoutAuth;
    private volatile String lastMeAuth;

    @BeforeEach
    void setUp() throws Exception {
        previousWorkerUrl = System.getProperty(AppConfig.PROP_WORKER_URL);
        Path launcher = tmp.resolve("launcher");
        Files.createDirectories(launcher);
        paths = LauncherPaths.of(launcher, tmp.resolve("game"));
        json = new JsonStore();
        settingsService = new SettingsService(paths, json);

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        System.setProperty(AppConfig.PROP_WORKER_URL, baseUrl);
        service = new AccountService(paths, json, new NetworkClient(json), settingsService);
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
        if (previousWorkerUrl == null) {
            System.clearProperty(AppConfig.PROP_WORKER_URL);
        } else {
            System.setProperty(AppConfig.PROP_WORKER_URL, previousWorkerUrl);
        }
    }

    // ------------------------------------------------------------------
    // Mock Stone Awakening Accounts API (Cloudflare Worker + D1)
    // ------------------------------------------------------------------

    private static byte[] makePng(int w, int h) throws IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xFFFF0000);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Тестовый скин 64×64: красное лицо, заданный пиксель шляпы и синее туловище. */
    private static byte[] makeTestSkin(int overlayArgb) throws IOException {
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 8; y < 16; y++) {
            for (int x = 8; x < 16; x++) {
                image.setRGB(x, y, 0xFFFF0000);
            }
        }
        if (overlayArgb != 0) {
            image.setRGB(40, 8, overlayArgb);
        }
        for (int y = 20; y < 32; y++) {
            for (int x = 20; x < 28; x++) {
                image.setRGB(x, y, 0xFF3366CC);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private static JsonObject apiError(String code, String message) {
        JsonObject obj = new JsonObject();
        obj.addProperty("error", code);
        obj.addProperty("message", message);
        return obj;
    }

    private static JsonObject user(String username) {
        JsonObject user = new JsonObject();
        user.addProperty("username", username);
        user.addProperty("createdAt", "2026-12-28T10:00:00.000Z");
        user.add("favorites", new com.google.gson.JsonArray());
        user.add("savedNews", new com.google.gson.JsonArray());
        user.add("downloads", new com.google.gson.JsonArray());
        return user;
    }

    private static JsonObject loginOk(String username, String token) {
        JsonObject resp = new JsonObject();
        resp.addProperty("token", token);
        resp.add("user", user(username));
        return resp;
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
        String auth = exchange.getRequestHeaders().getFirst("Authorization");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        switch (path) {
            case "/api/login" -> {
                if (!"POST".equals(method)) {
                    sendJson(exchange, 405, apiError("METHOD_NOT_ALLOWED", "Метод не поддерживается."));
                    return;
                }
                JsonObject req = body.isBlank() ? new JsonObject() : JsonParser.parseString(body).getAsJsonObject();
                String username = req.has("username") ? req.get("username").getAsString() : "";
                String password = req.has("password") ? req.get("password").getAsString() : "";
                if (username.isBlank() || password.isBlank()) {
                    sendJson(exchange, 400, apiError("INVALID_CREDENTIALS", "Укажите никнейм и пароль."));
                } else if ("Alex".equalsIgnoreCase(username) && "secret".equals(password)) {
                    sendJson(exchange, 200, loginOk("Alex", "tok-123"));
                } else if ("Alex".equalsIgnoreCase(username)) {
                    sendJson(exchange, 401, apiError("WRONG_PASSWORD", "Неверный пароль. Попробуйте ещё раз."));
                } else if ("Incomplete".equalsIgnoreCase(username)) {
                    JsonObject resp = new JsonObject();
                    resp.addProperty("token", "tok-123");
                    sendJson(exchange, 200, resp);
                } else if ("ServerError".equalsIgnoreCase(username)) {
                    sendBytes(exchange, 502, "text/plain; charset=utf-8",
                            "Bad Gateway".getBytes(StandardCharsets.UTF_8));
                } else {
                    sendJson(exchange, 404, apiError("USER_NOT_FOUND",
                            "Аккаунт с таким никнеймом не найден. Проверьте раскладку или зарегистрируйтесь."));
                }
            }
            case "/api/me" -> {
                if (!"GET".equals(method)) {
                    sendJson(exchange, 405, apiError("METHOD_NOT_ALLOWED", "Метод не поддерживается."));
                    return;
                }
                lastMeAuth = auth;
                if ("Bearer tok-123".equals(auth)) {
                    JsonObject resp = new JsonObject();
                    resp.add("user", user("AlexNew"));
                    sendJson(exchange, 200, resp);
                } else {
                    sendJson(exchange, 401, apiError("UNAUTHORIZED", "Сессия истекла. Войдите снова."));
                }
            }
            case "/api/logout" -> {
                if ("POST".equals(method)) {
                    lastLogoutAuth = auth;
                    logoutLatch.countDown();
                    JsonObject resp = new JsonObject();
                    resp.addProperty("ok", true);
                    sendJson(exchange, 200, resp);
                } else {
                    sendJson(exchange, 405, apiError("METHOD_NOT_ALLOWED", "Метод не поддерживается."));
                }
            }
            case "/skins/broken.png" -> sendBytes(exchange, 200, "image/png",
                    "not-a-png".getBytes(StandardCharsets.UTF_8));
            default -> sendJson(exchange, 404, apiError("NOT_FOUND", "Метод API не найден."));
        }
    }

    private static void sendJson(HttpExchange exchange, int status, JsonObject obj) throws IOException {
        sendBytes(exchange, status, "application/json; charset=utf-8",
                obj.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static void sendBytes(HttpExchange exchange, int status, String contentType, byte[] bytes) throws IOException {
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static Session onlineSession(String token, boolean remember) {
        Account account = new Account("Alex", UUID, token, "online", "", "", "Alex", false);
        return new Session(account, remember, "2026-01-01T00:00:00Z");
    }

    private Path writeSourcePng(String name, byte[] bytes) throws IOException {
        Path file = tmp.resolve(name);
        Files.write(file, bytes);
        return file;
    }

    // ------------------------------------------------------------------
    // Вход через Stone Awakening Accounts API
    // ------------------------------------------------------------------

    @Test
    void loginOnlineSavesSessionAndRemembersLogin() throws Exception {
        AuthResult result = service.loginOnline("  Alex ", "secret", true);

        assertTrue(result.success(), result.message());
        assertFalse(result.networkError());
        Account account = result.account();
        assertNotNull(account);
        assertEquals("Alex", account.username());
        assertEquals(UUID, account.uuid(), "UUID выводится из ника как OfflinePlayer:<ник>");
        assertEquals("tok-123", account.accessToken());
        assertEquals("online", account.accountType());
        assertFalse(account.offline());
        assertEquals("Alex", account.login());
        assertEquals("", account.skinTextureUrl());
        assertEquals("", account.skinHeadUrl());

        assertTrue(Files.isRegularFile(paths.sessionFile()));
        Session saved = service.loadSession();
        assertNotNull(saved);
        assertTrue(saved.isRememberMe());
        assertEquals("Alex", saved.getAccount().username());
        assertEquals("tok-123", saved.getAccount().accessToken());
        assertFalse(saved.getAccount().offline());

        assertEquals("Alex", settingsService.settings().getLastLogin());
        assertTrue(Files.isRegularFile(paths.launcherConfigFile()));
        // Пароль никогда не сохраняется на диск.
        assertFalse(Files.readString(paths.sessionFile()).contains("secret"));
        assertFalse(Files.readString(paths.launcherConfigFile()).contains("secret"));
    }

    @Test
    void loginOnlineWithoutRememberMeDoesNotKeepSession() {
        // Сначала создаём сессию, затем входим без «Запомнить меня» — файл должен исчезнуть.
        service.loginOnline("Alex", "secret", true);
        assertTrue(Files.isRegularFile(paths.sessionFile()));

        AuthResult result = service.loginOnline("Alex", "secret", false);

        assertTrue(result.success(), result.message());
        assertFalse(Files.exists(paths.sessionFile()), "Без «Запомнить меня» session.json не хранится");
        assertNull(service.loadSession());
    }

    @Test
    void loginOnlineReportsWrongPasswordFromServer() {
        AuthResult result = service.loginOnline("Alex", "wrong", true);

        assertFalse(result.success());
        assertFalse(result.networkError());
        assertEquals("Неверный пароль. Попробуйте ещё раз.", result.message());
        assertNull(result.account());
        assertFalse(Files.exists(paths.sessionFile()));
    }

    @Test
    void loginOnlineReportsUnknownUserFromServer() {
        AuthResult result = service.loginOnline("UnknownUser", "secret", true);

        assertFalse(result.success());
        assertFalse(result.networkError());
        assertEquals("Аккаунт с таким никнеймом не найден. Проверьте раскладку или зарегистрируйтесь.",
                result.message());
        assertNull(result.account());
        assertFalse(Files.exists(paths.sessionFile()));
    }

    @Test
    void loginOnlineReportsServerFailureWithoutJson() {
        AuthResult result = service.loginOnline("ServerError", "secret", true);

        assertFalse(result.success());
        assertFalse(result.networkError());
        assertEquals("Сервер авторизации временно недоступен. Попробуйте позже.", result.message());
    }

    @Test
    void loginOnlineValidatesEmptyFieldsLocally() {
        AuthResult noLogin = service.loginOnline("   ", "secret", true);
        assertFalse(noLogin.success());
        assertEquals("Введите никнейм.", noLogin.message());

        AuthResult noPassword = service.loginOnline("Alex", "", true);
        assertFalse(noPassword.success());
        assertEquals("Введите пароль.", noPassword.message());
    }

    @Test
    void loginOnlineRejectsInvalidNicknameLocally() {
        // Логин — только ник в формате Minecraft: латиница/цифры/«_», 3–16 символов.
        String[] invalid = {
                "alex@example.com", "Алекс", "ab", "name-that-is-way-too-long",
                "bad name", "Alex!", "алиса", "a".repeat(17)
        };
        for (String bad : invalid) {
            AuthResult result = service.loginOnline(bad, "secret", true);
            assertFalse(result.success(), "Никнейм должен быть отклонён: " + bad);
            assertFalse(result.networkError(), bad);
            assertTrue(result.message().startsWith("Никнейм:"), result.message());
        }
        assertFalse(Files.exists(paths.sessionFile()));
        assertNull(service.loadSession());
    }

    @Test
    void loginOnlineRejectsPlaceholderWorkerUrl() {
        System.setProperty(AppConfig.PROP_WORKER_URL, "https://your-worker.your-subdomain.workers.dev");
        AuthResult result = service.loginOnline("Alex", "secret", true);

        assertFalse(result.success());
        assertFalse(result.networkError());
        assertTrue(result.message().contains("WORKER_API_URL"), result.message());
    }

    @Test
    void loginOnlineReportsNetworkFailure() {
        System.setProperty(AppConfig.PROP_WORKER_URL, "http://127.0.0.1:1");
        AuthResult result = service.loginOnline("Alex", "secret", true);

        assertFalse(result.success());
        assertTrue(result.networkError());
        assertTrue(result.message().contains("Не удалось связаться"), result.message());
        assertFalse(Files.exists(paths.sessionFile()));
    }

    @Test
    void loginOnlineRejectsIncompleteServerResponse() {
        AuthResult result = service.loginOnline("Incomplete", "secret", true);

        assertFalse(result.success());
        assertTrue(result.message().contains("неполные данные"), result.message());
        assertFalse(Files.exists(paths.sessionFile()));
    }

    // ------------------------------------------------------------------
    // Локальный скин из PNG: skin.png + голова из лица скина
    // ------------------------------------------------------------------

    @Test
    void applyLocalSkinStoresPngAndBuildsHeadFromFace() throws Exception {
        byte[] skin = makeTestSkin(0);
        Path source = writeSourcePng("my-skin.png", skin);

        service.applyLocalSkin(source);

        assertTrue(service.hasCachedSkin());
        assertTrue(service.hasCachedHead());
        assertArrayEqualsBytes(skin, Files.readAllBytes(paths.cachedSkinFile()));
        BufferedImage head = ImageIO.read(paths.cachedHeadFile().toFile());
        assertNotNull(head, "head.png должен быть корректным PNG");
        assertEquals(128, head.getWidth());
        assertEquals(128, head.getHeight());
        assertEquals(0xFFFF0000, head.getRGB(64, 64), "Центр головы — красное лицо из скина");
        assertEquals(0xFFFF0000, head.getRGB(3, 3), "Пиксели лица увеличены без сглаживания");
        assertEquals(0xFFFF0000, head.getRGB(127, 127), "Последний пиксель лица остаётся красным");
    }

    @Test
    void applyLocalSkinCompositesHatOverlayIntoHead() throws Exception {
        byte[] skin = makeTestSkin(0xFF00FF00);
        service.applyLocalSkin(skin);

        BufferedImage head = ImageIO.read(paths.cachedHeadFile().toFile());
        assertEquals(0xFF00FF00, head.getRGB(0, 0), "Верхний слой (шляпа) перекрывает лицо");
        assertEquals(0xFFFF0000, head.getRGB(64, 64), "Остальные пиксели — базовое лицо");
    }

    @Test
    void headIsRebuiltFromSkinAndRemovedWhenSkinIsGone() throws Exception {
        service.applyLocalSkin(makeTestSkin(0));
        assertTrue(Files.isRegularFile(paths.cachedHeadFile()));

        Files.delete(paths.cachedHeadFile());
        assertTrue(service.ensureHeadFromSkin(), "head.png перестраивается из skin.png");
        assertTrue(Files.isRegularFile(paths.cachedHeadFile()));

        Files.delete(paths.cachedSkinFile());
        assertFalse(service.ensureHeadFromSkin());
        assertFalse(Files.exists(paths.cachedHeadFile()), "Без skin.png устаревшая голова удаляется");
        assertFalse(service.hasCachedSkin());
    }

    @Test
    void applyLocalSkinRejectsNonPngAndWrongSizeWithoutTouchingCache() throws Exception {
        Path text = writeSourcePng("not-a-skin.png", "hello".getBytes(StandardCharsets.UTF_8));
        IllegalArgumentException notPng = assertThrows(IllegalArgumentException.class,
                () -> service.applyLocalSkin(text));
        assertTrue(notPng.getMessage().contains("PNG"), notPng.getMessage());
        assertFalse(service.hasCachedSkin());
        assertFalse(service.hasCachedHead());

        Path small = writeSourcePng("small.png", makePng(32, 32));
        IllegalArgumentException wrongSize = assertThrows(IllegalArgumentException.class,
                () -> service.applyLocalSkin(small));
        assertTrue(wrongSize.getMessage().contains("64×64"), wrongSize.getMessage());

        // После ошибки ранее выбранный скин и голова не меняются.
        byte[] good = makeTestSkin(0);
        service.applyLocalSkin(good);
        byte[] headBefore = Files.readAllBytes(paths.cachedHeadFile());
        assertThrows(IllegalArgumentException.class, () -> service.applyLocalSkin(small));
        assertArrayEqualsBytes(good, Files.readAllBytes(paths.cachedSkinFile()));
        assertArrayEqualsBytes(headBefore, Files.readAllBytes(paths.cachedHeadFile()));
    }

    @Test
    void legacySkin64x32IsAcceptedForLocalUse() throws Exception {
        BufferedImage legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 8; y < 16; y++) {
            for (int x = 8; x < 16; x++) {
                legacy.setRGB(x, y, 0xFF00AAFF);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(legacy, "png", out);

        service.applyLocalSkin(out.toByteArray());

        assertTrue(service.hasCachedSkin());
        BufferedImage head = ImageIO.read(paths.cachedHeadFile().toFile());
        assertEquals(0xFF00AAFF, head.getRGB(10, 10));
    }

    // ------------------------------------------------------------------
    // Оффлайн-режим
    // ------------------------------------------------------------------

    @Test
    void offlineLoginBuildsMinecraftOfflineUuid() {
        AuthResult result = service.offlineLogin("Alex", true);

        assertTrue(result.success(), result.message());
        Account account = result.account();
        assertNotNull(account);
        assertEquals("Alex", account.username());
        assertEquals(UUID, account.uuid(), "UUID должен совпадать с OfflinePlayer:Alex в Minecraft");
        assertEquals("0", account.accessToken());
        assertEquals("offline", account.accountType());
        assertTrue(account.offline());

        Session saved = service.loadSession();
        assertNotNull(saved);
        assertTrue(saved.getAccount().offline());
        assertEquals("Alex", saved.getAccount().username());
        assertEquals("Alex", settingsService.settings().getLastLogin());
    }

    @Test
    void offlineLoginValidatesNicknameAndRememberFlag() {
        assertFalse(service.offlineLogin("ab", true).success());
        assertFalse(service.offlineLogin("bad name", true).success());
        assertFalse(service.offlineLogin("Алекс", true).success());
        assertFalse(service.offlineLogin("", true).success());
        assertFalse(service.offlineLogin("name-that-is-way-too-long", true).success());
        assertFalse(Files.exists(paths.sessionFile()));

        AuthResult ok = service.offlineLogin("_Player_1", false);
        assertTrue(ok.success(), ok.message());
        assertFalse(Files.exists(paths.sessionFile()), "rememberMe=false не сохраняет сессию");
        assertEquals("_Player_1", settingsService.settings().getLastLogin());
    }

    // ------------------------------------------------------------------
    // Проверка сессии
    // ------------------------------------------------------------------

    @Test
    void validateOfflineSessionIsAlwaysValid() {
        Session session = new Session(
                new Account("Alex", UUID, "0", "offline", "", "", "Alex", true), true, "now");

        SessionCheck check = service.validateSession(session);

        assertTrue(check.valid());
        assertFalse(check.networkError());
        assertNotNull(check.account());
        assertEquals("Alex", check.account().username());
    }

    @Test
    void validateOnlineSessionRefreshesProfileAndUuidAndResavesSession() throws Exception {
        AuthResult login = service.loginOnline("Alex", "secret", true);
        assertTrue(login.success());

        SessionCheck check = service.validateSession(service.loadSession());

        assertTrue(check.valid(), check.message());
        assertFalse(check.networkError());
        assertEquals("Bearer tok-123", lastMeAuth, "Токен передаётся в Authorization: Bearer");
        assertEquals("AlexNew", check.account().username(), "Профиль должен обновиться из GET /api/me");
        assertEquals(AccountService.offlineStyleUuid("AlexNew"), check.account().uuid());
        assertNotEquals(UUID, check.account().uuid(), "UUID пересчитывается под новый ник");
        assertEquals("AlexNew", service.loadSession().getAccount().username());
        assertEquals(AccountService.offlineStyleUuid("AlexNew"), service.loadSession().getAccount().uuid());
    }

    @Test
    void validateOnlineSessionDoesNotResaveWhenRememberMeIsFalse() throws Exception {
        json.write(paths.sessionFile(), onlineSession("tok-123", false));

        SessionCheck check = service.validateSession(service.loadSession());

        assertTrue(check.valid(), check.message());
        assertEquals("AlexNew", check.account().username());
        assertEquals("Alex", service.loadSession().getAccount().username(),
                "Сессия без «Запомнить меня» не перезаписывается");
    }

    @Test
    void validateOnlineSessionReportsExpiredToken() throws Exception {
        json.write(paths.sessionFile(), onlineSession("expired-token", true));

        SessionCheck check = service.validateSession(service.loadSession());

        assertFalse(check.valid());
        assertFalse(check.networkError());
        assertEquals("Сессия истекла. Войдите снова.", check.message());
    }

    @Test
    void validateOnlineSessionReportsNetworkFailure() {
        SessionCheck check = service.validateSession(onlineSession("tok-123", true));
        // Сервер ещё работает — сначала убедимся, что сессия валидна при доступном API.
        assertTrue(check.valid());

        System.setProperty(AppConfig.PROP_WORKER_URL, "http://127.0.0.1:1");
        SessionCheck offline = service.validateSession(onlineSession("tok-123", true));

        assertFalse(offline.valid());
        assertTrue(offline.networkError());
        assertTrue(offline.message().contains("недоступен"), offline.message());
    }

    @Test
    void validateHandlesMissingSession() {
        SessionCheck check = service.validateSession(null);
        assertFalse(check.valid());
        assertFalse(check.networkError());
    }

    @Test
    void logoutDeletesSessionKeepsCachedSkinAndRevokesToken() throws Exception {
        service.loginOnline("Alex", "secret", true);
        service.applyLocalSkin(makeTestSkin(0));
        assertTrue(Files.exists(paths.sessionFile()));
        assertTrue(service.hasCachedSkin());
        assertTrue(service.hasCachedHead());
        logoutLatch = new CountDownLatch(1);

        service.logout();

        assertFalse(Files.exists(paths.sessionFile()));
        assertNull(service.loadSession());
        assertTrue(service.hasCachedSkin());
        assertTrue(service.hasCachedHead());
        assertTrue(logoutLatch.await(3, TimeUnit.SECONDS), "Должен отправиться POST /api/logout");
        assertEquals("Bearer tok-123", lastLogoutAuth);
    }

    @Test
    void corruptedSessionFileIsTreatedAsMissing() throws Exception {
        Files.writeString(paths.sessionFile(), "{ not valid json", StandardCharsets.UTF_8);
        assertNull(service.loadSession());
    }

    private static void assertArrayEqualsBytes(byte[] expected, byte[] actual) {
        org.junit.jupiter.api.Assertions.assertArrayEquals(expected, actual);
    }
}
