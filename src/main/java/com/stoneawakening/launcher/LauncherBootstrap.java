package com.stoneawakening.launcher;

import javafx.application.Application;

/**
 * Точка входа для упакованного приложения (jpackage) и запуска с classpath.
 *
 * <p>Наследование от {@link Application} намеренно отсутствует: иначе JVM требует
 * JavaFX в module-path и отказывается стартовать с сообщением «JavaFX runtime components
 * are missing». При этом сам {@link LauncherApp} остаётся обычным JavaFX-приложением.</p>
 */
public final class LauncherBootstrap {

    private LauncherBootstrap() {
    }

    public static void main(String[] args) {
        if (System.getProperty("java.net.useSystemProxies") == null) {
            System.setProperty("java.net.useSystemProxies", "true");
        }
        Application.launch(LauncherApp.class, args == null ? new String[0] : args);
    }
}
