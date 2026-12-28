package com.stoneawakening.launcher.model;

/** Ошибка запуска игры с понятным пользователю сообщением. */
public class LaunchException extends Exception {

    public LaunchException(String message) {
        super(message);
    }

    public LaunchException(String message, Throwable cause) {
        super(message, cause);
    }
}
