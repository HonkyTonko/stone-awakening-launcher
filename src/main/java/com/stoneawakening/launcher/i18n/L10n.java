package com.stoneawakening.launcher.i18n;

import java.util.Locale;

/**
 * Текущий язык интерфейса лаунчера.
 *
 * <p>По умолчанию интерфейс русский. Язык хранится в {@code launcher_config.json}
 * (поле {@code language}: {@code "ru"} или {@code "en"}) и применяется при запуске
 * и при переключении в настройках.</p>
 */
public final class L10n {

    /** Код языка по умолчанию — русский. */
    public static final String DEFAULT_LANGUAGE = "ru";
    /** Код английского языка. */
    public static final String ENGLISH = "en";
    /** Код русского языка. */
    public static final String RUSSIAN = "ru";

    private static volatile boolean english;

    private L10n() {
    }

    /** Устанавливает язык по коду из настроек; неизвестные значения дают русский. */
    public static void setLanguage(String code) {
        english = isEnglishCode(code);
    }

    /** Нормализует код языка: {@code "en"} → English, всё остальное → русский. */
    public static String normalizeLanguage(String code) {
        return isEnglishCode(code) ? ENGLISH : RUSSIAN;
    }

    public static boolean isEnglishCode(String code) {
        return code != null && ENGLISH.equalsIgnoreCase(code.trim());
    }

    public static boolean isEnglish() {
        return english;
    }

    public static String languageCode() {
        return english ? ENGLISH : RUSSIAN;
    }

    static String select(String ru, String en) {
        return english ? en : ru;
    }

    static String format(String pattern, Object... args) {
        if (args == null || args.length == 0) {
            return pattern;
        }
        return String.format(Locale.ROOT, pattern, args);
    }
}
