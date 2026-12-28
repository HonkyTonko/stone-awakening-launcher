package com.stoneawakening.launcher.model;

/**
 * Сохраняемая сессия (session.json). Создаётся только при включённом «Запомнить меня».
 * Пароль никогда не сохраняется.
 */
public class Session {

    private Account account;
    private boolean rememberMe;
    private String savedAt;

    public Session() {
    }

    public Session(Account account, boolean rememberMe, String savedAt) {
        this.account = account;
        this.rememberMe = rememberMe;
        this.savedAt = savedAt;
    }

    public Account getAccount() {
        return account;
    }

    public void setAccount(Account account) {
        this.account = account;
    }

    public boolean isRememberMe() {
        return rememberMe;
    }

    public void setRememberMe(boolean rememberMe) {
        this.rememberMe = rememberMe;
    }

    public String getSavedAt() {
        return savedAt;
    }

    public void setSavedAt(String savedAt) {
        this.savedAt = savedAt;
    }
}
