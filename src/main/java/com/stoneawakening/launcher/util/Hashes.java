package com.stoneawakening.launcher.util;

import com.stoneawakening.launcher.i18n.Text;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;

/** Утилиты SHA-256 и проверки безопасности относительных путей. */
public final class Hashes {

    private static final HexFormat HEX = HexFormat.of();

    private Hashes() {
    }

    public static String sha256Hex(Path file) throws IOException {
        return digestHex(file, newDigest());
    }

    /** SHA-1 файла — формат контрольных сумм в манифестах Mojang и Maven. */
    public static String sha1Hex(Path file) throws IOException {
        return digestHex(file, newSha1());
    }

    public static String sha1Hex(byte[] bytes) {
        MessageDigest digest = newSha1();
        return HEX.formatHex(digest.digest(bytes));
    }

    public static boolean isValidSha1(String value) {
        return value != null && value.matches("(?i)[0-9a-f]{40}");
    }

    private static String digestHex(Path file, MessageDigest digest) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[64 * 1024];
            int read;
            while ((read = in.read(buffer)) != -1) {
                digest.update(buffer, 0, read);
            }
        }
        return HEX.formatHex(digest.digest());
    }

    private static MessageDigest newSha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(Text.HASHES_ERR_NO_SHA1.tr(), e);
        }
    }

    public static String sha256Hex(byte[] bytes) {
        MessageDigest digest = newDigest();
        return HEX.formatHex(digest.digest(bytes));
    }

    public static boolean isValidSha256(String value) {
        return value != null && value.matches("(?i)[0-9a-f]{64}");
    }

    public static boolean contentMatches(Path file, String expectedSha256) {
        if (file == null || expectedSha256 == null || !Files.isRegularFile(file)) {
            return false;
        }
        try {
            return sha256Hex(file).equalsIgnoreCase(expectedSha256.trim());
        } catch (IOException e) {
            return false;
        }
    }

    /**
     * Проверяет, что путь из манифеста относительный, безопасный и не пытается выйти за пределы
     * рабочей папки. Возвращает нормализованный путь с прямыми слешами.
     *
     * @throws IllegalArgumentException если путь недопустим
     */
    public static String normalizeRelativePath(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException(Text.HASHES_ERR_EMPTY_PATH.tr());
        }
        String path = raw.trim().replace('\\', '/');
        if (path.isEmpty()) {
            throw new IllegalArgumentException(Text.HASHES_ERR_EMPTY_PATH.tr());
        }
        if (path.indexOf('\0') >= 0) {
            throw new IllegalArgumentException(Text.HASHES_ERR_BAD_CHAR.tr(raw));
        }
        if (path.startsWith("/") || path.matches("^[A-Za-z]:.*")) {
            throw new IllegalArgumentException(Text.HASHES_ERR_ABSOLUTE.tr(raw));
        }
        String[] parts = path.split("/");
        StringBuilder normalized = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty() || part.equals(".") || part.equals("..")) {
                throw new IllegalArgumentException(Text.HASHES_ERR_SEGMENT.tr(raw));
            }
            if (!part.matches("[A-Za-z0-9._\\- \\p{L}()\\[\\]+@]+")) {
                throw new IllegalArgumentException(Text.HASHES_ERR_BAD_CHARS.tr(raw));
            }
            if (!normalized.isEmpty()) {
                normalized.append('/');
            }
            normalized.append(part);
        }
        String result = normalized.toString();
        if (result.toLowerCase(Locale.ROOT).endsWith(".disabled")) {
            throw new IllegalArgumentException(Text.HASHES_ERR_DISABLED.tr(raw));
        }
        return result;
    }

    public static String normalizeCachePath(String raw) {
        return normalizeRelativePath(raw);
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(Text.HASHES_ERR_NO_SHA256.tr(), e);
        }
    }
}
