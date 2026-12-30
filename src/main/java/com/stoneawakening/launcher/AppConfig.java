package com.stoneawakening.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;

/**
 * Единые константы и точки настройки лаунчера.
 *
 * <p>Внешние адреса можно переопределить системными свойствами или переменными окружения
 * (см. {@link #workerApiUrl()} и {@link #manifestUrl()}). Это удобно для локальных тестов
 * и для сборки под конкретный сервер без изменения исходников.</p>
 */
public final class AppConfig {

    private AppConfig() {
    }

    /** Название лаунчера на главном экране (двухстрочный логотип-надпись). */
    public static final String PROJECT_NAME = "Stone Awakening";
    public static final String PROJECT_TITLE_LINE_1 = "Stone";
    public static final String PROJECT_TITLE_LINE_2 = "Awakening";

    /** Внутреннее имя проекта / папки в Program Files. */
    public static final String APP_NAME = "StoneAwakening";
    public static final String APP_DIR_NAME = ".stoneawakening";

    /** Подписи карточки сборки на главном экране: крупно название загрузчика, мелко версия игры. */
    public static final String DISPLAY_VERSION_TITLE = "NeoForge";
    public static final String DISPLAY_VERSION_SUBTITLE = "1.21.1";

    /** Версия игры, версия NeoForge и профиль, который лаунчер ищет в versions/. */
    public static final String GAME_VERSION = "1.21.1";
    public static final String NEOFORGE_VERSION = "21.1.269";
    public static final String TARGET_PROFILE_ID = "NeoForge 1.21.1";

    /** Источники загрузки версии Minecraft (Mojang) и установщика NeoForge. */
    public static final String MOJANG_VERSION_MANIFEST_URL =
            "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json";
    public static final String MOJANG_RESOURCES_URL = "https://resources.download.minecraft.net";
    public static final String MOJANG_LIBRARIES_URL = "https://libraries.minecraft.net";
    public static final String NEOFORGE_MAVEN_URL = "https://maven.neoforged.net/releases";
    public static final String NEOFORGE_INSTALLER_URL = NEOFORGE_MAVEN_URL + "/net/neoforged/neoforge/"
            + NEOFORGE_VERSION + "/neoforge-" + NEOFORGE_VERSION + "-installer.jar";

    /** Никнейм игрока: как в Minecraft — 3–16 символов, только латиница, цифры и «_». */
    public static final int NICKNAME_MIN_LENGTH = 3;
    public static final int NICKNAME_MAX_LENGTH = 16;
    private static final Pattern NICKNAME_PATTERN =
            Pattern.compile("^[A-Za-z0-9_]{" + NICKNAME_MIN_LENGTH + "," + NICKNAME_MAX_LENGTH + "}$");

    /** Текст правила для подсказок и ошибок. */
    public static final String NICKNAME_RULE = "3–16 символов: латиница, цифры и «_»";

    /** Cloudflare Workers API. Адрес задеплоенного воркера stone-awakening-accounts. */
    public static final String WORKER_API_URL = "https://stone-awakening-accounts.bluescreen120.workers.dev";

    /**
     * Альтернативные HTTPS-порты Cloudflare для API аккаунтов: используются, если порт 443
     * недоступен напрямую (некоторые мобильные операторы режут HTTPS к Cloudflare).
     */
    public static final List<Integer> WORKER_FALLBACK_HTTPS_PORTS = List.of(2053, 2083, 2087, 2096);

    /** Сайт Stone Awakening: кнопка регистрации в форме входа открывает эту страницу в браузере. */
    public static final String REGISTER_URL = "https://honkytonko.github.io/stone-awakening/";

    /** Сообщество Stone Awakening: кнопки Discord и Telegram в боковой панели. */
    public static final String DISCORD_URL = "https://discord.gg/puMBnfTTk8";
    public static final String TELEGRAM_URL = "https://t.me/qpyrock";

    /** Единый манифест обновлений на GitHub (репозиторий stone-awakening-updates). */
    public static final String MANIFEST_URL =
            "https://raw.githubusercontent.com/HonkyTonko/stone-awakening-updates/main/manifest.json";

    /** Ссылка на страницу релизов лаунчера (для ручной установки/скачивания). */
    public static final String RELEASES_URL =
            "https://github.com/HonkyTonko/stone-awakening-launcher/releases/latest";

    /**
     * Версия самого лаунчера. Берётся из version.properties, который Maven фильтрует
     * из {@code project.version} в pom.xml, чтобы версия сборки и версия в коде не расходились.
     */
    public static final String CURRENT_LAUNCHER_VERSION = loadLauncherVersion();

    public static final String DEFAULT_SERVER_ADDRESS = "play.stoneawakening.ru";

    /** Размеры окна: значения по умолчанию, минимум и координатная сетка макета. */
    public static final int DEFAULT_WINDOW_WIDTH = 1280;
    public static final int DEFAULT_WINDOW_HEIGHT = 728;
    public static final int MIN_WINDOW_WIDTH = 980;
    public static final int MIN_WINDOW_HEIGHT = 558;
    public static final double DESIGN_WIDTH = 1662.0;
    public static final double DESIGN_HEIGHT = 946.0;
    /** Минимальная видимая ширина макета слева (сайдбар + колонка 543 px + запас). */
    public static final double MIN_VISIBLE_DESIGN_WIDTH = 720.0;
    /** Радиус скругления углов окна в единицах макета. */
    public static final double WINDOW_CORNER_RADIUS = 22.0;

    /** Ограничения ползунка оперативной памяти. */
    public static final int MIN_RAM_MB = 1024;
    public static final int MAX_RAM_MB_HARD = 32768;
    public static final int RAM_STEP_MB = 512;
    public static final int DEFAULT_RAM_MB = 4096;
    /** Значение ramMb для режима «Авто»: 50% от общей оперативной памяти компьютера. */
    public static final int RAM_AUTO = 0;
    /** Доля общей оперативной памяти в режиме «Авто». */
    public static final int RAM_AUTO_PERCENT = 50;

    /** Общий объём оперативной памяти компьютера в мегабайтах (с запасным значением). */
    public static int totalRamMb() {
        try {
            var os = java.lang.management.ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
                long totalMb = sun.getTotalMemorySize() / (1024L * 1024L);
                if (totalMb > 0) {
                    return (int) Math.min(Integer.MAX_VALUE, totalMb);
                }
            }
        } catch (Throwable ignored) {
            // не критично — используем запасное значение
        }
        return 16384;
    }

    /** Максимальное значение ползунка ОЗУ для компьютера с указанным объёмом памяти. */
    public static int maxRamMb(int totalRamMb) {
        int rounded = (int) ((totalRamMb / (long) RAM_STEP_MB) * RAM_STEP_MB);
        return Math.max(2048, Math.min(MAX_RAM_MB_HARD, rounded));
    }

    /** Режим «Авто»: 50% от общей памяти, выровненные по шагу и ограниченные допустимыми рамками. */
    public static int autoRamMb(int totalRamMb) {
        long half = Math.round(totalRamMb * (RAM_AUTO_PERCENT / 100.0) / RAM_STEP_MB) * RAM_STEP_MB;
        return (int) Math.max(MIN_RAM_MB, Math.min(maxRamMb(totalRamMb), half));
    }

    /** Значение ОЗУ для запуска игры: ручное значение из настроек или 50% при режиме «Авто». */
    public static int resolveRamMb(int configuredRamMb) {
        if (configuredRamMb <= 0) {
            return autoRamMb(totalRamMb());
        }
        return Math.max(MIN_RAM_MB, Math.min(MAX_RAM_MB_HARD, configuredRamMb));
    }

    public static final int HTTP_CONNECT_TIMEOUT_SECONDS = 10;
    /** Короткий connect-таймаут для API аккаунтов, чтобы быстро перейти на резервный порт. */
    public static final int WORKER_CONNECT_TIMEOUT_SECONDS = 4;
    /** Таймаут подключения к прокси (обычно локальный 127.0.0.1, с запасом). */
    public static final int PROXY_CONNECT_TIMEOUT_SECONDS = 5;
    public static final int HTTP_REQUEST_TIMEOUT_SECONDS = 25;
    public static final int MANIFEST_REQUEST_TIMEOUT_SECONDS = 30;
    public static final long MAX_MANIFEST_BYTES = 8L * 1024 * 1024;
    public static final long MAX_SKIN_BYTES = 512L * 1024;

    public static final String USER_AGENT = "StoneAwakeningLauncher/" + CURRENT_LAUNCHER_VERSION;

    public static final String PROP_LAUNCHER_DIR = "stoneawakening.launcherDir";
    public static final String PROP_GAME_DIR = "stoneawakening.gameDir";
    public static final String PROP_ASSETS_DIR = "stoneawakening.assetsDir";
    public static final String PROP_LIBRARIES_DIR = "stoneawakening.librariesDir";
    public static final String PROP_VERSIONS_DIR = "stoneawakening.versionsDir";
    public static final String PROP_WORKER_URL = "stoneawakening.workerUrl";
    public static final String PROP_MANIFEST_URL = "stoneawakening.manifestUrl";
    /**
     * Явный HTTP-прокси (например, {@code http://127.0.0.1:10809}) или {@code direct}
     * для принудительного прямого соединения. Если не задан, используется системный прокси ОС
     * или переменные окружения HTTPS_PROXY/HTTP_PROXY/NO_PROXY.
     */
    public static final String PROP_PROXY = "stoneawakening.proxy";

    public static final String ENV_LAUNCHER_DIR = "STONEAWAKENING_LAUNCHER_DIR";
    public static final String ENV_WORKER_URL = "STONEAWAKENING_WORKER_URL";
    public static final String ENV_MANIFEST_URL = "STONEAWAKENING_MANIFEST_URL";

    /** Адрес API авторизации с учётом переопределений. */
    public static String workerApiUrl() {
        return trimTrailingSlash(firstNonBlank(
                System.getProperty(PROP_WORKER_URL),
                System.getenv(ENV_WORKER_URL),
                WORKER_API_URL));
    }

    /** Адрес манифеста с учётом переопределений. */
    public static String manifestUrl() {
        return firstNonBlank(
                System.getProperty(PROP_MANIFEST_URL),
                System.getenv(ENV_MANIFEST_URL),
                MANIFEST_URL);
    }

    /** true, если строка — корректный никнейм Minecraft (3–16 символов: A-Z, a-z, 0-9, _). */
    public static boolean isValidNickname(String value) {
        return value != null && NICKNAME_PATTERN.matcher(value).matches();
    }

    /**
     * Оставляет в строке только допустимые для никнейма символы (латиница, цифры, «_»)
     * и ограничивает длину 16 символами. Используется для фильтрации ввода в поле логина.
     */
    public static String filterNicknameInput(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), NICKNAME_MAX_LENGTH));
        for (int i = 0; i < raw.length() && sb.length() < NICKNAME_MAX_LENGTH; i++) {
            char c = raw.charAt(i);
            if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** true, если адрес воркера всё ещё является демо-заглушкой. */
    public static boolean isWorkerPlaceholder(String url) {
        return url == null || url.isBlank() || url.contains("your-worker.your-subdomain");
    }

    private static String loadLauncherVersion() {
        try (InputStream in = AppConfig.class.getResourceAsStream("/version.properties")) {
            if (in != null) {
                Properties props = new Properties();
                props.load(in);
                String value = props.getProperty("version", "").trim();
                if (!value.isEmpty() && !value.contains("${")) {
                    return value;
                }
            }
        } catch (IOException ignored) {
            // переходим к манифесту jar
        }
        Package pkg = AppConfig.class.getPackage();
        String manifestVersion = pkg == null ? null : pkg.getImplementationVersion();
        if (manifestVersion != null && !manifestVersion.isBlank() && !manifestVersion.contains("${")) {
            return manifestVersion.trim();
        }
        return "0.0.0-dev";
    }

    public static String trimTrailingSlash(String value) {
        if (value == null) {
            return "";
        }
        String result = value.trim();
        while (result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    public static String firstNonBlank(String... values) {
        if (values != null) {
            for (String value : values) {
                if (value != null && !value.isBlank()) {
                    return value.trim();
                }
            }
        }
        return "";
    }
}
