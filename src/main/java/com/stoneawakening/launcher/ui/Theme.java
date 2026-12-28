package com.stoneawakening.launcher.ui;

import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontPosture;
import javafx.scene.text.FontWeight;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Палитра, шрифты и базовые параметры интерфейса. */
public final class Theme {

    private Theme() {
    }

    // Цвета из утверждённого макета
    public static final Color CREAM = Color.web("#FDF1E0");
    public static final Color CREAM_LIGHT = Color.web("#FFF8EC");
    public static final Color CARD_FILL = Color.web("#FFF9EE");
    public static final Color DARK_GREEN = Color.web("#0B4A17");
    public static final Color DEEP_GREEN = Color.web("#064715");
    public static final Color PLAY_GREEN = Color.web("#1B8020");
    public static final Color PLAY_GREEN_HOVER = Color.web("#1F9127");
    public static final Color PLAY_GREEN_PRESSED = Color.web("#176C1B");
    public static final Color TILE_GREEN = Color.web("#CCEDA8");
    public static final Color BORDER = Color.web("#E7D7C4");
    public static final Color BORDER_STRONG = Color.web("#D9C6B0");
    public static final Color MUTED = Color.web("#8D8B81");
    public static final Color MUTED_DARK = Color.web("#6E6D65");
    public static final Color ERROR = Color.web("#B3261E");
    public static final Color ERROR_SOFT = Color.web("#F9E2DE");
    public static final Color WARNING = Color.web("#B26A00");
    public static final Color FIELD_BG = Color.rgb(255, 252, 245, 0.92);

    /**
     * Степени насыщенности из макета. Шрифт Russo One поставляется в одном начертании,
     * поэтому все степени используют один и тот же файл (API оставлен для совместимости).
     */
    public enum Weight {
        REGULAR, MEDIUM, SEMIBOLD, BOLD, EXTRABOLD, BLACK
    }

    /** Единственный шрифт интерфейса — Russo One (как на сайте Stone Awakening и в логотипе). */
    public static final String FONT_FAMILY = "Russo One";
    private static final String FONT_RESOURCE = "/assets/fonts/RussoOne-Regular.ttf";

    private static volatile byte[] fontBytes;
    private static final Map<String, Font> SIZE_CACHE = new ConcurrentHashMap<>();
    private static volatile boolean loaded;

    /**
     * Загружает TTF-файл Russo One из classpath. Вызывать до создания UI.
     *
     * <p>Байты шрифта сохраняются, чтобы затем создавать шрифт любого размера
     * (в JavaFX нет deriveFont, а Font.loadFont(InputStream, size) возвращает нужный размер).</p>
     */
    public static synchronized void loadFonts() {
        if (loaded) {
            return;
        }
        try (InputStream in = Theme.class.getResourceAsStream(FONT_RESOURCE)) {
            if (in != null) {
                byte[] bytes = in.readAllBytes();
                Font font = Font.loadFont(new ByteArrayInputStream(bytes), 16);
                if (font != null) {
                    fontBytes = bytes;
                }
            }
        } catch (Exception ignored) {
            // останется системный шрифт из запасного варианта
        }
        loaded = true;
    }

    /** Шрифт Russo One нужного размера (с кэшированием по размеру). */
    public static Font font(Weight weight, double size) {
        if (!loaded) {
            loadFonts();
        }
        String key = String.format(java.util.Locale.ROOT, "%.3f", size);
        Font cached = SIZE_CACHE.get(key);
        if (cached != null) {
            return cached;
        }
        Font built = buildFont(size);
        SIZE_CACHE.put(key, built);
        return built;
    }

    private static Font buildFont(double size) {
        byte[] bytes = fontBytes;
        if (bytes != null) {
            try {
                Font font = Font.loadFont(new ByteArrayInputStream(bytes), size);
                if (font != null) {
                    return font;
                }
            } catch (Exception ignored) {
                // переходим к запасному варианту
            }
        }
        return Font.font("Segoe UI", FontWeight.NORMAL, FontPosture.REGULAR, size);
    }

    /**
     * Шрифт для скрытых точек пароля: системный Segoe UI, чтобы маска ввода выглядела
     * привычно и не зависела от глифов основного шрифта интерфейса.
     */
    public static Font passwordMaskFont(double size) {
        return Font.font("Segoe UI", FontWeight.NORMAL, size);
    }

    public static Color alpha(Color color, double opacity) {
        return Color.color(color.getRed(), color.getGreen(), color.getBlue(), opacity);
    }
}
