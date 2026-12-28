package com.stoneawakening.launcher.model;

/** Результат попытки входа. */
public record AuthResult(boolean success, boolean networkError, String message, Account account) {

    public static AuthResult ok(Account account) {
        return new AuthResult(true, false, "", account);
    }

    public static AuthResult failure(String message) {
        return new AuthResult(false, false, message == null ? "Не удалось выполнить вход." : message, null);
    }

    public static AuthResult networkFailure(String message) {
        return new AuthResult(false, true, message == null ? "Сервер авторизации недоступен." : message, null);
    }
}
