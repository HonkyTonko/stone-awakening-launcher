package com.stoneawakening.launcher.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkinImagesTest {

    @TempDir
    Path tmp;

    private static byte[] png(BufferedImage image) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Скин 64×64 с разными цветами частей и шляпой. */
    private static BufferedImage sampleSkin(int hatArgb) {
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        fill(skin, 8, 8, 8, 8, 0xFFE0AC69);      // лицо
        if (hatArgb != 0) {
            skin.setRGB(40, 8, hatArgb);           // один пиксель шляпы
            skin.setRGB(47, 15, hatArgb);
        }
        fill(skin, 20, 20, 8, 12, 0xFF2E8B57);   // туловище
        fill(skin, 44, 20, 4, 12, 0xFF8B4513);   // правая рука
        fill(skin, 36, 52, 4, 12, 0xFF8B4513);   // левая рука
        fill(skin, 4, 20, 4, 12, 0xFF1E3A8A);    // правая нога
        fill(skin, 20, 52, 4, 12, 0xFF1E3A8A);   // левая нога
        return skin;
    }

    private static void fill(BufferedImage image, int x, int y, int w, int h, int argb) {
        for (int py = y; py < y + h; py++) {
            for (int px = x; px < x + w; px++) {
                image.setRGB(px, py, argb);
            }
        }
    }

    @Test
    void renderHeadUsesFaceAndHatOverlay() throws Exception {
        BufferedImage skin = sampleSkin(0xFFAA00FF);
        BufferedImage head = SkinImages.renderHead(skin);

        assertEquals(8, head.getWidth());
        assertEquals(8, head.getHeight());
        assertEquals(0xFFAA00FF, head.getRGB(0, 0), "Шляпа перекрывает лицо");
        assertEquals(0xFFAA00FF, head.getRGB(7, 7), "Шляпа перекрывает лицо в углу");
        assertEquals(0xFFE0AC69, head.getRGB(4, 4), "Остальная часть лица — базовый слой");
    }

    @Test
    void renderFrontForLegacySkinMirrorsLeftLimbs() throws Exception {
        BufferedImage legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        fill(legacy, 8, 8, 8, 8, 0xFFE0AC69);
        fill(legacy, 20, 20, 8, 12, 0xFF2E8B57);
        fill(legacy, 44, 20, 4, 12, 0xFF8B4513);
        fill(legacy, 4, 20, 4, 12, 0xFF1E3A8A);
        // Несимметричная деталь на правой руке: у левой руки она должна отразиться.
        legacy.setRGB(44, 20, 0xFFFF0000);

        BufferedImage front = SkinImages.renderFront(legacy);

        assertEquals(0xFFFF0000, front.getRGB(0, 8), "Внешний край правой руки");
        assertEquals(0xFFFF0000, front.getRGB(15, 8), "Внешний край левой руки — зеркально");
        assertEquals(0xFF1E3A8A, front.getRGB(5, 25), "Правая нога (на экране слева)");
        assertEquals(0xFF1E3A8A, front.getRGB(9, 25), "Левая нога скопирована с правой");
        assertEquals(0x00000000, front.getRGB(12, 25), "Нога не должна выходить за свои границы");
    }

    @Test
    void renderHeadKeepsBaseFaceWhenNoOverlayLayer() throws Exception {
        BufferedImage legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        fill(legacy, 8, 8, 8, 8, 0xFF112233);

        BufferedImage head = SkinImages.renderHead(legacy);

        assertEquals(8, head.getWidth());
        for (int y = 0; y < 8; y++) {
            for (int x = 0; x < 8; x++) {
                assertEquals(0xFF112233, head.getRGB(x, y));
            }
        }
    }

    @Test
    void renderFrontPlacesHeadBodyArmsAndLegs() throws Exception {
        BufferedImage skin = sampleSkin(0);
        BufferedImage front = SkinImages.renderFront(skin);

        assertEquals(16, front.getWidth());
        assertEquals(32, front.getHeight());
        assertEquals(0xFFE0AC69, front.getRGB(5, 1), "Голова сверху по центру");
        assertEquals(0xFF2E8B57, front.getRGB(5, 10), "Туловище под головой");
        assertEquals(0xFF8B4513, front.getRGB(1, 10), "Правая рука слева");
        assertEquals(0xFF8B4513, front.getRGB(13, 10), "Левая рука справа");
        assertEquals(0xFF1E3A8A, front.getRGB(5, 25), "Правая нога");
        assertEquals(0xFF1E3A8A, front.getRGB(9, 25), "Левая нога");
        assertEquals(0x00000000, front.getRGB(0, 0), "Фон прозрачный");
    }

    @Test
    void applySkinWritesSkinAndScaledHead() throws Exception {
        byte[] bytes = png(sampleSkin(0));
        Path skinFile = tmp.resolve("cache/skin.png");
        Path headFile = tmp.resolve("cache/head.png");

        SkinImages.applySkin(bytes, skinFile, headFile);

        org.junit.jupiter.api.Assertions.assertArrayEquals(bytes, Files.readAllBytes(skinFile));
        BufferedImage head = ImageIO.read(headFile.toFile());
        assertNotNull(head);
        assertEquals(128, head.getWidth());
        assertEquals(128, head.getHeight());
        assertEquals(0xFFE0AC69, head.getRGB(70, 70));
        assertTrue(SkinImages.readSkin(skinFile) != null);
    }

    @Test
    void ensureHeadRemovesStaleHeadWhenSkinIsMissingOrInvalid() throws Exception {
        Path skinFile = tmp.resolve("cache/skin.png");
        Path headFile = tmp.resolve("cache/head.png");
        Files.createDirectories(headFile.getParent());
        Files.writeString(headFile, "stale", StandardCharsets.UTF_8);

        assertFalse(SkinImages.ensureHeadFromSkin(skinFile, headFile));
        assertFalse(Files.exists(headFile));

        Files.writeString(skinFile, "not a png", StandardCharsets.UTF_8);
        assertNull(SkinImages.readSkin(skinFile));
        assertFalse(SkinImages.ensureHeadFromSkin(skinFile, headFile));
        assertFalse(Files.exists(headFile));
    }

    @Test
    void decodeSkinRejectsInvalidFilesWithClearMessages() throws Exception {
        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class,
                () -> SkinImages.decodeSkin(new byte[0]));
        assertTrue(empty.getMessage().contains("пуст"), empty.getMessage());

        IllegalArgumentException notPng = assertThrows(IllegalArgumentException.class,
                () -> SkinImages.decodeSkin("hello world".getBytes(StandardCharsets.UTF_8)));
        assertTrue(notPng.getMessage().contains("PNG"), notPng.getMessage());

        byte[] wrongSize = png(new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB));
        IllegalArgumentException bad = assertThrows(IllegalArgumentException.class,
                () -> SkinImages.decodeSkin(wrongSize));
        assertTrue(bad.getMessage().contains("128×128"), bad.getMessage());
        assertTrue(bad.getMessage().contains("64×64"), bad.getMessage());
    }

    @Test
    void bundledDefaultSkinIsValid64x64() throws Exception {
        BufferedImage skin = SkinImages.defaultSkin();
        assertNotNull(skin, "В ресурсах должен быть default_skin.png");
        assertEquals(64, skin.getWidth());
        assertEquals(64, skin.getHeight());
        BufferedImage preview = SkinImages.frontPreview(skin);
        assertEquals(80, preview.getWidth());
        assertEquals(160, preview.getHeight());
    }
}
