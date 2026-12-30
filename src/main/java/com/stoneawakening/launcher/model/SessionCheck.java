package com.stoneawakening.launcher.model;

import com.stoneawakening.launcher.i18n.Text;

/** Результат проверки сохранённой сессии через GET /api/me. */
public record SessionCheck(boolean valid, boolean networkError, String message, Account account) {

    public static SessionCheck ok(Account account) {
        return new SessionCheck(true, false, "", account);
    }

    public static SessionCheck invalid(String message) {
        return new SessionCheck(false, false, message == null ? Text.SESSION_OUTDATED.tr() : message, null);
    }

    public static SessionCheck networkFailure(String message) {
        return new SessionCheck(false, true, message == null ? Text.AUTH_SERVER_UNAVAILABLE.tr() : message, null);
    }
}
