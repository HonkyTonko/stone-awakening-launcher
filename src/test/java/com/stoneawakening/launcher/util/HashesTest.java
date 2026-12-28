package com.stoneawakening.launcher.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HashesTest {

    @TempDir
    Path tmp;

    @Test
    void sha256MatchesKnownVector() throws Exception {
        Path file = tmp.resolve("abc.txt");
        Files.writeString(file, "abc", StandardCharsets.UTF_8);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", Hashes.sha256Hex(file));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                Hashes.sha256Hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void validatesSha256Format() {
        assertTrue(Hashes.isValidSha256("A".repeat(64)));
        assertTrue(Hashes.isValidSha256("0123456789abcdef".repeat(4)));
        assertFalse(Hashes.isValidSha256("abc"));
        assertFalse(Hashes.isValidSha256("g".repeat(64)));
        assertFalse(Hashes.isValidSha256(null));
    }

    @Test
    void sha1MatchesKnownVectorForBytesAndFile() throws Exception {
        // SHA-1("abc") = a9993e364706816aba3e25717850c26c9cd0d89d
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d",
                Hashes.sha1Hex("abc".getBytes(StandardCharsets.UTF_8)));
        Path file = tmp.resolve("abc-sha1.txt");
        Files.writeString(file, "abc", StandardCharsets.UTF_8);
        assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d", Hashes.sha1Hex(file));
    }

    @Test
    void validatesSha1Format() {
        assertTrue(Hashes.isValidSha1("a9993e364706816aba3e25717850c26c9cd0d89d"));
        assertTrue(Hashes.isValidSha1("A".repeat(40)));
        assertFalse(Hashes.isValidSha1("abc"));
        assertFalse(Hashes.isValidSha1("g".repeat(40)));
        assertFalse(Hashes.isValidSha1("a".repeat(39)));
        assertFalse(Hashes.isValidSha1(null));
    }

    @Test
    void contentMatchesComparesIgnoringCaseAndTrims() throws Exception {
        Path file = tmp.resolve("data.bin");
        Files.writeString(file, "hello");
        String hash = Hashes.sha256Hex(file);
        assertTrue(Hashes.contentMatches(file, hash.toUpperCase()));
        assertTrue(Hashes.contentMatches(file, "  " + hash + "  "));
        assertFalse(Hashes.contentMatches(file, "0".repeat(64)));
        assertFalse(Hashes.contentMatches(tmp.resolve("missing.bin"), hash));
    }

    @Test
    void normalizesSafeRelativePaths() {
        assertEquals("mods/jei.jar", Hashes.normalizeRelativePath("mods\\jei.jar"));
        assertEquals("config/server.toml", Hashes.normalizeRelativePath(" config/server.toml "));
        assertEquals("mods/Мод [v1.0]+.jar", Hashes.normalizeRelativePath("mods/Мод [v1.0]+.jar"));
        assertEquals("kubejs/startup_scripts/a.js", Hashes.normalizeRelativePath("kubejs/startup_scripts/a.js"));
    }

    @Test
    void rejectsTraversalAbsoluteAndDisabledPaths() {
        assertRejected("../evil.txt");
        assertRejected("mods/../../evil.txt");
        assertRejected("mods/./jei.jar");
        assertRejected("mods//jei.jar");
        assertRejected("/etc/passwd");
        assertRejected("C:/Windows/system32/x.dll");
        assertRejected("C:\\Windows\\x.dll");
        assertRejected("mods/jei.jar.disabled");
        assertRejected("mods/bad\0name.jar");
        assertRejected("mods/bad:name.jar");
        assertRejected("mods/*.jar");
        assertRejected("");
        assertRejected(null);
    }

    private static void assertRejected(String raw) {
        assertThrows(IllegalArgumentException.class, () -> Hashes.normalizeRelativePath(raw),
                "Ожидался отказ для пути: " + raw);
    }
}
