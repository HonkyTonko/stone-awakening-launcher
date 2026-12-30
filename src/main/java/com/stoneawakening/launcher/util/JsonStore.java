package com.stoneawakening.launcher.util;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.stoneawakening.launcher.i18n.Text;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Единая точка чтения/записи JSON с атомарной заменой файлов. */
public final class JsonStore {

    private final Gson gson = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public Gson gson() {
        return gson;
    }

    /**
     * Читает JSON. Возвращает null, если файла нет. При повреждённом JSON выбрасывает IOException.
     */
    public <T> T read(Path file, Class<T> type) throws IOException {
        if (file == null || !Files.isRegularFile(file)) {
            return null;
        }
        try {
            String json = Files.readString(file, StandardCharsets.UTF_8);
            return gson.fromJson(json, type);
        } catch (JsonParseException e) {
            throw new IOException(Text.JSON_ERR_CORRUPT.tr(file.getFileName(), e.getMessage()), e);
        }
    }

    /** Безопасное чтение: при любой ошибке возвращает null. */
    public <T> T readQuietly(Path file, Class<T> type) {
        try {
            return read(file, type);
        } catch (Exception e) {
            return null;
        }
    }

    public void write(Path file, Object value) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        byte[] bytes = gson.toJson(value).getBytes(StandardCharsets.UTF_8);
        synchronized (this) {
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            Files.write(temp, bytes);
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(temp);
            }
        }
    }

    public String toJson(Object value) {
        return gson.toJson(value);
    }

    public <T> T fromJson(String json, Class<T> type) {
        return gson.fromJson(json, type);
    }
}
