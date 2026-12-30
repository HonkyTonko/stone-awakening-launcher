package com.stoneawakening.launcher.service;

import com.google.gson.JsonObject;
import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.util.JsonStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkClientTest {

    private static final URI WORKER_URL =
            URI.create("https://stone-awakening-accounts.bluescreen120.workers.dev/api/login");
    private static final String WORKER_HOST = "stone-awakening-accounts.bluescreen120.workers.dev";

    private final String previousProxy = System.getProperty(AppConfig.PROP_PROXY);

    @AfterEach
    void restoreProxyProperty() {
        if (previousProxy == null) {
            System.clearProperty(AppConfig.PROP_PROXY);
        } else {
            System.setProperty(AppConfig.PROP_PROXY, previousProxy);
        }
    }

    @Test
    void fallbackPortUrisPreservePathQueryAndHost() {
        URI original = URI.create("https://" + WORKER_HOST + "/api/me?x=1&y=2");
        List<URI> urls = NetworkClient.fallbackPortUris(original);

        assertEquals(4, urls.size());
        assertEquals(List.of(2053, 2083, 2087, 2096),
                urls.stream().map(URI::getPort).toList());
        for (URI url : urls) {
            assertEquals("https", url.getScheme());
            assertEquals(WORKER_HOST, url.getHost());
            assertEquals("/api/me", url.getPath());
            assertEquals("x=1&y=2", url.getQuery());
        }
    }

    @Test
    void fallbackPortsOnlyApplyToHttpsWorkersDevOnDefaultPort() {
        assertTrue(NetworkClient.fallbackPortUris(URI.create("https://acc.workers.dev/api/login")).size() == 4);
        assertTrue(NetworkClient.fallbackPortUris(
                URI.create("https://acc.workers.dev:443/api/login")).size() == 4);
        assertTrue(NetworkClient.fallbackPortUris(URI.create("http://acc.workers.dev/api/login")).isEmpty());
        assertTrue(NetworkClient.fallbackPortUris(
                URI.create("https://acc.workers.dev:8443/api/login")).isEmpty());
        assertTrue(NetworkClient.fallbackPortUris(
                URI.create("https://raw.githubusercontent.com/a/b")).isEmpty());
        assertTrue(NetworkClient.fallbackPortUris(
                URI.create("https://127.0.0.1:443/api/login")).isEmpty());
        assertTrue(NetworkClient.fallbackPortUris(
                URI.create("https://stone-awakening-accounts.bluescreen120.workers.dev.evil.test/api")).isEmpty());
    }

    @Test
    void workerAttemptsUseProxyThenDirectThenAltPorts() {
        System.setProperty(AppConfig.PROP_PROXY, "http://127.0.0.1:9999");
        NetworkClient client = new NetworkClient(new JsonStore());

        List<NetworkClient.Attempt> attempts = client.attemptsFor(WORKER_URL);

        assertEquals(6, attempts.size());
        assertTrue(attempts.get(0).label().startsWith("прокси 127.0.0.1:9999"), attempts.get(0).label());
        assertEquals(WORKER_URL, attempts.get(0).uri());
        assertTrue(attempts.get(1).label().contains(":443"), attempts.get(1).label());
        assertEquals(-1, attempts.get(1).uri().getPort());
        assertEquals(List.of(2053, 2083, 2087, 2096),
                attempts.subList(2, 6).stream().map(a -> a.uri().getPort()).toList());
        for (NetworkClient.Attempt attempt : attempts) {
            assertEquals("/api/login", attempt.uri().getPath());
        }
    }

    @Test
    void workerAttemptsWithoutProxyTryDirectThenAltPorts() {
        System.setProperty(AppConfig.PROP_PROXY, "direct");
        NetworkClient client = new NetworkClient(new JsonStore());

        List<NetworkClient.Attempt> attempts = client.attemptsFor(WORKER_URL);

        assertEquals(5, attempts.size());
        assertEquals(WORKER_URL, attempts.get(0).uri());
        assertEquals(List.of(2053, 2083, 2087, 2096),
                attempts.subList(1, 5).stream().map(a -> a.uri().getPort()).toList());
    }

    @Test
    void otherHostsTryDirectThenProxy() {
        System.setProperty(AppConfig.PROP_PROXY, "http://127.0.0.1:9999");
        NetworkClient client = new NetworkClient(new JsonStore());
        URI github = URI.create("https://raw.githubusercontent.com/BlueScreen120/stone-awakening-updates/main/manifest.json");

        List<NetworkClient.Attempt> attempts = client.attemptsFor(github);

        assertEquals(2, attempts.size());
        assertTrue(attempts.get(0).label().startsWith("напрямую"), attempts.get(0).label());
        assertEquals(github, attempts.get(0).uri());
        assertTrue(attempts.get(1).label().startsWith("прокси 127.0.0.1:9999"), attempts.get(1).label());
        assertEquals(github, attempts.get(1).uri());
    }

    @Test
    void otherHostsWithoutProxyTryDirectOnly() {
        System.setProperty(AppConfig.PROP_PROXY, "direct");
        NetworkClient client = new NetworkClient(new JsonStore());
        URI github = URI.create("https://raw.githubusercontent.com/a/b");

        List<NetworkClient.Attempt> attempts = client.attemptsFor(github);

        assertEquals(1, attempts.size());
        assertEquals(github, attempts.get(0).uri());
    }

    @Test
    void postJsonFallsBackToProxyWhenDirectConnectionFails() throws Exception {
        AtomicReference<String> requestLineRef = new AtomicReference<>();
        AtomicReference<Throwable> proxyFailure = new AtomicReference<>();
        try (ServerSocket proxyServer = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            proxyServer.setSoTimeout(8000);
            Thread proxyThread = new Thread(() -> {
                try (Socket socket = proxyServer.accept()) {
                    socket.setSoTimeout(8000);
                    BufferedReader reader = new BufferedReader(
                            new InputStreamReader(socket.getInputStream(), StandardCharsets.ISO_8859_1));
                    String requestLine = reader.readLine();
                    requestLineRef.set(requestLine);
                    int contentLength = 0;
                    String line;
                    while ((line = reader.readLine()) != null && !line.isEmpty()) {
                        if (line.toLowerCase(Locale.ROOT).startsWith("content-length:")) {
                            contentLength = Integer.parseInt(line.substring("content-length:".length()).trim());
                        }
                    }
                    for (int i = 0; i < contentLength; i++) {
                        reader.read();
                    }
                    String body = "{\"ok\":true,\"token\":\"t\"}";
                    byte[] response = ("HTTP/1.1 200 OK\r\n"
                            + "Content-Type: application/json; charset=utf-8\r\n"
                            + "Content-Length: " + body.getBytes(StandardCharsets.UTF_8).length + "\r\n"
                            + "Connection: close\r\n\r\n" + body).getBytes(StandardCharsets.UTF_8);
                    socket.getOutputStream().write(response);
                    socket.getOutputStream().flush();
                } catch (Throwable t) {
                    proxyFailure.set(t);
                }
            }, "mock-http-proxy");
            proxyThread.setDaemon(true);
            proxyThread.start();

            System.setProperty(AppConfig.PROP_PROXY, "http://127.0.0.1:" + proxyServer.getLocalPort());
            NetworkClient client = new NetworkClient(new JsonStore());
            JsonObject request = new JsonObject();
            request.addProperty("username", "Alex");
            request.addProperty("password", "secret");

            NetworkClient.JsonResponse response = client.postJson("http://0.0.0.0:1/api/login", request, 5);

            proxyThread.join(8000);
            assertNull(proxyFailure.get(), () -> "Ошибка mock-прокси: " + proxyFailure.get());
            assertNotNull(requestLineRef.get(), "Запрос должен прийти на прокси после сбоя прямого подключения");
            assertTrue(requestLineRef.get().startsWith("POST http://0.0.0.0:1/api/login HTTP/1.1"),
                    requestLineRef.get());
            assertEquals(200, response.statusCode());
            assertNotNull(response.body());
            assertEquals("t", response.body().get("token").getAsString());
        }
    }
}
