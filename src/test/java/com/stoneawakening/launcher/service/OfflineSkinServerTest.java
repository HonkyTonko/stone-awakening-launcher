package com.stoneawakening.launcher.service;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OfflineSkinServerTest {

    private static final String UUID = "36532b5e-c442-3dbb-a24c-c7e55d0f979a";
    private static final String UUID_NO_DASHES = "36532b5ec4423dbba24cc7e55d0f979a";

    @TempDir
    Path tmp;

    private OfflineSkinServer server;
    private final HttpClient http = HttpClient.newHttpClient();

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop();
        }
    }

    private static byte[] makeSkinPng(int w, int h, int rgb) throws Exception {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                image.setRGB(x, y, 0xFF000000 | rgb);
            }
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    private HttpResponse<byte[]> get(String url) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private HttpResponse<byte[]> post(String url, String body) throws Exception {
        return http.send(HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build(),
                HttpResponse.BodyHandlers.ofByteArray());
    }

    private static JsonObject json(HttpResponse<byte[]> response) {
        return JsonParser.parseString(new String(response.body(), StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void servesMetadataProfileTextureAndSessionEndpoints() throws Exception {
        byte[] skin = makeSkinPng(64, 64, 0x00AA55);
        Path cachedSkin = tmp.resolve("cache").resolve("skin.png");
        Files.createDirectories(cachedSkin.getParent());
        Files.write(cachedSkin, skin);

        server = new OfflineSkinServer(cachedSkin, "Alex", UUID);
        String baseUrl = server.start();

        assertTrue(baseUrl.startsWith("http://127.0.0.1:"), baseUrl);
        assertTrue(server.hasSkin());
        assertEquals(baseUrl, server.baseUrl());
        assertEquals(baseUrl, server.start(), "Повторный start возвращает тот же адрес");
        assertNotEquals(0, URI.create(baseUrl).getPort());

        // Метаданные authlib-injector
        HttpResponse<byte[]> metaResp = get(baseUrl + "/");
        assertEquals(200, metaResp.statusCode());
        JsonObject meta = json(metaResp);
        assertEquals("StoneAwakening Local Skins", meta.getAsJsonObject("meta").get("serverName").getAsString());
        JsonArray domains = meta.getAsJsonArray("skinDomains");
        assertTrue(domains.toString().contains("127.0.0.1"));
        assertTrue(domains.toString().contains("localhost"));

        // Профиль по UUID без дефисов
        HttpResponse<byte[]> profileResp = get(baseUrl + "/sessionserver/session/minecraft/profile/" + UUID_NO_DASHES);
        assertEquals(200, profileResp.statusCode());
        JsonObject profile = json(profileResp);
        assertEquals(UUID_NO_DASHES, profile.get("id").getAsString());
        assertEquals("Alex", profile.get("name").getAsString());
        JsonObject property = profile.getAsJsonArray("properties").get(0).getAsJsonObject();
        assertEquals("textures", property.get("name").getAsString());
        String decoded = new String(Base64.getDecoder().decode(property.get("value").getAsString()), StandardCharsets.UTF_8);
        JsonObject textures = JsonParser.parseString(decoded).getAsJsonObject();
        JsonObject skinObj = textures.getAsJsonObject("textures").getAsJsonObject("SKIN");
        assertEquals(baseUrl + "/textures/skin.png", skinObj.get("url").getAsString());
        assertEquals(UUID_NO_DASHES, textures.get("profileId").getAsString());
        assertEquals("Alex", textures.get("profileName").getAsString());

        // Профиль с дефисами тоже принимается
        assertEquals(200, get(baseUrl + "/sessionserver/session/minecraft/profile/" + UUID).statusCode());
        // Чужой UUID — 404
        assertEquals(404, get(baseUrl + "/sessionserver/session/minecraft/profile/00000000000000000000000000000000").statusCode());

        // Текстура скина
        HttpResponse<byte[]> textureResp = get(baseUrl + "/textures/skin.png");
        assertEquals(200, textureResp.statusCode());
        assertEquals("image/png", textureResp.headers().firstValue("Content-Type").orElse(""));
        assertArrayEquals(skin, textureResp.body());

        // hasJoined
        HttpResponse<byte[]> joined = get(baseUrl + "/sessionserver/session/minecraft/hasJoined?username=Alex&serverId=abc");
        assertEquals(200, joined.statusCode());
        assertEquals("Alex", json(joined).get("name").getAsString());
        assertEquals(204, get(baseUrl + "/sessionserver/session/minecraft/hasJoined?username=Steve").statusCode());

        // join / authserver
        assertEquals(204, post(baseUrl + "/sessionserver/session/minecraft/join", "{}").statusCode());
        HttpResponse<byte[]> auth = post(baseUrl + "/authserver/authenticate", "{\"username\":\"Alex\"}");
        assertEquals(200, auth.statusCode());
        JsonObject authJson = json(auth);
        assertEquals("0", authJson.get("accessToken").getAsString());
        assertEquals(UUID_NO_DASHES, authJson.getAsJsonObject("selectedProfile").get("id").getAsString());
        assertEquals(204, post(baseUrl + "/authserver/validate", "{}").statusCode());
        // Yggdrasil refresh, как и authenticate, выдаёт новый accessToken.
        HttpResponse<byte[]> refresh = post(baseUrl + "/authserver/refresh", "{}");
        assertEquals(200, refresh.statusCode());
        assertEquals("0", json(refresh).get("accessToken").getAsString());
        assertEquals(204, post(baseUrl + "/authserver/invalidate", "{}").statusCode());
        assertEquals(204, post(baseUrl + "/authserver/signout", "{}").statusCode());

        // Неизвестный путь
        assertEquals(404, get(baseUrl + "/unknown").statusCode());
    }

    @Test
    void fallsBackToBundledDefaultSkinWhenCacheIsMissingOrBroken() throws Exception {
        Path broken = tmp.resolve("broken-skin.png");
        Files.writeString(broken, "this is not a png", StandardCharsets.UTF_8);

        server = new OfflineSkinServer(broken, "Alex", UUID);
        String baseUrl = server.start();

        assertTrue(server.hasSkin(), "Должен использоваться встроенный default_skin.png");
        HttpResponse<byte[]> texture = get(baseUrl + "/textures/skin.png");
        assertEquals(200, texture.statusCode());
        byte[] bytes = texture.body();
        assertTrue(bytes.length > 64);
        assertEquals((byte) 0x89, bytes[0]);
        assertEquals((byte) 'P', bytes[1]);
        assertEquals((byte) 'N', bytes[2]);
        assertEquals((byte) 'G', bytes[3]);

        // Профиль всё ещё содержит текстуру
        JsonObject profile = json(get(baseUrl + "/sessionserver/session/minecraft/profile/" + UUID_NO_DASHES));
        assertEquals(1, profile.getAsJsonArray("properties").size());
    }

    @Test
    void cachedSkinTakesPriorityOverDefault() throws Exception {
        byte[] skin = makeSkinPng(64, 64, 0xFF00FF);
        Path cachedSkin = tmp.resolve("skin.png");
        Files.write(cachedSkin, skin);

        server = new OfflineSkinServer(cachedSkin, "Alex", UUID);
        String baseUrl = server.start();

        assertArrayEquals(skin, get(baseUrl + "/textures/skin.png").body());
        assertFalse(java.util.Arrays.equals(skin, new byte[0]));
    }
}
