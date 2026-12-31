package com.stoneawakening.launcher;

import com.stoneawakening.launcher.ui.LauncherRoot;
import com.stoneawakening.launcher.ui.Snapshotter;
import com.stoneawakening.launcher.ui.Theme;
import com.stoneawakening.launcher.util.AppLog;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.input.KeyCode;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import java.nio.file.Path;

/**
 * Точка входа JavaFX-лаунчера StoneAwakening.
 *
 * <p>Окно прозрачное (StageStyle.TRANSPARENT) со скруглёнными углами; содержимое —
 * {@link LauncherRoot}, который масштабирует макет 1662×946 под размер окна.</p>
 *
 * <p>Служебные параметры для QA (системные свойства):</p>
 * <ul>
 *   <li>{@code stoneawakening.window.width} / {@code stoneawakening.window.height} — стартовый размер окна;</li>
 *   <li>{@code stoneawakening.snapshot} — путь к PNG: после загрузки сохранить снимок окна и выйти;</li>
 *   <li>{@code stoneawakening.qa.alwaysOnTop=true} — закрепить окно поверх остальных (для автотестов).</li>
 * </ul>
 */
public final class LauncherApp extends Application {

    private static final String PROP_SNAPSHOT = "stoneawakening.snapshot";
    private static final String PROP_WINDOW_WIDTH = "stoneawakening.window.width";
    private static final String PROP_WINDOW_HEIGHT = "stoneawakening.window.height";

    @Override
    public void start(Stage stage) {
        // Окно может скрываться на время игры (stage.hide()): не завершаем приложение,
        // пока последнее окно скрыто; выход выполняется явно через Platform.exit().
        Platform.setImplicitExit(false);
        if (System.getProperty("java.net.useSystemProxies") == null) {
            System.setProperty("java.net.useSystemProxies", "true");
        }
        Theme.loadFonts();
        LauncherPaths paths = LauncherPaths.createDefault();
        LauncherContext ctx = LauncherContext.create(paths);
        AppLog.info("Запуск лаунчера " + AppConfig.CURRENT_LAUNCHER_VERSION
                + " | папка лаунчера: " + paths.launcherDir()
                + " | папка игры: " + paths.gameDir()
                + " | Java: " + System.getProperty("java.version"));

        // Размер окна: системное свойство (QA) → сохранённый в настройках → значение по умолчанию.
        double width = sizeProperty(PROP_WINDOW_WIDTH, ctx.settings().getWindowWidth(), AppConfig.MIN_WINDOW_WIDTH);
        double height = sizeProperty(PROP_WINDOW_HEIGHT, ctx.settings().getWindowHeight(), AppConfig.MIN_WINDOW_HEIGHT);
        var screenBounds = javafx.stage.Screen.getPrimary().getVisualBounds();
        width = Math.max(AppConfig.MIN_WINDOW_WIDTH, Math.min(width, screenBounds.getWidth()));
        height = Math.max(AppConfig.MIN_WINDOW_HEIGHT, Math.min(height, screenBounds.getHeight()));

        LauncherRoot root = new LauncherRoot(stage, ctx);
        Scene scene = new Scene(root, width, height, Color.TRANSPARENT);
        var css = LauncherApp.class.getResource("/assets/ui/launcher.css");
        if (css != null) {
            scene.getStylesheets().add(css.toExternalForm());
        }

        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("StoneAwakening Launcher");
        stage.setScene(scene);
        stage.setMinWidth(AppConfig.MIN_WINDOW_WIDTH);
        stage.setMinHeight(AppConfig.MIN_WINDOW_HEIGHT);
        try (var in = LauncherApp.class.getResourceAsStream("/assets/ui/logo.png")) {
            if (in != null) {
                stage.getIcons().add(new Image(in));
            }
        } catch (Exception ignored) {
            // без иконки окно работает как обычно
        }
        scene.setOnKeyPressed(e -> {
            if (e.getCode() == KeyCode.ESCAPE) {
                root.handleEscape();
            }
        });

        stage.show();
        // QA-хук: закрепить окно поверх остальных, чтобы синтетические клики и снимки экрана
        // при автоматической проверке не перекрывались другими окнами рабочего стола.
        if (Boolean.getBoolean("stoneawakening.qa.alwaysOnTop")) {
            stage.setAlwaysOnTop(true);
        }
        centerOnScreen(stage);
        root.init();

        // QA-хук также доступен аргументом командной строки: StoneAwakening.exe --snapshot=C:\path\shot.png
        String snapshotArg = getParameters().getNamed().get("snapshot");
        if (snapshotArg != null && !snapshotArg.isBlank() && System.getProperty(PROP_SNAPSHOT) == null) {
            System.setProperty(PROP_SNAPSHOT, snapshotArg);
        }
        String snapshotPath = System.getProperty(PROP_SNAPSHOT);
        if (snapshotPath != null && !snapshotPath.isBlank()) {
            scheduleSnapshot(stage, root, Path.of(snapshotPath));
        }
    }

    private static double sizeProperty(String key, double fallback, double minimum) {
        try {
            String raw = System.getProperty(key);
            if (raw != null && !raw.isBlank()) {
                double value = Double.parseDouble(raw.trim());
                if (value >= minimum) {
                    return value;
                }
            }
        } catch (NumberFormatException ignored) {
            // используем значение по умолчанию
        }
        return Math.max(minimum, fallback > 0 ? fallback : minimum);
    }

    private static void centerOnScreen(Stage stage) {
        javafx.geometry.Rectangle2D bounds = javafx.stage.Screen.getPrimary().getVisualBounds();
        stage.setX(bounds.getMinX() + (bounds.getWidth() - stage.getWidth()) / 2.0);
        stage.setY(bounds.getMinY() + (bounds.getHeight() - stage.getHeight()) / 2.0);
    }

    /** QA-хук: снимок окна после полной отрисовки (используется при сверке с макетом). */
    private static void scheduleSnapshot(Stage stage, LauncherRoot root, Path target) {
        PauseTransition pause = new PauseTransition(Duration.millis(1800));
        pause.setOnFinished(e -> {
            try {
                Snapshotter.savePng(root, target);
                AppLog.info("Снимок окна сохранён: " + target.toAbsolutePath());
            } catch (Exception ex) {
                AppLog.error("Не удалось сохранить снимок окна", ex);
            } finally {
                stage.close();
                Platform.exit();
            }
        });
        pause.play();
    }

    public static void main(String[] args) {
        launch(args);
    }
}
