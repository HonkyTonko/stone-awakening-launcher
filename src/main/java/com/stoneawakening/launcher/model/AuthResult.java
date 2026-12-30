package com.stoneawakening.launcher.model;

import com.stoneawakening.launcher.i18n.Text;

/** Результат попытки входа. */
public record AuthResult(boolean success, boolean networkError, String message, Account account) {

    public static AuthResult ok(Account account) {
        return new AuthResult(true, false, "", account);
    }

    public static AuthResult failure(String message) {
        return new AuthResult(false, false, message == null ? Text.LOGIN_ERROR_DEFAULT.tr() : message, null);
    }

    public static AuthResult networkFailure(String message) {
        return new AuthResult(false, true, message == null ? Text.AUTH_SERVER_UNAVAILABLE.tr() : message, null);
    }
}
