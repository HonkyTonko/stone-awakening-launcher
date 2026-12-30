package com.stoneawakening.launcher;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AppConfigTest {

    @Test
    void acceptsMinecraftStyleNicknames() {
        assertTrue(AppConfig.isValidNickname("Alex"));
        assertTrue(AppConfig.isValidNickname("abc"));
        assertTrue(AppConfig.isValidNickname("_x_"));
        assertTrue(AppConfig.isValidNickname("Player_123456789"));
        assertTrue(AppConfig.isValidNickname("a".repeat(AppConfig.NICKNAME_MAX_LENGTH)));
    }

    @Test
    void rejectsNonNicknameLogins() {
        assertFalse(AppConfig.isValidNickname(null));
        assertFalse(AppConfig.isValidNickname(""));
        assertFalse(AppConfig.isValidNickname("ab"));
        assertFalse(AppConfig.isValidNickname("a".repeat(AppConfig.NICKNAME_MAX_LENGTH + 1)));
        assertFalse(AppConfig.isValidNickname("Алекс"));
        assertFalse(AppConfig.isValidNickname("алиса"));
        assertFalse(AppConfig.isValidNickname("alex@example.com"));
        assertFalse(AppConfig.isValidNickname("bad name"));
        assertFalse(AppConfig.isValidNickname("Alex!"));
        assertFalse(AppConfig.isValidNickname(" Alex "));
    }

    @Test
    void filterNicknameInputKeepsOnlyAllowedCharsAndLimitsLength() {
        assertEquals("Alex_123", AppConfig.filterNicknameInput("АлексAlex_123!@#"));
        assertEquals("", AppConfig.filterNicknameInput(null));
        assertEquals("", AppConfig.filterNicknameInput("русский текст"));
        assertEquals("abcdefghijklmnop", AppConfig.filterNicknameInput("abcdefghijklmnopqrstuvwxyz"));
        assertEquals("Player_123456789", AppConfig.filterNicknameInput("Player_1234567890123"));
    }

    @Test
    void brandingMatchesStoneAwakeningRequirements() {
        assertEquals("Stone Awakening", AppConfig.PROJECT_NAME);
        assertEquals("Stone", AppConfig.PROJECT_TITLE_LINE_1);
        assertEquals("Awakening", AppConfig.PROJECT_TITLE_LINE_2);
    }

    @Test
    void communityLinksPointToDiscordAndTelegram() {
        assertEquals("https://discord.gg/puMBnfTTk8", AppConfig.DISCORD_URL);
        assertEquals("https://t.me/qpyrock", AppConfig.TELEGRAM_URL);
    }

    @Test
    void versionCardShowsNeoForgeWithMinecraftVersionBelow() {
        assertEquals("NeoForge", AppConfig.DISPLAY_VERSION_TITLE);
        assertEquals("1.21.1", AppConfig.DISPLAY_VERSION_SUBTITLE);
        assertEquals("1.21.1", AppConfig.GAME_VERSION);
        assertEquals("21.1.269", AppConfig.NEOFORGE_VERSION);
        assertEquals("NeoForge 1.21.1", AppConfig.TARGET_PROFILE_ID);
    }

    @Test
    void autoRamModeUsesHalfOfTotalMemory() {
        assertEquals(0, AppConfig.RAM_AUTO);
        assertEquals(8192, AppConfig.autoRamMb(16384));
        assertEquals(4096, AppConfig.autoRamMb(8192));
        assertEquals(1024, AppConfig.autoRamMb(2048));
        assertEquals(32768, AppConfig.maxRamMb(65536));
        assertEquals(16384, AppConfig.maxRamMb(16384));
        assertEquals(2048, AppConfig.maxRamMb(1024));
        assertEquals(AppConfig.autoRamMb(AppConfig.totalRamMb()), AppConfig.resolveRamMb(AppConfig.RAM_AUTO));
        assertEquals(6144, AppConfig.resolveRamMb(6144));
        assertEquals(32768, AppConfig.resolveRamMb(65536));
    }

    @Test
    void downloadSourcesPointToOfficialMojangAndNeoForge() {
        assertEquals("https://piston-meta.mojang.com/mc/game/version_manifest_v2.json",
                AppConfig.MOJANG_VERSION_MANIFEST_URL);
        assertTrue(AppConfig.NEOFORGE_INSTALLER_URL.startsWith("https://maven.neoforged.net/releases/"));
        assertTrue(AppConfig.NEOFORGE_INSTALLER_URL.endsWith(
                "/neoforge-" + AppConfig.NEOFORGE_VERSION + "-installer.jar"));
    }
}
