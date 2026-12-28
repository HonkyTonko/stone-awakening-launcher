package com.stoneawakening.launcher.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.util.AppLog;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Микро-сервер Yggdrasil API на 127.0.0.1:<случайный порт> для скинов из локального кэша.
 *
 * <p>Отдаёт authlib-injector метаданные, профиль игрока и локально сохранённый skin.png,
 * благодаря чему скин работает в игре без интернета как для оффлайн-, так и для онлайн-аккаунтов.</p>
 */
public final class OfflineSkinServer {

    private static final String FALLBACK_RESOURCE = "/assets/ui/default_skin.png";

    private final Path cachedSkinFile;
    private final String username;
    private final String uuidNoDashes;

    private HttpServer server;
    private ExecutorService executor;
    private volatile String baseUrl;
    private volatile byte[] skinBytes;

    public OfflineSkinServer(Path cachedSkinFile, String username, String uuid) {
        this.cachedSkinFile = cachedSkinFile;
        this.username = username == null ? "Player" : username;
        this.uuidNoDashes = (uuid == null ? "" : uuid).replace("-", "").toLowerCase(Locale.ROOT);
    }

    /** Запускает сервер на свободном порту loopback и возвращает базовый URL. */
    public synchronized String start() throws IOException {
        if (server != null) {
            return baseUrl;
        }
        skinBytes = loadSkinBytes();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "stoneawakening-offline-skins");
            t.setDaemon(true);
            return t;
        });
        server.setExecutor(executor);
        server.createContext("/", this::handle);
        server.start();
        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
        AppLog.info("Локальный сервер оффлайн-скинов запущен: " + baseUrl);
        return baseUrl;
    }

    public synchronized void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (executor != null) {
            executor.shutdownNow();
            executor = null;
        }
        AppLog.info("Локальный сервер оффлайн-скинов остановлен");
    }

    public String baseUrl() {
        return baseUrl;
    }

    public boolean hasSkin() {
        return skinBytes != null && skinBytes.length > 0;
    }

    private byte[] loadSkinBytes() {
        try {
            if (cachedSkinFile != null && Files.isRegularFile(cachedSkinFile)) {
                byte[] bytes = Files.readAllBytes(cachedSkinFile);
                if (isPng(bytes)) {
                    return bytes;
                }
            }
        } catch (IOException e) {
            AppLog.warn("Не удалось прочитать кэш скина: " + e.getMessage());
        }
        try (InputStream in = OfflineSkinServer.class.getResourceAsStream(FALLBACK_RESOURCE)) {
            if (in != null) {
                byte[] bytes = in.readAllBytes();
                if (isPng(bytes)) {
                    return bytes;
                }
            }
        } catch (IOException e) {
            AppLog.warn("Не удалось загрузить стандартный скин: " + e.getMessage());
        }
        return null;
    }

    private static boolean isPng(byte[] bytes) {
        return bytes != null && bytes.length > 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P'
                && bytes[2] == 'N' && bytes[3] == 'G';
    }

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String method = exchange.getRequestMethod().toUpperCase(Locale.ROOT);
            String rawPath = exchange.getRequestURI().getRawPath();
            String path = rawPath == null ? "/" : rawPath;
            if ("OPTIONS".equals(method)) {
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
                exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }

            if (path.equals("/") || path.isEmpty()) {
                if ("GET".equals(method)) {
                    sendJson(exchange, 200, metadataJson());
                } else {
                    sendJson(exchange, 405, error("method_not_allowed", "Only GET is supported"));
                }
                return;
            }
            if (path.startsWith("/textures/")) {
                serveTexture(exchange, method);
                return;
            }
            if (path.startsWith("/sessionserver/session/minecraft/profile/")) {
                String id = path.substring("/sessionserver/session/minecraft/profile/".length());
                id = id.replace("-", "").toLowerCase(Locale.ROOT);
                if (!id.equals(uuidNoDashes)) {
                    sendJson(exchange, 404, error("not_found", "Profile not found"));
                } else {
                    sendJson(exchange, 200, profileJson());
                }
                return;
            }
            if (path.equals("/sessionserver/session/minecraft/hasJoined")) {
                String query = exchange.getRequestURI().getQuery();
                String requested = queryParam(query, "username");
                if (requested != null && requested.equalsIgnoreCase(username)) {
                    sendJson(exchange, 200, profileJson());
                } else {
                    exchange.sendResponseHeaders(204, -1);
                    exchange.close();
                }
                return;
            }
            if (path.equals("/sessionserver/session/minecraft/join")) {
                drain(exchange);
                exchange.sendResponseHeaders(204, -1);
                exchange.close();
                return;
            }
            if (path.startsWith("/authserver/")) {
                handleAuthServer(exchange, method, path);
                return;
            }
            sendJson(exchange, 404, error("not_found", "Unknown endpoint: " + path));
        } catch (Exception e) {
            AppLog.warn("Ошибка локального сервера скинов: " + e.getMessage());
            try {
                sendJson(exchange, 500, error("internal_error", "Local skin server error"));
            } catch (Exception ignored) {
                // ответ уже мог быть отправлен
            }
        }
    }

    private void handleAuthServer(HttpExchange exchange, String method, String path) throws IOException {
        if ("POST".equals(method)) {
            drain(exchange);
        }
        if (path.endsWith("/authenticate") || path.endsWith("/refresh")) {
            JsonObject object = new JsonObject();
            object.addProperty("accessToken", "0");
            object.addProperty("clientToken", "stoneawakening-offline");
            JsonArray profiles = new JsonArray();
            profiles.add(profileSummary());
            object.add("availableProfiles", profiles);
            object.add("selectedProfile", profileSummary());
            sendJson(exchange, 200, object);
        } else if (path.endsWith("/validate") || path.endsWith("/invalidate") || path.endsWith("/signout")) {
            exchange.sendResponseHeaders(204, -1);
            exchange.close();
        } else {
            sendJson(exchange, 404, error("not_found", "Unknown authserver endpoint"));
        }
    }

    private void serveTexture(HttpExchange exchange, String method) throws IOException {
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            sendJson(exchange, 405, error("method_not_allowed", "Only GET is supported"));
            return;
        }
        byte[] skin = skinBytes;
        if (skin == null) {
            sendJson(exchange, 404, error("not_found", "Skin is not available"));
            return;
        }
        exchange.getResponseHeaders().set("Content-Type", "image/png");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Cache-Control", "no-cache");
        if ("HEAD".equals(method)) {
            exchange.sendResponseHeaders(200, -1);
            exchange.close();
            return;
        }
        exchange.sendResponseHeaders(200, skin.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(skin);
        }
    }

    private JsonObject metadataJson() {
        JsonObject root = new JsonObject();
        JsonObject meta = new JsonObject();
        meta.addProperty("serverName", "StoneAwakening Local Skins");
        meta.addProperty("implementationName", AppConfig.APP_NAME + " Launcher");
        meta.addProperty("implementationVersion", AppConfig.CURRENT_LAUNCHER_VERSION);
        root.add("meta", meta);
        JsonArray domains = new JsonArray();
        domains.add("127.0.0.1");
        domains.add("localhost");
        root.add("skinDomains", domains);
        return root;
    }

    private JsonObject profileJson() {
        JsonObject root = new JsonObject();
        root.addProperty("id", uuidNoDashes);
        root.addProperty("name", username);
        JsonArray properties = new JsonArray();
        byte[] skin = skinBytes;
        if (skin != null && baseUrl != null) {
            JsonObject textures = new JsonObject();
            textures.addProperty("timestamp", System.currentTimeMillis());
            textures.addProperty("profileId", uuidNoDashes);
            textures.addProperty("profileName", username);
            JsonObject skinObj = new JsonObject();
            skinObj.addProperty("url", baseUrl + "/textures/skin.png");
            JsonObject texturesMap = new JsonObject();
            texturesMap.add("SKIN", skinObj);
            textures.add("textures", texturesMap);

            String encoded = Base64.getEncoder().encodeToString(textures.toString().getBytes(StandardCharsets.UTF_8));
            JsonObject property = new JsonObject();
            property.addProperty("name", "textures");
            property.addProperty("value", encoded);
            properties.add(property);
        }
        root.add("properties", properties);
        return root;
    }

    private JsonObject profileSummary() {
        JsonObject profile = new JsonObject();
        profile.addProperty("id", uuidNoDashes);
        profile.addProperty("name", username);
        return profile;
    }

    private static JsonObject error(String code, String message) {
        JsonObject object = new JsonObject();
        object.addProperty("error", code);
        object.addProperty("errorMessage", message);
        return object;
    }

    private static void sendJson(HttpExchange exchange, int status, JsonObject body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void drain(HttpExchange exchange) {
        try (InputStream in = exchange.getRequestBody()) {
            in.readAllBytes();
        } catch (IOException ignored) {
            // тело запроса не важно для оффлайн-эндпоинтов
        }
    }

    private static String queryParam(String query, String name) {
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            String key = eq >= 0 ? pair.substring(0, eq) : pair;
            if (key.equals(name)) {
                String value = eq >= 0 ? pair.substring(eq + 1) : "";
                return URLDecoder.decode(value, StandardCharsets.UTF_8);
            }
        }
        return null;
    }
}
