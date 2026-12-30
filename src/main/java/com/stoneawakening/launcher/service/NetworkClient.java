package com.stoneawakening.launcher.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.util.AppLog;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Proxy;
import java.net.ProxySelector;
import java.net.SocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Обёртка над java.net.http.HttpClient с таймаутами, редиректами и лимитами размера.
 *
 * <p>Поддерживает системный прокси ОС и переменные окружения (см. {@link ProxyConfig});
 * для API аккаунтов на {@code *.workers.dev} при сетевой ошибке автоматически пробует
 * резервные HTTPS-порты Cloudflare ({@link AppConfig#WORKER_FALLBACK_HTTPS_PORTS})
 * через HTTP/1.1. Прямые запросы и запросы через прокси чередуются с откатом на другой
 * маршрут, поэтому вход работает и с включённым прокси, и без него.</p>
 */
public final class NetworkClient {

    static {
        // Включаем системный прокси ОС до первой инициализации ProxySelector/HttpClient:
        // JDK запоминает значение java.net.useSystemProxies при загрузке своих классов.
        if (System.getProperty("java.net.useSystemProxies") == null) {
            System.setProperty("java.net.useSystemProxies", "true");
        }
    }

    private static final ProxySelector DIRECT_PROXY_SELECTOR = new ProxySelector() {
        @Override
        public List<Proxy> select(URI uri) {
            return List.of(Proxy.NO_PROXY);
        }

        @Override
        public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
            // не используется
        }
    };

    private static ProxySelector fixedProxySelector(Proxy proxy) {
        return new ProxySelector() {
            @Override
            public List<Proxy> select(URI uri) {
                return List.of(proxy);
            }

            @Override
            public void connectFailed(URI uri, SocketAddress sa, IOException ioe) {
                // ошибка подключения обрабатывается вызывающим кодом
            }
        };
    }

    private final JsonStore json;
    private final HttpClient directClient;
    private final HttpClient workerClient;
    private final Map<String, HttpClient> proxyClients = new ConcurrentHashMap<>();

    public NetworkClient(JsonStore json) {
        this.json = json;
        ProxyConfig.enableSystemProxies();
        this.directClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConfig.HTTP_CONNECT_TIMEOUT_SECONDS))
                .proxy(DIRECT_PROXY_SELECTOR)
                .build();
        // API аккаунтов: HTTP/1.1 (стабильнее на резервных портах и в мобильных сетях)
        // и короткий connect-таймаут, чтобы быстро перейти на альтернативный порт.
        this.workerClient = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConfig.WORKER_CONNECT_TIMEOUT_SECONDS))
                .version(HttpClient.Version.HTTP_1_1)
                .proxy(DIRECT_PROXY_SELECTOR)
                .build();
    }

    public JsonResponse postJson(String url, JsonObject body, int timeoutSeconds) throws IOException {
        return postJson(url, body, null, timeoutSeconds);
    }

    /** POST JSON с необязательным Bearer-токеном (Authorization: Bearer ...). */
    public JsonResponse postJson(String url, JsonObject body, String bearerToken, int timeoutSeconds) throws IOException {
        String payload = json.toJson(body);
        HttpResponse<String> response = send(url, timeoutSeconds, (uri, timeout) -> {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(timeout))
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/json; charset=utf-8")
                    .header("User-Agent", AppConfig.USER_AGENT)
                    .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8));
            if (bearerToken != null && !bearerToken.isBlank()) {
                builder.header("Authorization", "Bearer " + bearerToken);
            }
            return builder.build();
        }, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return parseJsonResponse(response.statusCode(), response.body());
    }

    /** GET JSON с необязательным Bearer-токеном (Authorization: Bearer ...). */
    public JsonResponse getJson(String url, String bearerToken, int timeoutSeconds) throws IOException {
        HttpResponse<String> response = send(url, timeoutSeconds, (uri, timeout) -> {
            HttpRequest.Builder builder = HttpRequest.newBuilder(uri)
                    .timeout(Duration.ofSeconds(timeout))
                    .header("Accept", "application/json")
                    .header("User-Agent", AppConfig.USER_AGENT)
                    .GET();
            if (bearerToken != null && !bearerToken.isBlank()) {
                builder.header("Authorization", "Bearer " + bearerToken);
            }
            return builder.build();
        }, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        return parseJsonResponse(response.statusCode(), response.body());
    }

    public String getString(String url, long maxBytes, int timeoutSeconds) throws IOException {
        HttpResponse<InputStream> response = send(url, timeoutSeconds, (uri, timeout) ->
                HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(timeout))
                        .header("Accept", "application/json, text/plain, */*")
                        .header("User-Agent", AppConfig.USER_AGENT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            byte[] bytes = readLimited(in, maxBytes);
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                String snippet = new String(bytes, StandardCharsets.UTF_8);
                throw new IOException("HTTP " + response.statusCode() + " для " + url
                        + (snippet.isBlank() ? "" : ": " + snippet.substring(0, Math.min(160, snippet.length())).trim()));
            }
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    public byte[] getBytes(String url, long maxBytes, int timeoutSeconds) throws IOException {
        HttpResponse<InputStream> response = send(url, timeoutSeconds, (uri, timeout) ->
                HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(timeout))
                        .header("User-Agent", AppConfig.USER_AGENT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            byte[] bytes = readLimited(in, maxBytes);
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("HTTP " + response.statusCode() + " для " + url);
            }
            return bytes;
        }
    }

    /** Прогресс скачивания файла: сколько байт уже получено и полный размер (-1, если неизвестен). */
    @FunctionalInterface
    public interface DownloadProgress {
        void onProgress(long bytesRead, long totalBytes);
    }

    /** Скачивает URL в файл (обычно во временный). Проверяет HTTP-статус и максимальный размер. */
    public void downloadToFile(String url, Path destination, long maxBytes, int timeoutSeconds) throws IOException {
        downloadToFile(url, destination, maxBytes, timeoutSeconds, null);
    }

    /** Скачивает URL в файл с необязательным уведомлением о прогрессе по байтам. */
    public void downloadToFile(String url, Path destination, long maxBytes, int timeoutSeconds,
                               DownloadProgress progress) throws IOException {
        if (destination.getParent() != null) {
            Files.createDirectories(destination.getParent());
        }
        HttpResponse<InputStream> response = send(url, timeoutSeconds, (uri, timeout) ->
                HttpRequest.newBuilder(uri)
                        .timeout(Duration.ofSeconds(timeout))
                        .header("User-Agent", AppConfig.USER_AGENT)
                        .GET()
                        .build(),
                HttpResponse.BodyHandlers.ofInputStream());
        try (InputStream in = response.body()) {
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new IOException("HTTP " + response.statusCode() + " при скачивании " + url);
            }
            long totalExpected = response.headers().firstValueAsLong("Content-Length").orElse(-1L);
            if (totalExpected > maxBytes) {
                throw new IOException("Файл превышает допустимый размер (" + maxBytes + " байт): " + url);
            }
            long total = 0;
            notifyProgress(progress, 0, totalExpected);
            try (OutputStream out = Files.newOutputStream(destination)) {
                byte[] buffer = new byte[64 * 1024];
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > maxBytes) {
                        throw new IOException("Файл превышает допустимый размер (" + maxBytes + " байт): " + url);
                    }
                    out.write(buffer, 0, read);
                    notifyProgress(progress, total, totalExpected);
                }
            }
        }
    }

    private static void notifyProgress(DownloadProgress progress, long read, long total) {
        if (progress == null) {
            return;
        }
        try {
            progress.onProgress(read, total);
        } catch (RuntimeException ignored) {
            // ошибка слушателя прогресса не должна срывать загрузку
        }
    }

    /** true, если URL использует https:// или http:// только для локального адреса (тесты, локальные зеркала). */
    public static boolean isSecureOrLoopbackUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            if (scheme == null || uri.getHost() == null) {
                return false;
            }
            if (scheme.equalsIgnoreCase("https")) {
                return true;
            }
            if (!scheme.equalsIgnoreCase("http")) {
                return false;
            }
            String host = uri.getHost().toLowerCase(Locale.ROOT);
            return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1")
                    || host.equals("[::1]");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Маршруты запроса: прокси / напрямую / резервные порты Cloudflare
    // ------------------------------------------------------------------

    /** Один вариант выполнения запроса: клиент с нужным прокси/версией и URL с нужным портом. */
    record Attempt(String label, HttpClient client, URI uri) {
    }

    /** Порты, на которые переключается API аккаунтов при недоступности 443. */
    static List<URI> fallbackPortUris(URI original) {
        if (!isWorkerUrl(original)) {
            return List.of();
        }
        List<URI> urls = new ArrayList<>(AppConfig.WORKER_FALLBACK_HTTPS_PORTS.size());
        for (int port : AppConfig.WORKER_FALLBACK_HTTPS_PORTS) {
            urls.add(withPort(original, port));
        }
        return urls;
    }

    static boolean isWorkerUrl(URI uri) {
        if (uri == null || uri.getHost() == null) {
            return false;
        }
        if (!"https".equalsIgnoreCase(uri.getScheme())) {
            return false;
        }
        int port = uri.getPort();
        if (port != -1 && port != 443) {
            return false;
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        return host.equals("workers.dev") || host.endsWith(".workers.dev");
    }

    static URI withPort(URI uri, int port) {
        String host = uri.getHost();
        if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        StringBuilder sb = new StringBuilder();
        sb.append(uri.getScheme()).append("://");
        if (uri.getRawUserInfo() != null) {
            sb.append(uri.getRawUserInfo()).append('@');
        }
        sb.append(host).append(':').append(port);
        String path = uri.getRawPath();
        sb.append(path == null || path.isEmpty() ? "/" : path);
        if (uri.getRawQuery() != null) {
            sb.append('?').append(uri.getRawQuery());
        }
        if (uri.getRawFragment() != null) {
            sb.append('#').append(uri.getRawFragment());
        }
        return URI.create(sb.toString());
    }

    /** Порядок попыток для URL: прокси и прямое соединение с откатом, резервные порты для workers.dev. */
    List<Attempt> attemptsFor(URI original) {
        List<Attempt> attempts = new ArrayList<>();
        Optional<ProxyConfig.Endpoint> proxy = ProxyConfig.resolve(original);
        if (isWorkerUrl(original)) {
            // Для API аккаунтов сначала пробуем системный прокси (Happ и т.п.), затем напрямую
            // и резервные HTTPS-порты Cloudflare.
            if (proxy.isPresent()) {
                ProxyConfig.Endpoint endpoint = proxy.get();
                attempts.add(new Attempt("прокси " + endpoint.host() + ":" + endpoint.port(),
                        proxyClient(endpoint, true), original));
            }
            attempts.add(new Attempt("напрямую :443", workerClient, original));
            for (URI fallback : fallbackPortUris(original)) {
                attempts.add(new Attempt("резервный порт :" + fallback.getPort(), workerClient, fallback));
            }
        } else {
            // Остальные хосты (GitHub, Mojang, NeoForge) обычно доступны напрямую;
            // прокси — запасной маршрут, если прямое соединение не удалось.
            attempts.add(new Attempt("напрямую", directClient, original));
            if (proxy.isPresent()) {
                ProxyConfig.Endpoint endpoint = proxy.get();
                attempts.add(new Attempt("прокси " + endpoint.host() + ":" + endpoint.port(),
                        proxyClient(endpoint, false), original));
            }
        }
        return attempts;
    }

    private HttpClient proxyClient(ProxyConfig.Endpoint endpoint, boolean worker) {
        String key = endpoint.key() + (worker ? "|http1" : "|http2");
        return proxyClients.computeIfAbsent(key, ignored -> {
            int connectTimeout = worker
                    ? AppConfig.WORKER_CONNECT_TIMEOUT_SECONDS
                    : Math.min(AppConfig.HTTP_CONNECT_TIMEOUT_SECONDS, AppConfig.PROXY_CONNECT_TIMEOUT_SECONDS);
            HttpClient.Builder builder = HttpClient.newBuilder()
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .connectTimeout(Duration.ofSeconds(connectTimeout))
                    .version(HttpClient.Version.HTTP_1_1)
                    .proxy(fixedProxySelector(endpoint.toProxy()));
            return builder.build();
        });
    }

    @FunctionalInterface
    private interface RequestFactory {
        HttpRequest create(URI uri, int timeoutSeconds);
    }

    private <T> HttpResponse<T> send(String url, int timeoutSeconds, RequestFactory requestFactory,
                                     HttpResponse.BodyHandler<T> bodyHandler) throws IOException {
        URI original = URI.create(url);
        List<Attempt> attempts = attemptsFor(original);
        IOException lastError = null;
        for (int i = 0; i < attempts.size(); i++) {
            Attempt attempt = attempts.get(i);
            try {
                HttpRequest request = requestFactory.create(attempt.uri(), timeoutSeconds);
                HttpResponse<T> response = attempt.client().send(request, bodyHandler);
                if (i > 0) {
                    AppLog.info("Запрос к " + original.getHost() + " выполнен через " + attempt.label());
                }
                return response;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("Запрос прерван", e);
            } catch (IOException e) {
                lastError = e;
                if (i + 1 < attempts.size()) {
                    String detail = e.getMessage() == null || e.getMessage().isBlank()
                            ? "" : " (" + e.getMessage() + ")";
                    AppLog.info("Запрос к " + original.getHost() + " через " + attempt.label()
                            + " не удался: " + e.getClass().getSimpleName() + detail
                            + ". Пробую: " + attempts.get(i + 1).label());
                }
            }
        }
        throw lastError != null
                ? lastError
                : new IOException("Не удалось выполнить запрос к " + original.getHost());
    }

    private JsonResponse parseJsonResponse(int status, String raw) {
        JsonObject object = null;
        if (raw != null && !raw.isBlank()) {
            try {
                JsonElement element = JsonParser.parseString(raw);
                if (element.isJsonObject()) {
                    object = element.getAsJsonObject();
                }
            } catch (RuntimeException ignored) {
                // тело не JSON — вернём raw выше
            }
        }
        return new JsonResponse(status, object, raw == null ? "" : raw);
    }

    private static byte[] readLimited(InputStream in, long maxBytes) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[32 * 1024];
        long total = 0;
        int read;
        while ((read = in.read(buffer)) != -1) {
            total += read;
            if (total > maxBytes) {
                throw new IOException("Ответ сервера превышает допустимый размер");
            }
            out.write(buffer, 0, read);
        }
        return out.toByteArray();
    }

    public record JsonResponse(int statusCode, JsonObject body, String raw) {
        public boolean ok() {
            return statusCode >= 200 && statusCode < 300;
        }

        public String message(String fallback) {
            if (body != null) {
                for (String key : new String[]{"message", "error", "detail"}) {
                    if (body.has(key) && body.get(key).isJsonPrimitive()) {
                        String value = body.get(key).getAsString();
                        if (!value.isBlank()) {
                            return value;
                        }
                    }
                }
            }
            return fallback;
        }
    }
}
