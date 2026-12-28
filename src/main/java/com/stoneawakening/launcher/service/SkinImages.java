package com.stoneawakening.launcher.service;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.util.AppLog;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Локальные скины Minecraft: проверка PNG, извлечение головы и превью из {@code skin.png}.
 *
 * <p>Поддерживаются стандартные размеры скина: 64×64 (современный, с верхним слоем)
 * и 64×32 (старый). Голова для меню строится из лица скина (пиксели 8×8 в точке 8,8)
 * с наложением слоя шляпы (40,8) и увеличивается без сглаживания.</p>
 */
public final class SkinImages {

    public static final int SKIN_WIDTH = 64;
    public static final int SKIN_HEIGHT = 64;
    public static final int LEGACY_HEIGHT = 32;
    public static final int HEAD_PIXELS = 8;
    public static final int HEAD_SCALE = 16;
    public static final int PREVIEW_SCALE = 5;
    public static final int FRONT_WIDTH = 16;
    public static final int FRONT_HEIGHT = 32;

    private static final String DEFAULT_SKIN_RESOURCE = "/assets/ui/default_skin.png";
    private static final byte[] PNG_MAGIC = {
            (byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    };

    private SkinImages() {
    }

    /** Проверяет сигнатуру PNG (без декодирования изображения). */
    public static boolean hasPngSignature(byte[] bytes) {
        if (bytes == null || bytes.length < PNG_MAGIC.length) {
            return false;
        }
        for (int i = 0; i < PNG_MAGIC.length; i++) {
            if (bytes[i] != PNG_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Декодирует PNG-скин и проверяет размер (64×64 или 64×32).
     *
     * @throws IllegalArgumentException с понятной причиной, если файл не подходит
     */
    public static BufferedImage decodeSkin(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("файл пуст");
        }
        if (!hasPngSignature(bytes)) {
            throw new IllegalArgumentException("файл не является PNG");
        }
        if (bytes.length > AppConfig.MAX_SKIN_BYTES) {
            throw new IllegalArgumentException("файл больше " + (AppConfig.MAX_SKIN_BYTES / 1024) + " КБ");
        }
        BufferedImage image;
        try {
            image = ImageIO.read(new ByteArrayInputStream(bytes));
        } catch (IOException e) {
            throw new IllegalArgumentException("не удалось прочитать PNG");
        }
        if (image == null) {
            throw new IllegalArgumentException("файл не является PNG");
        }
        int width = image.getWidth();
        int height = image.getHeight();
        if (width != SKIN_WIDTH || (height != SKIN_HEIGHT && height != LEGACY_HEIGHT)) {
            throw new IllegalArgumentException("нужен PNG 64×64 или 64×32 (стандартный скин Minecraft), "
                    + "а выбран " + width + "×" + height);
        }
        BufferedImage normalized = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = normalized.createGraphics();
        g.drawImage(image, 0, 0, null);
        g.dispose();
        return normalized;
    }

    /** Читает и проверяет skin.png; возвращает null, если файла нет или он не подходит. */
    public static BufferedImage readSkin(Path skinFile) {
        if (skinFile == null || !Files.isRegularFile(skinFile)) {
            return null;
        }
        try {
            return decodeSkin(Files.readAllBytes(skinFile));
        } catch (Exception e) {
            return null;
        }
    }

    /** Встроенный стандартный скин Alex (64×64) или null, если ресурс недоступен. */
    public static BufferedImage defaultSkin() {
        try (InputStream in = SkinImages.class.getResourceAsStream(DEFAULT_SKIN_RESOURCE)) {
            if (in == null) {
                return null;
            }
            return decodeSkin(in.readAllBytes());
        } catch (Exception e) {
            AppLog.warn("Не удалось загрузить стандартный скин: " + e.getMessage());
            return null;
        }
    }

    /**
     * Применяет локальный скин: сохраняет исходный PNG в {@code skinFile}
     * и строит из него {@code headFile}.
     */
    public static void applySkin(byte[] bytes, Path skinFile, Path headFile) throws IOException {
        BufferedImage skin = decodeSkin(bytes);
        writeBytesAtomically(skinFile, bytes);
        writeHead(skin, headFile);
    }

    /**
     * Перестраивает head.png по skin.png. Если скина нет или он повреждён,
     * устаревший head.png удаляется (в меню останется стандартный аватар).
     *
     * @return true, если голова успешно построена из скина
     */
    public static boolean ensureHeadFromSkin(Path skinFile, Path headFile) {
        BufferedImage skin = readSkin(skinFile);
        if (skin == null) {
            if (headFile != null) {
                try {
                    Files.deleteIfExists(headFile);
                } catch (IOException e) {
                    AppLog.warn("Не удалось удалить устаревший head.png: " + e.getMessage());
                }
            }
            return false;
        }
        try {
            writeHead(skin, headFile);
            return true;
        } catch (IOException e) {
            AppLog.warn("Не удалось построить head.png из skin.png: " + e.getMessage());
            return false;
        }
    }

    /** Строит head.png (128×128) из лица и слоя шляпы скина. */
    public static void writeHead(BufferedImage skin, Path headFile) throws IOException {
        BufferedImage head = scaleNearest(renderHead(skin), HEAD_SCALE);
        writeImageAtomically(head, headFile);
    }

    /** Лицо 8×8: базовый слой (8,8) + слой шляпы (40,8) для скинов 64×64. */
    public static BufferedImage renderHead(BufferedImage skin) {
        BufferedImage face = new BufferedImage(HEAD_PIXELS, HEAD_PIXELS, BufferedImage.TYPE_INT_ARGB);
        int[] base = skin.getRGB(8, 8, HEAD_PIXELS, HEAD_PIXELS, null, 0, HEAD_PIXELS);
        face.setRGB(0, 0, HEAD_PIXELS, HEAD_PIXELS, base, 0, HEAD_PIXELS);
        if (skin.getHeight() >= SKIN_HEIGHT) {
            Graphics2D g = face.createGraphics();
            g.setComposite(AlphaComposite.SrcOver);
            drawNearest(g, skin, 40, 8, HEAD_PIXELS, HEAD_PIXELS, 0, 0);
            g.dispose();
        }
        return face;
    }

    /** Вид скина спереди (16×32) без масштабирования: голова, туловище, руки и ноги. */
    public static BufferedImage renderFront(BufferedImage skin) {
        BufferedImage front = new BufferedImage(FRONT_WIDTH, FRONT_HEIGHT, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = front.createGraphics();
        g.setComposite(AlphaComposite.SrcOver);
        drawNearest(g, skin, 44, 20, 4, 12, 0, 8);   // правая рука
        drawNearest(g, skin, 4, 20, 4, 12, 4, 20);   // правая нога
        drawNearest(g, skin, 20, 20, 8, 12, 4, 8);   // туловище
        drawNearest(g, skin, 8, 8, 8, 8, 4, 0);      // голова
        if (skin.getHeight() >= SKIN_HEIGHT) {
            drawNearest(g, skin, 36, 52, 4, 12, 12, 8);  // левая рука
            drawNearest(g, skin, 20, 52, 4, 12, 8, 20);  // левая нога
            // Верхний слой (куртка, рукава, штаны, шляпа).
            drawNearest(g, skin, 4, 36, 4, 12, 4, 20);
            drawNearest(g, skin, 44, 36, 4, 12, 0, 8);
            drawNearest(g, skin, 4, 52, 4, 12, 8, 20);
            drawNearest(g, skin, 52, 52, 4, 12, 12, 8);
            drawNearest(g, skin, 20, 36, 8, 12, 4, 8);
            drawNearest(g, skin, 40, 8, 8, 8, 4, 0);
            g.dispose();
        } else {
            // Старый скин 64×32: левые конечности зеркалим с правых.
            g.dispose();
            drawMirroredNearest(front, skin, 44, 20, 4, 12, 12, 8);
            drawMirroredNearest(front, skin, 4, 20, 4, 12, 8, 20);
        }
        return front;
    }

    /** Готовое превью скина для вкладки «Скины»: 80×160 без сглаживания. */
    public static BufferedImage frontPreview(BufferedImage skin) {
        return scaleNearest(renderFront(skin), PREVIEW_SCALE);
    }

    /** Увеличивает изображение методом ближайшего соседа (пиксель-арт без размытия). */
    public static BufferedImage scaleNearest(BufferedImage source, int factor) {
        int w = source.getWidth();
        int h = source.getHeight();
        BufferedImage scaled = new BufferedImage(w * factor, h * factor, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = source.getRGB(x, y);
                for (int dy = 0; dy < factor; dy++) {
                    for (int dx = 0; dx < factor; dx++) {
                        scaled.setRGB(x * factor + dx, y * factor + dy, argb);
                    }
                }
            }
        }
        return scaled;
    }

    /** Рисует прямоугольник источника зеркально по горизонтали (для старых скинов 64×32). */
    private static void drawMirroredNearest(BufferedImage dest, BufferedImage source,
                                            int sx, int sy, int w, int h, int dx, int dy) {
        if (sy + h > source.getHeight() || sx + w > source.getWidth()) {
            return;
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int argb = source.getRGB(sx + (w - 1 - x), sy + y);
                if ((argb >>> 24) != 0) {
                    dest.setRGB(dx + x, dy + y, argb);
                }
            }
        }
    }

    private static void drawNearest(Graphics2D g, BufferedImage source,
                                    int sx, int sy, int w, int h, int dx, int dy) {
        if (sy + h > source.getHeight() || sx + w > source.getWidth()) {
            return;
        }
        Object old = g.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(source, dx, dy, dx + w, dy + h, sx, sy, sx + w, sy + h, null);
        if (old != null) {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
        }
    }

    private static void writeImageAtomically(BufferedImage image, Path destination) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "png", out)) {
            throw new IOException("PNG-кодировщик недоступен");
        }
        writeBytesAtomically(destination, out.toByteArray());
    }

    private static void writeBytesAtomically(Path destination, byte[] bytes) throws IOException {
        Path absolute = destination.toAbsolutePath();
        if (absolute.getParent() != null) {
            Files.createDirectories(absolute.getParent());
        }
        Path temp = absolute.resolveSibling(absolute.getFileName() + ".tmp");
        Files.write(temp, bytes);
        try {
            Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
