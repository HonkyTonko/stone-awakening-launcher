package com.stoneawakening.launcher.i18n;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class L10nTest {

    @AfterEach
    void restoreRussian() {
        L10n.setLanguage(L10n.RUSSIAN);
    }

    @Test
    void russianIsDefaultAndUnknownCodesFallBackToRussian() {
        assertEquals("ru", L10n.DEFAULT_LANGUAGE);
        assertEquals("ru", L10n.normalizeLanguage(null));
        assertEquals("ru", L10n.normalizeLanguage(""));
        assertEquals("ru", L10n.normalizeLanguage("de"));
        assertEquals("ru", L10n.normalizeLanguage("ru"));
        assertEquals("en", L10n.normalizeLanguage("en"));
        assertEquals("en", L10n.normalizeLanguage(" EN "));
    }

    @Test
    void russianIsUsedByDefault() {
        L10n.setLanguage(L10n.DEFAULT_LANGUAGE);
        assertFalse(L10n.isEnglish());
        assertEquals("ru", L10n.languageCode());
        assertEquals("Главная", Text.NAV_HOME.tr());
        assertEquals("Настройки", Text.SETTINGS_TITLE.tr());
        assertEquals("Авто", Text.RAM_AUTO.tr());
        assertEquals("50% ОЗУ  ·  8 ГБ", Text.RAM_AUTO_DETAIL.tr("8 ГБ"));
        assertEquals("5 из 10", Text.FX_PROGRESS_OF.tr(5, 10));
    }

    @Test
    void englishTextsAreUsedAfterSwitch() {
        L10n.setLanguage(L10n.ENGLISH);
        assertTrue(L10n.isEnglish());
        assertEquals("en", L10n.languageCode());
        assertEquals("Home", Text.NAV_HOME.tr());
        assertEquals("Settings", Text.SETTINGS_TITLE.tr());
        assertEquals("Auto", Text.RAM_AUTO.tr());
        assertEquals("50% RAM  ·  8 GB", Text.RAM_AUTO_DETAIL.tr("8 GB"));
        assertEquals("5 of 10", Text.FX_PROGRESS_OF.tr(5, 10));
        assertEquals("Login failed.", Text.LOGIN_ERROR_DEFAULT.tr());
    }

    @Test
    void everyKeyHasNonBlankRussianAndEnglishText() {
        for (Text text : Text.values()) {
            L10n.setLanguage(L10n.RUSSIAN);
            String ru = text.tr();
            L10n.setLanguage(L10n.ENGLISH);
            String en = text.tr();
            assertFalse(ru == null || ru.isBlank(), () -> "empty Russian text for " + text);
            assertFalse(en == null || en.isBlank(), () -> "empty English text for " + text);
        }
    }
}
