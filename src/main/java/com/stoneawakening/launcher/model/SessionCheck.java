package com.stoneawakening.launcher.model;

/** Результат проверки сохранённой сессии через GET /api/me. */
public record SessionCheck(boolean valid, boolean networkError, String message, Account account) {

    public static SessionCheck ok(Account account) {
        return new SessionCheck(true, false, "", account);
    }

    public static SessionCheck invalid(String message) {
        return new SessionCheck(false, false, message == null ? "Сессия устарела. Войдите снова." : message, null);
    }

    public static SessionCheck networkFailure(String message) {
        return new SessionCheck(false, true, message == null ? "Сервер авторизации недоступен." : message, null);
    }
}
