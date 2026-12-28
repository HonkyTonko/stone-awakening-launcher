package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.Account;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

/**
 * Ручной QA-прогон интерфейса: последовательно открывает экраны лаунчера и сохраняет снимки
 * в каталог {@code qa.out} (по умолчанию target/qa-screens). Не является JUnit-тестом и не
 * входит в дистрибутив; запускается вручную во время разработки.
 */
public final class UiScreenshots extends Application {

    private Path outDir;
    private LauncherRoot root;
    private final List<Runnable> steps = new ArrayList<>();
    private int stepIndex = 0;

    @Override
    public void start(Stage stage) throws Exception {
        outDir = Path.of(System.getProperty("qa.out", "target/qa-screens")).toAbsolutePath();
        Files.createDirectories(outDir);
        Path gameDir = Files.createTempDirectory("stoneawakening-qa-");
        seedGameDir(gameDir);

        System.setProperty(AppConfig.PROP_GAME_DIR, gameDir.toString());
        System.setProperty(AppConfig.PROP_MANIFEST_URL, "http://127.0.0.1:9/manifest.json");
        System.setProperty(AppConfig.PROP_WORKER_URL, "http://127.0.0.1:9");

        Theme.loadFonts();
        LauncherPaths paths = LauncherPaths.of(Path.of(System.getProperty("user.dir")), gameDir);
        LauncherContext ctx = LauncherContext.create(paths);
        // Локальный скин из PNG: из него строится и превью, и голова в меню.
        ctx.accountService.applyLocalSkin(createDemoSkinSource(gameDir));

        double width = Double.parseDouble(System.getProperty("qa.width", "1662"));
        double height = Double.parseDouble(System.getProperty("qa.height", "946"));
        root = new LauncherRoot(stage, ctx);
        Scene scene = new Scene(root, width, height, Color.TRANSPARENT);
        scene.getStylesheets().add(LauncherRoot.class.getResource("/assets/ui/launcher.css").toExternalForm());
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("StoneAwakening QA");
        stage.setScene(scene);
        stage.show();
        root.init();
        // Сразу показываем авторизованный экран без фоновой проверки сети.
        call("applyAuthenticated", new Class<?>[]{Account.class, boolean.class}, demoAccount(), false);

        buildSteps();
        scheduleNext(1100);
    }

    private static Account demoAccount() {
        return new Account("Alex", "36532b5e-c442-3dbb-a24c-c7e55d0f979a", "demo-token",
                "online", "", "", "Alex", false);
    }

    private void buildSteps() {
        steps.add(() -> snap("01_home_online_alex"));
        steps.add(() -> {
            call("showView", new Class<?>[]{enumClass("View")}, enumValue("View", "MODS"));
            snapLater("02_mods_server");
        });
        steps.add(() -> {
            try {
                Object modsView = field(root, "modsView");
                Field filter = modsView.getClass().getDeclaredField("filter");
                filter.setAccessible(true);
                Class<?> filterType = filter.getType();
                filter.set(modsView, filterType.getEnumConstants()[1]);
                Method rebuild = modsView.getClass().getDeclaredMethod("rebuildList");
                rebuild.setAccessible(true);
                rebuild.invoke(modsView);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
            snapLater("03_mods_personal");
        });
        steps.add(() -> {
            call("showView", new Class<?>[]{enumClass("View")}, enumValue("View", "SETTINGS"));
            snapLater("04_settings");
        });
        steps.add(() -> {
            call("showView", new Class<?>[]{enumClass("View")}, enumValue("View", "SKINS"));
            snapLater("05_skins");
        });
        steps.add(() -> {
            call("showView", new Class<?>[]{enumClass("View")}, enumValue("View", "HOME"));
            snapLater("06_home_again");
        });
        steps.add(() -> {
            call("toggleAccountPopup");
            snapLater("07_account_popup");
        });
        steps.add(() -> {
            call("toggleAccountPopup");
            ModalLayer modal = (ModalLayer) field(root, "modalLayer");
            List<String> lines = new ArrayList<>();
            for (int i = 1; i <= 28; i++) {
                lines.add("[Render thread/INFO] [neoforge/]: Кадр " + i + " — загрузка чанков " + (i * 7) + "%");
            }
            lines.add("java.lang.RuntimeException: Example crash for QA screenshot");
            lines.add("\tat net.minecraft.client.Minecraft.run(Minecraft.java:1024)");
            modal.showCrashReport("Игра завершилась с ошибкой",
                    "Процесс Minecraft завершился с кодом 1. Ниже — последние 100 строк вывода игры:", lines);
            snapLater("08_crash_monitor");
        });
        steps.add(() -> {
            ModalLayer modal = (ModalLayer) field(root, "modalLayer");
            modal.hide();
            modal.showUpdateAvailable("1.0.0", "1.1.0", () -> { }, null);
            snapLater("09_update_modal");
        });
        steps.add(() -> {
            ModalLayer modal = (ModalLayer) field(root, "modalLayer");
            modal.hide();
            call("forceLogout", new Class<?>[]{String.class}, (Object) null);
            snapLater("10_login_screen");
        });
        steps.add(() -> {
            Object homeObj = field(root, "homeView");
            if (homeObj instanceof HomeView hv) {
                hv.loginPanel().setCredentialsForQa("Alex", "MySecret_2026", false);
            }
            snapLater("11_login_filled_masked");
        });
        steps.add(() -> {
            Object homeObj = field(root, "homeView");
            if (homeObj instanceof HomeView hv) {
                hv.loginPanel().togglePasswordForQa();
            }
            snapLater("12_login_password_visible");
        });
        steps.add(() -> {
            Object homeObj = field(root, "homeView");
            if (homeObj instanceof HomeView hv) {
                hv.loginPanel().setCredentialsForQa("Alex", "MySecret_2026", false);
                hv.loginPanel().togglePasswordForQa();
                hv.loginPanel().showError("Неверный пароль. Попробуйте ещё раз.");
            }
            snapLater("13_login_error");
        });
        steps.add(() -> {
            // Главный экран после установки Minecraft 1.21.1 + NeoForge: кнопка «Играть».
            ModalLayer modal = (ModalLayer) field(root, "modalLayer");
            modal.hide();
            call("applyAuthenticated", new Class<?>[]{Account.class, boolean.class}, demoAccount(), false);
            Object homeObj = field(root, "homeView");
            if (homeObj instanceof HomeView hv) {
                hv.loginPanel().clearMessage();
                hv.playButton().setIdleMode(PlayButton.IdleMode.PLAY);
            }
            snapLater("14_home_installed");
        });
    }

    private void snapLater(String name) {
        // Пауза больше самой длинной анимации перехода (fade + slide ≈ 390 мс).
        PauseTransition p = new PauseTransition(Duration.millis(470));
        p.setOnFinished(e -> snap(name));
        p.play();
    }

    private void scheduleNext(long delayMs) {
        if (stepIndex >= steps.size()) {
            PauseTransition done = new PauseTransition(Duration.millis(500));
            done.setOnFinished(e -> {
                System.out.println("QA screenshots saved to " + outDir);
                Platform.exit();
            });
            done.play();
            return;
        }
        PauseTransition p = new PauseTransition(Duration.millis(delayMs));
        p.setOnFinished(e -> {
            try {
                steps.get(stepIndex++).run();
            } catch (Exception ex) {
                ex.printStackTrace();
            }
            scheduleNext(700);
        });
        p.play();
    }

    private void snap(String name) {
        try {
            Snapshotter.savePng(root, outDir.resolve(name + ".png"));
            System.out.println("saved " + name);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // ------------------------------------------------------------------
    // Рефлексия к приватным методам LauncherRoot (только для QA-прогона)
    // ------------------------------------------------------------------

    private static Class<?> enumClass(String simpleName) {
        try {
            return Class.forName("com.stoneawakening.launcher.ui.LauncherRoot$" + simpleName);
        } catch (ClassNotFoundException e) {
            throw new RuntimeException(e);
        }
    }

    private static Object enumValue(String simpleName, String constant) {
        Class<?> type = enumClass(simpleName);
        for (Object value : type.getEnumConstants()) {
            if (value.toString().equals(constant)) {
                return value;
            }
        }
        throw new IllegalArgumentException(constant);
    }

    private Object call(String method, Class<?>[] types, Object... args) {
        try {
            Method m = LauncherRoot.class.getDeclaredMethod(method, types);
            m.setAccessible(true);
            return m.invoke(root, args);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    private Object call(String method) {
        return call(method, new Class<?>[0]);
    }

    private static Object field(Object target, String name) {
        try {
            Field f = target.getClass().getDeclaredField(name);
            f.setAccessible(true);
            return f.get(target);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    // ------------------------------------------------------------------
    // Демонстрационные данные: сессия Алекса и набор модов
    // ------------------------------------------------------------------

    private static void seedGameDir(Path gameDir) throws IOException {
        Files.createDirectories(gameDir.resolve("mods"));
        writeString(gameDir.resolve("server_files_cache.json"), """
                {
                  "files": [
                    { "path": "mods/jei-1.21.1-19.21.0.247.jar" },
                    { "path": "mods/create-1.21.1-6.0.0.jar" }
                  ]
                }
                """);

        Path mods = gameDir.resolve("mods");
        jar(mods.resolve("jei-1.21.1-19.21.0.247.jar"),
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "META-INF/neoforge.mods.toml", """
                        modLoader="javafml"
                        loaderVersion="[4,)"
                        license="MIT"
                        [[mods]]
                        modId="jei"
                        version="19.21.0.247"
                        displayName="Just Enough Items"
                        description="Просмотр рецептов и предметов прямо в игре."
                        """);
        jar(mods.resolve("create-1.21.1-6.0.0.jar.disabled"),
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "META-INF/neoforge.mods.toml", """
                        modLoader="javafml"
                        loaderVersion="[4,)"
                        license="MIT"
                        [[mods]]
                        modId="create"
                        version="6.0.0"
                        displayName="Create"
                        description="Технические механизмы, поезда и автоматизация."
                        """);
        jar(mods.resolve("appleskin-neoforge-3.0.5+mc1.21.jar"),
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "META-INF/neoforge.mods.toml", """
                        modLoader="javafml"
                        loaderVersion="[4,)"
                        license="LGPL-3.0"
                        [[mods]]
                        modId="appleskin"
                        version="3.0.5+mc1.21"
                        displayName="AppleSkin"
                        description="Показывает сытость, насыщение и восстановление здоровья от еды."
                        """);
        jar(mods.resolve("jade-1.21.1-neoforge-15.8.2.jar"),
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "META-INF/neoforge.mods.toml", """
                        modLoader="javafml"
                        loaderVersion="[4,)"
                        license="CC-BY-NC-SA-4.0"
                        [[mods]]
                        modId="jade"
                        version="15.8.2"
                        displayName="Jade"
                        description="Подсказка о блоке или сущности под прицелом."
                        """);
        jar(mods.resolve("voicechat-neoforge-1.21.1-2.5.26.jar"),
                "fabric.mod.json", """
                        {
                          "schemaVersion": 1,
                          "id": "voicechat",
                          "version": "2.5.26",
                          "name": "Simple Voice Chat",
                          "description": "Голосовой чат с игроками поблизости."
                        }
                        """);
        jar(mods.resolve("litematica-0.19.0.jar"),
                "META-INF/MANIFEST.MF", "Manifest-Version: 1.0\r\n\r\n",
                "assets/litematica/README.txt", "no metadata here");
    }

    /** Рисует демонстрационный скин 64×64 (зелёная туника, волосы, глаза) и сохраняет исходный PNG. */
    private static Path createDemoSkinSource(Path dir) throws IOException {
        BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        int skinTone = 0xFFE7B88C;
        int hair = 0xFF3E5A2F;
        int hairDark = 0xFF2C4121;
        int tunic = 0xFF4D8A3A;
        int tunicDark = 0xFF3B6E2C;
        int pants = 0xFF34435E;
        int boots = 0xFF5A4634;
        fill(skin, 8, 8, 8, 8, skinTone);
        // Глаза: белок и зелёная радужка.
        skin.setRGB(8 + 1, 8 + 4, 0xFFF7F7F2);
        skin.setRGB(8 + 2, 8 + 4, 0xFF2E7D4F);
        skin.setRGB(8 + 5, 8 + 4, 0xFF2E7D4F);
        skin.setRGB(8 + 6, 8 + 4, 0xFFF7F7F2);
        skin.setRGB(8 + 3, 8 + 6, 0xFFB9825D);
        skin.setRGB(8 + 4, 8 + 6, 0xFFB9825D);
        // Верхний слой: волосы (шляпа).
        fill(skin, 40, 8, 8, 2, hair);
        fill(skin, 40, 10, 1, 2, hairDark);
        fill(skin, 47, 10, 1, 2, hairDark);
        fill(skin, 41, 10, 1, 1, hairDark);
        fill(skin, 46, 10, 1, 1, hairDark);
        // Туловище и одежда.
        fill(skin, 20, 20, 8, 12, tunic);
        fill(skin, 20, 20, 8, 1, tunicDark);
        fill(skin, 20, 27, 8, 1, boots);
        fill(skin, 20, 28, 8, 1, tunicDark);
        // Рукава и руки.
        for (int[] arm : new int[][]{{44, 20}, {36, 52}}) {
            fill(skin, arm[0], arm[1], 4, 4, tunic);
            fill(skin, arm[0], arm[1] + 4, 4, 8, skinTone);
        }
        // Штаны и ботинки.
        for (int[] leg : new int[][]{{4, 20}, {20, 52}}) {
            fill(skin, leg[0], leg[1], 4, 8, pants);
            fill(skin, leg[0], leg[1] + 8, 4, 4, boots);
        }
        Path source = dir.resolve("demo-skin.png");
        ImageIO.write(skin, "png", source.toFile());
        return source;
    }

    private static void fill(BufferedImage image, int x, int y, int w, int h, int argb) {
        for (int py = y; py < y + h; py++) {
            for (int px = x; px < x + w; px++) {
                image.setRGB(px, py, argb);
            }
        }
    }

    private static void writeString(Path file, String content) throws IOException {
        Files.writeString(file, content, StandardCharsets.UTF_8);
    }

    private static void jar(Path file, String... entries) throws IOException {
        Files.createDirectories(file.toAbsolutePath().getParent());
        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(file))) {
            for (int i = 0; i + 1 < entries.length; i += 2) {
                jos.putNextEntry(new JarEntry(entries[i]));
                jos.write(entries[i + 1].getBytes(StandardCharsets.UTF_8));
                jos.closeEntry();
            }
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
