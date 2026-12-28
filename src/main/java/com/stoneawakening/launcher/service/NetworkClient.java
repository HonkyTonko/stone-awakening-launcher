package com.stoneawakening.launcher.service;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.util.JsonStore;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

/** Обёртка над java.net.http.HttpClient с таймаутами, редиректами и лимитами размера. */
public final class NetworkClient {

    private final HttpClient client;
    private final JsonStore json;

    public NetworkClient(JsonStore json) {
        this.json = json;
        this.client = HttpClient.newBuilder()
                .followRedirects(HttpClient.Redirect.NORMAL)
                .connectTimeout(Duration.ofSeconds(AppConfig.HTTP_CONNECT_TIMEOUT_SECONDS))
                .build();
    }

    public JsonResponse postJson(String url, JsonObject body, int timeoutSeconds) throws IOException {
        return postJson(url, body, null, timeoutSeconds);
    }

    /** POST JSON с необязательным Bearer-токеном (Authorization: Bearer ...). */
    public JsonResponse postJson(String url, JsonObject body, String bearerToken, int timeoutSeconds) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json; charset=utf-8")
                .header("User-Agent", AppConfig.USER_AGENT)
                .POST(HttpRequest.BodyPublishers.ofString(json.toJson(body), StandardCharsets.UTF_8));
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        try {
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return parseJsonResponse(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
        }
    }

    /** GET JSON с необязательным Bearer-токеном (Authorization: Bearer ...). */
    public JsonResponse getJson(String url, String bearerToken, int timeoutSeconds) throws IOException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Accept", "application/json")
                .header("User-Agent", AppConfig.USER_AGENT)
                .GET();
        if (bearerToken != null && !bearerToken.isBlank()) {
            builder.header("Authorization", "Bearer " + bearerToken);
        }
        try {
            HttpResponse<String> response = client.send(builder.build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            return parseJsonResponse(response.statusCode(), response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
        }
    }

    public String getString(String url, long maxBytes, int timeoutSeconds) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("Accept", "application/json, text/plain, */*")
                .header("User-Agent", AppConfig.USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body()) {
                byte[] bytes = readLimited(in, maxBytes);
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    String snippet = new String(bytes, StandardCharsets.UTF_8);
                    throw new IOException("HTTP " + response.statusCode() + " для " + url
                            + (snippet.isBlank() ? "" : ": " + snippet.substring(0, Math.min(160, snippet.length())).trim()));
                }
                return new String(bytes, StandardCharsets.UTF_8);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
        }
    }

    public byte[] getBytes(String url, long maxBytes, int timeoutSeconds) throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("User-Agent", AppConfig.USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream in = response.body()) {
                byte[] bytes = readLimited(in, maxBytes);
                if (response.statusCode() < 200 || response.statusCode() >= 300) {
                    throw new IOException("HTTP " + response.statusCode() + " для " + url);
                }
                return bytes;
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Запрос прерван", e);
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
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(timeoutSeconds))
                .header("User-Agent", AppConfig.USER_AGENT)
                .GET()
                .build();
        try {
            HttpResponse<InputStream> response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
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
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Загрузка прервана", e);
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
            String host = uri.getHost().toLowerCase(java.util.Locale.ROOT);
            return host.equals("127.0.0.1") || host.equals("localhost") || host.equals("::1")
                    || host.equals("[::1]");
        } catch (IllegalArgumentException e) {
            return false;
        }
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
