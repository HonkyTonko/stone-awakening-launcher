package com.stoneawakening.launcher.util;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.logging.FileHandler;
import java.util.logging.Formatter;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** Логирование лаунчера в %APPDATA%\.stoneawakening\logs\launcher.log. */
public final class AppLog {

    private static final Logger LOGGER = Logger.getLogger("StoneAwakening");
    private static volatile boolean initialized;
    private static volatile Path logDir;

    private AppLog() {
    }

    public static synchronized void init(Path logsDir) {
        if (initialized) {
            return;
        }
        logDir = logsDir;
        try {
            Files.createDirectories(logsDir);
            Path file = logsDir.resolve("launcher.log");
            FileHandler handler = new FileHandler(file.toString(), 2 * 1024 * 1024, 3, true);
            handler.setEncoding(StandardCharsets.UTF_8.name());
            handler.setFormatter(new Formatter() {
                private final DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

                @Override
                public String format(LogRecord record) {
                    String thrown = "";
                    if (record.getThrown() != null) {
                        thrown = "\n" + stackTrace(record.getThrown());
                    }
                    return "%s [%s] %s: %s%s%n".formatted(
                            fmt.format(LocalDateTime.now()),
                            record.getLevel().getName(),
                            record.getLoggerName(),
                            record.getMessage(),
                            thrown);
                }
            });
            LOGGER.setUseParentHandlers(false);
            LOGGER.setLevel(Level.ALL);
            LOGGER.addHandler(handler);
        } catch (IOException e) {
            System.err.println("Не удалось инициализировать лог лаунчера: " + e.getMessage());
        }
        initialized = true;
    }

    public static void info(String message) {
        LOGGER.info(message);
    }

    public static void warn(String message) {
        LOGGER.warning(message);
    }

    public static void error(String message, Throwable error) {
        LOGGER.log(Level.SEVERE, message, error);
    }

    public static void error(String message) {
        LOGGER.severe(message);
    }

    public static String stackTrace(Throwable error) {
        if (error == null) {
            return "";
        }
        java.io.StringWriter sw = new java.io.StringWriter();
        error.printStackTrace(new java.io.PrintWriter(sw));
        return sw.toString();
    }

    /** Дописывает строки в отдельный лог-файл (например, logs/launcher-game.log). */
    public static void appendLines(Path file, Iterable<String> lines) {
        try {
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            StringBuilder sb = new StringBuilder();
            for (String line : lines) {
                sb.append(line).append(System.lineSeparator());
            }
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            // Логирование не должно ломать запуск игры.
        }
    }

    public static Path logDir() {
        return logDir;
    }
}
