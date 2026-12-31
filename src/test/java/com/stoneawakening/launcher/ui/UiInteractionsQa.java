package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.LauncherPaths;
import com.stoneawakening.launcher.model.ModInfo;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import javafx.animation.PauseTransition;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.event.Event;
import javafx.scene.Scene;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import javafx.util.Duration;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Ручной QA-прогон интерактивности формы входа: фильтр никнейма, валидация, «глазик»
 * пароля, ошибка сервера, успешный онлайн-вход через локальный mock API, кнопка регистрации,
 * локальный PNG-скин с головой в меню и выход. Не является JUnit-тестом.
 */
public final class UiInteractionsQa extends Application {

    private record Step(long delayMs, Runnable action) {
    }

    private final List<Step> steps = new ArrayList<>();
    private int stepIndex;

    private Path gameDir;
    private LauncherContext ctx;
    private HttpServer apiServer;
    private LauncherRoot root;
    private HomeView home;
    private LoginPanel loginPanel;
    private TextField loginField;
    private PasswordInput passwordInput;
    private TextField maskedField;
    private TextField visibleField;
    private Label messageLabel;
    private Button loginButton;
    private Button registerButton;

    private int passed;
    private int failed;

    @Override
    public void start(Stage stage) throws Exception {
        gameDir = Files.createTempDirectory("stoneawakening-qa-interactions-");
        startMockApi();
        System.setProperty(AppConfig.PROP_GAME_DIR, gameDir.toString());
        System.setProperty(AppConfig.PROP_MANIFEST_URL, "http://127.0.0.1:9/manifest.json");
        System.setProperty(AppConfig.PROP_WORKER_URL, "http://127.0.0.1:" + apiServer.getAddress().getPort());

        Theme.loadFonts();
        LauncherPaths paths = LauncherPaths.of(Path.of(System.getProperty("user.dir")), gameDir);
        ctx = LauncherContext.create(paths);

        root = new LauncherRoot(stage, ctx);
        Scene scene = new Scene(root, 1280, 728, Color.TRANSPARENT);
        scene.getStylesheets().add(LauncherRoot.class.getResource("/assets/ui/launcher.css").toExternalForm());
        stage.initStyle(StageStyle.TRANSPARENT);
        stage.setTitle("StoneAwakening QA — interactions");
        stage.setScene(scene);
        stage.show();
        root.init();

        home = (HomeView) field(root, "homeView");
        loginPanel = home.loginPanel();
        loginField = (TextField) field(loginPanel, "loginField");
        passwordInput = (PasswordInput) field(loginPanel, "passwordInput");
        maskedField = (TextField) field(passwordInput, "maskedField");
        visibleField = (TextField) field(passwordInput, "visibleField");
        messageLabel = (Label) field(loginPanel, "messageLabel");
        loginButton = (Button) field(loginPanel, "loginButton");
        registerButton = (Button) field(loginPanel, "registerButton");

        buildSteps();
        scheduleNext(900);
    }

    /** Локальный mock Stone Awakening Accounts API для QA-входа без настоящей сети. */
    private void startMockApi() throws IOException {
        apiServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        apiServer.createContext("/api/login", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String password = "";
            try {
                var json = com.google.gson.JsonParser.parseString(body).getAsJsonObject();
                password = json.has("password") ? json.get("password").getAsString() : "";
            } catch (RuntimeException ignored) {
                // некорректный JSON — как неверный пароль
            }
            if ("secret".equals(password)) {
                respond(exchange, 200, "{\"token\":\"qa-token\",\"user\":{\"username\":\"Alex\","
                        + "\"createdAt\":\"2026-12-28T10:00:00.000Z\",\"favorites\":[],\"savedNews\":[],\"downloads\":[]}}");
            } else {
                respond(exchange, 401, "{\"error\":\"WRONG_PASSWORD\",\"message\":\"Неверный пароль. Попробуйте ещё раз.\"}");
            }
        });
        apiServer.createContext("/api/me", exchange -> {
            String auth = exchange.getRequestHeaders().getFirst("Authorization");
            if ("Bearer qa-token".equals(auth)) {
                respond(exchange, 200, "{\"user\":{\"username\":\"Alex\"}}");
            } else {
                respond(exchange, 401, "{\"error\":\"UNAUTHORIZED\",\"message\":\"Сессия истекла. Войдите снова.\"}");
            }
        });
        apiServer.createContext("/api/logout", exchange -> respond(exchange, 200, "{\"ok\":true}"));
        apiServer.start();
    }

    private static void respond(HttpExchange exchange, int status, String json) throws IOException {
        byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private void buildSteps() {
        step(400, () -> {
            check("старт в режиме входа", !home.isAuthenticated() && loginPanel.isVisible());
            // Оформление: шрифт Russo One без смены цветов, кремовая рамка вокруг фона, сообщества в сайдбаре.
            check("шрифт интерфейса — Russo One",
                    "Russo One".equals(Theme.FONT_FAMILY)
                            && Theme.font(Theme.Weight.BOLD, 16).getFamily().toLowerCase().contains("russo"));
            Rectangle windowFrame = (Rectangle) field(root, "windowFrame");
            Rectangle bgClip = (Rectangle) field(root, "bgClip");
            Pane bgLayer = (Pane) field(root, "bgLayer");
            double scale = Math.min(root.getWidth() / AppConfig.DESIGN_WIDTH,
                    root.getHeight() / AppConfig.DESIGN_HEIGHT);
            double cover = Math.max(root.getWidth() / AppConfig.DESIGN_WIDTH,
                    root.getHeight() / AppConfig.DESIGN_HEIGHT);
            double expectedInset = 12.0 * scale;
            double leftInset = bgLayer.getLayoutX() + bgClip.getX() * cover;
            double rightInset = root.getWidth()
                    - (bgLayer.getLayoutX() + (bgClip.getX() + bgClip.getWidth()) * cover);
            double topInset = bgLayer.getLayoutY() + bgClip.getY() * cover;
            double bottomInset = root.getHeight()
                    - (bgLayer.getLayoutY() + (bgClip.getY() + bgClip.getHeight()) * cover);
            check("фон вписан с отступом 12 ед. от края (кремовая рамка)",
                    Math.abs(leftInset - expectedInset) < 0.05 && Math.abs(rightInset - expectedInset) < 0.05
                            && Math.abs(topInset - expectedInset) < 0.05 && Math.abs(bottomInset - expectedInset) < 0.05
                            && Theme.CREAM.equals(windowFrame.getFill())
                            && Math.abs(windowFrame.getWidth() - root.getWidth()) < 0.01
                            && Math.abs(windowFrame.getHeight() - root.getHeight()) < 0.01);
            Sidebar sidebar = (Sidebar) field(root, "sidebar");
            Node discord = sidebar.lookup("#sidebar-discord");
            Node telegram = sidebar.lookup("#sidebar-telegram");
            Node settingsBtn = sidebar.lookup("#sidebar-settings");
            check("кнопки Discord и Telegram в сайдбаре над настройками",
                    discord != null && telegram != null && settingsBtn != null
                            && discord.getLayoutY() + 62 <= settingsBtn.getLayoutY() + 0.01
                            && telegram.getLayoutY() + 62 <= discord.getLayoutY() + 0.01
                            && Math.abs(discord.getLayoutX() - telegram.getLayoutX()) < 0.01
                            && Math.abs((discord.getLayoutX() + 31)
                                    - (settingsBtn.getLayoutX() + 37)) < 0.01);
            check("ссылки сообществ: Discord и Telegram",
                    "https://discord.gg/puMBnfTTk8".equals(AppConfig.DISCORD_URL)
                            && "https://t.me/qpyrock".equals(AppConfig.TELEGRAM_URL));
            loginField.clear();
            loginField.replaceSelection("ИванPlayer2026");
            check("кириллица отфильтрована: '" + loginField.getText() + "'",
                    "Player2026".equals(loginField.getText()));
        });
        step(120, () -> {
            loginField.clear();
            loginField.replaceSelection(" Player_2026! @#");
            check("пробелы и символы отфильтрованы: '" + loginField.getText() + "'",
                    "Player_2026".equals(loginField.getText()));
        });
        step(120, () -> {
            loginField.clear();
            loginField.replaceSelection("abcdefghijklmnopqrstuvwxyz");
            check("длина ограничена 16: '" + loginField.getText() + "'",
                    "abcdefghijklmnop".equals(loginField.getText()));
        });
        step(120, () -> {
            loginField.clear();
            passwordInput.clear();
            loginButton.fire();
            check("пустой ник: " + messageLabel.getText(),
                    "Введите никнейм.".equals(messageLabel.getText()));
        });
        step(120, () -> {
            loginField.replaceSelection("Al");
            loginButton.fire();
            check("короткий ник отклонён: " + messageLabel.getText(),
                    messageLabel.getText().startsWith("Никнейм:"));
        });
        step(120, () -> {
            loginField.clear();
            loginField.replaceSelection("Alex");
            passwordInput.clear();
            loginButton.fire();
            check("пустой пароль: " + messageLabel.getText(),
                    "Введите пароль.".equals(messageLabel.getText()));
        });
        step(120, () -> {
            passwordInput.setText("Secret_123");
            Label prompt = (Label) field(passwordInput, "promptLabel");
            check("пароль скрыт: видим PasswordField с точками",
                    maskedField.isVisible() && !visibleField.isVisible());
            check("текст синхронизирован между полями",
                    "Secret_123".equals(maskedField.getText()) && "Secret_123".equals(visibleField.getText()));
            check("подсказка скрыта при вводе", !prompt.isVisible());
        });
        step(120, () -> {
            fireEyeClick();
            check("клик по «глазику» показывает пароль",
                    passwordInput.isShowingPassword() && visibleField.isVisible() && !maskedField.isVisible());
            check("видимый текст пароля совпадает", "Secret_123".equals(visibleField.getText()));
        });
        step(260, () -> {
            visibleField.setText("NewPass_99");
            check("ввод в видимом поле синхронизируется",
                    "NewPass_99".equals(maskedField.getText()) && "NewPass_99".equals(passwordInput.getText()));
        });
        step(120, () -> {
            fireEyeClick();
            check("повторный клик снова скрывает пароль",
                    !passwordInput.isShowingPassword() && maskedField.isVisible() && !visibleField.isVisible());
            check("скрытый режим сохраняет текст", "NewPass_99".equals(maskedField.getText()));
        });
        step(120, () -> {
            passwordInput.clear();
            Label prompt = (Label) field(passwordInput, "promptLabel");
            check("подсказка возвращается при пустом поле", prompt.isVisible());
        });
        step(120, () -> {
            check("кнопка «Оффлайн-режим» удалена", !hasField(LoginPanel.class, "offlineButton"));
            check("кнопка регистрации на месте: '" + registerButton.getText() + "'",
                    registerButton.isVisible() && !registerButton.isDisabled()
                            && "Зарегистрироваться на сайте".equals(registerButton.getText()));
            check("ссылка регистрации ведёт на сайт Stone Awakening",
                    "https://honkytonko.github.io/stone-awakening/".equals(AppConfig.REGISTER_URL));
        });
        step(120, () -> {
            loginField.clear();
            loginField.replaceSelection("Alex");
            passwordInput.setText("WrongPass1");
            loginButton.fire();
            check("кнопка входа блокируется на время запроса", loginPanel.isBusy());
        });
        step(1200, () -> {
            check("ошибка сервера показана в форме: " + messageLabel.getText(),
                    !loginPanel.isBusy()
                            && "Неверный пароль. Попробуйте ещё раз.".equals(messageLabel.getText()));
            check("после ошибки пользователь не авторизован",
                    !home.isAuthenticated() && root.currentAccount() == null);
        });
        step(200, () -> {
            passwordInput.setText("secret");
            loginButton.fire();
        });
        step(1200, () -> {
            check("онлайн-вход выполнен (сообщение формы: '" + messageLabel.getText() + "')",
                    home.isAuthenticated() && root.currentAccount() != null && !root.currentAccount().offline());
            check("ник в аккаунте — Alex",
                    root.currentAccount() != null && "Alex".equals(root.currentAccount().username()));
            check("карточка сборки и кнопка запуска показаны",
                    home.versionCard().isVisible() && home.playButton().isVisible());
            check("форма входа скрыта", !loginPanel.isVisible());
            check("session.json сохранён", fileContains(gameDir.resolve("session.json"), "qa-token"));
            check("карточка сборки: крупно «NeoForge», мелко «1.21.1»",
                    "NeoForge".equals(AppConfig.DISPLAY_VERSION_TITLE)
                            && "1.21.1".equals(AppConfig.DISPLAY_VERSION_SUBTITLE));
            check("без установленной версии кнопка показывает «Установить»: '" + home.playButton().idleText() + "'",
                    home.playButton().idleMode() == PlayButton.IdleMode.INSTALL
                            && "Установить".equals(home.playButton().idleText()));
            home.playButton().setIdleMode(PlayButton.IdleMode.PLAY);
            check("с установленной версией кнопка показывает «Играть»: '" + home.playButton().idleText() + "'",
                    home.playButton().idleMode() == PlayButton.IdleMode.PLAY
                            && "Играть".equals(home.playButton().idleText()));
            home.playButton().setIdleMode(PlayButton.IdleMode.INSTALL);
            check("режим кнопки переключается обратно на «Установить»",
                    home.playButton().idleMode() == PlayButton.IdleMode.INSTALL
                            && "Установить".equals(home.playButton().idleText()));

            // Карточка сборки: цвет при наведении не меняется, клик по стрелке открывает настройки.
            VersionCard versionCard = home.versionCard();
            check("карточка сборки не меняет цвет при наведении (без hover-подсветки)",
                    !hasField(VersionCard.class, "hoverTint") && !hasField(VersionCard.class, "FILL_HOVER"));
            Node chevron = versionCard.lookup("#version-card-chevron");
            SettingsView settingsView = (SettingsView) field(root, "settingsView");
            Sidebar sidebar = (Sidebar) field(root, "sidebar");
            check("у карточки сборки есть кликабельная стрелка", chevron != null && versionCard.getOnMouseClicked() != null);
            Event.fireEvent(chevron, new MouseEvent(MouseEvent.MOUSE_CLICKED, 10, 7, 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
            check("клик по стрелке карточки сборки открывает настройки",
                    settingsView.isVisible() && !home.isVisible());
            ToggleSwitch hideToggle = (ToggleSwitch) field(settingsView, "hideLauncherToggle");
            check("в настройках есть переключатель «Скрывать лаунчер в игре», включён по умолчанию",
                    hideToggle != null && hideToggle.isSelected() && ctx.settings().isHideLauncherInGame());
            Event.fireEvent(hideToggle, new MouseEvent(MouseEvent.MOUSE_CLICKED, 24, 14, 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
            check("выключение «Скрывать лаунчер в игре» сохраняется в launcher_config.json",
                    !hideToggle.isSelected() && !ctx.settings().isHideLauncherInGame()
                            && fileContains(gameDir.resolve("launcher_config.json"), "\"hideLauncherInGame\": false"));
            Event.fireEvent(hideToggle, new MouseEvent(MouseEvent.MOUSE_CLICKED, 24, 14, 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
            check("повторное включение «Скрывать лаунчер в игре» сохраняется",
                    hideToggle.isSelected() && ctx.settings().isHideLauncherInGame()
                            && fileContains(gameDir.resolve("launcher_config.json"), "\"hideLauncherInGame\": true"));
            Node homeBtn = sidebar.lookup("#sidebar-home");
            Event.fireEvent(homeBtn, new MouseEvent(MouseEvent.MOUSE_CLICKED, 10, 10, 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
            check("возврат на главную кнопкой сайдбара", home.isVisible() && !settingsView.isVisible());

            // Локальный скин из PNG: вкладка «Скины» — одна drag&drop-зона, файл применяется сразу.
            BufferedImage skin = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
            for (int y = 8; y < 16; y++) {
                for (int x = 8; x < 16; x++) {
                    skin.setRGB(x, y, 0xFFFF6600);
                }
            }
            try {
                Path source = gameDir.resolve("qa-skin.png");
                ImageIO.write(skin, "png", source.toFile());
                SkinsView skinsView = (SkinsView) field(root, "skinsView");
                Pane dropZone = (Pane) field(skinsView, "dropZone");
                check("вкладка «Скины» упрощена до drag&drop-зоны (без старых полей и кнопок)",
                        !hasField(SkinsView.class, "chooseButton") && !hasField(SkinsView.class, "openCacheButton")
                                && !hasField(SkinsView.class, "logoutButton") && !hasField(SkinsView.class, "uuidValue")
                                && !hasField(SkinsView.class, "cachePathValue") && dropZone != null);
                check("зона скина принимает PNG перетаскиванием и кликом",
                        dropZone.getOnDragOver() != null && dropZone.getOnDragDropped() != null
                                && dropZone.getOnDragEntered() != null && dropZone.getOnDragExited() != null
                                && dropZone.getOnMouseClicked() != null && "skins-drop-zone".equals(dropZone.getId()));
                Path notPng = gameDir.resolve("notes.txt");
                Files.writeString(notPng, "not a skin");
                check("фильтр drag&drop: .png принимается, .txt — нет",
                        SkinsView.isSkinFile(source.toFile()) && !SkinsView.isSkinFile(notPng.toFile()));

                skinsView.applySkinFile(source);
                check("скин применён через вкладку «Скины» и сохранён в cache/skin.png",
                        ctx.accountService.hasCachedSkin()
                                && Files.isRegularFile(gameDir.resolve("cache/skin.png")));
                BufferedImage head = ImageIO.read(gameDir.resolve("cache/head.png").toFile());
                check("голова построена из лица скина",
                        head != null && head.getWidth() == 128 && head.getHeight() == 128
                                && head.getRGB(64, 64) == 0xFFFF6600);
                AccountHeader header = (AccountHeader) field(root, "accountHeader");
                Pane avatarLayer = (Pane) field(header, "avatarLayer");
                check("в меню показана голова из скина (кастомный аватар)",
                        avatarLayer.getChildren().size() == 4);
                StackPane previewBox = (StackPane) field(skinsView, "previewBox");
                Label previewCaption = (Label) field(skinsView, "previewCaption");
                Label toast = (Label) field(root, "toastLabel");
                check("превью скина на вкладке «Скины» обновилось",
                        !previewBox.getChildren().isEmpty() && "Скин из skin.png".equals(previewCaption.getText()));
                check("тост подтверждает применение скина: '" + toast.getText() + "'",
                        "Скин применён: qa-skin.png".equals(toast.getText()));

                // Неподходящий PNG: ошибка показывается тостом, прошлый скин остаётся.
                Path broken = gameDir.resolve("broken.png");
                Files.writeString(broken, "not a png");
                skinsView.applySkinFile(broken);
                check("неподходящий PNG отклонён с понятной ошибкой в тосте",
                        toast.getText() != null && toast.getText().startsWith("Не удалось применить скин:")
                                && ctx.accountService.hasCachedSkin());
            } catch (Exception e) {
                check("применение локального скина без исключений: " + e, false);
            }
        });
        step(300, () -> {
            // Личные моды: вкладка «Моды» принимает .jar перетаскиванием.
            Sidebar sidebar = (Sidebar) field(root, "sidebar");
            Node modsBtn = sidebar.lookup("#sidebar-mods");
            Event.fireEvent(modsBtn, new MouseEvent(MouseEvent.MOUSE_CLICKED, 10, 10, 0, 0,
                    MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
        });
        step(450, () -> {
            ModsView modsView = (ModsView) field(root, "modsView");
            Sidebar sidebar = (Sidebar) field(root, "sidebar");
            check("вкладка «Моды» открыта кнопкой сайдбара", modsView.isVisible() && !home.isVisible());
            try {
                Path downloads = Files.createDirectories(gameDir.resolve("downloads"));
                Path jar = downloads.resolve("qa-personal-mod.jar");
                try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(jar))) {
                    zip.putNextEntry(new ZipEntry("fabric.mod.json"));
                    zip.write(("{\"schemaVersion\":1,\"id\":\"qamod\",\"version\":\"1.0.0\","
                            + "\"name\":\"QA Personal Mod\"}").getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
                Path txt = downloads.resolve("notes.txt");
                Files.writeString(txt, "not a jar");
                Path brokenJar = downloads.resolve("broken.jar");
                Files.writeString(brokenJar, "broken");
                check("фильтр модов: .jar принимается, .txt — нет",
                        ModsView.isJarFile(jar.toFile()) && !ModsView.isJarFile(txt.toFile()));
                Pane overlay = (Pane) field(modsView, "dropOverlay");
                check("у вкладки «Моды» есть скрытая подсветка зоны перетаскивания .jar",
                        overlay != null && "mods-drop-overlay".equals(overlay.getId()) && !overlay.isVisible());
                modsView.setDropHighlight(true);
                check("подсветка зоны модов включается при перетаскивании",
                        overlay.isVisible() && modsView.isDropHighlighted());
                modsView.setDropHighlight(false);
                check("подсветка зоны модов выключается", !overlay.isVisible() && !modsView.isDropHighlighted());

                root.handlePersonalModDrop(List.of(jar.toFile(), txt.toFile()));
                ModInfo personal = ctx.modService.scanMods().stream()
                        .filter(m -> m.baseName().equals("qa-personal-mod.jar")).findFirst().orElse(null);
                Label toast = (Label) field(root, "toastLabel");
                check("перетащенный .jar добавлен в mods/ как личный мод",
                        personal != null && personal.enabled() && !personal.serverManaged()
                                && Files.isRegularFile(gameDir.resolve("mods/qa-personal-mod.jar")));
                check("итог импорта показан в тосте: '" + toast.getText() + "'",
                        toast.getText() != null && toast.getText().contains("добавлено 1")
                                && toast.getText().contains("пропущено не-JAR 1"));

                root.handlePersonalModDrop(List.of(brokenJar.toFile()));
                ModalLayer modal = (ModalLayer) field(root, "modalLayer");
                check("повреждённый .jar отклонён с окном ошибки",
                        modal.isShowing() && ctx.modService.scanMods().stream()
                                .noneMatch(m -> m.baseName().equals("broken.jar")));
                modal.hide();

                Node homeBtn = sidebar.lookup("#sidebar-home");
                Event.fireEvent(homeBtn, new MouseEvent(MouseEvent.MOUSE_CLICKED, 10, 10, 0, 0,
                        MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
            } catch (Exception e) {
                check("импорт личных модов без исключений: " + e, false);
            }
        });
        step(400, () -> root.handleLogout());
        step(700, () -> {
            check("выход возвращает форму входа",
                    !home.isAuthenticated() && loginPanel.isVisible() && root.currentAccount() == null);
            check("ник подставлен после выхода: '" + loginField.getText() + "'",
                    "Alex".equals(loginField.getText()));
            check("сообщение формы очищено",
                    messageLabel.getText() == null || messageLabel.getText().isEmpty());
            check("session.json удалён", !Files.isRegularFile(gameDir.resolve("session.json")));
            check("локальный скин сохраняется после выхода",
                    Files.isRegularFile(gameDir.resolve("cache/skin.png")));
        });
    }

    private static boolean fileContains(Path file, String text) {
        try {
            return Files.isRegularFile(file) && Files.readString(file).contains(text);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean hasField(Class<?> type, String name) {
        try {
            type.getDeclaredField(name);
            return true;
        } catch (NoSuchFieldException e) {
            return false;
        }
    }

    private void fireEyeClick() {
        StackPane eyeButton = (StackPane) field(passwordInput, "eyeButton");
        Event.fireEvent(eyeButton, new MouseEvent(MouseEvent.MOUSE_CLICKED, 22, 23, 0, 0,
                MouseButton.PRIMARY, 1, false, false, false, false, true, false, false, true, false, false, null));
    }

    private void step(long delayMs, Runnable action) {
        steps.add(new Step(delayMs, action));
    }

    private void scheduleNext(long initialDelay) {
        if (stepIndex >= steps.size()) {
            System.out.println("QA interactions finished: " + passed + " passed, " + failed + " failed");
            PauseTransition done = new PauseTransition(Duration.millis(250));
            done.setOnFinished(e -> {
                stopMockApi();
                Platform.exit();
                if (failed > 0) {
                    System.exit(1);
                }
            });
            done.play();
            return;
        }
        Step step = steps.get(stepIndex);
        long delay = initialDelay >= 0 ? initialDelay : step.delayMs();
        PauseTransition p = new PauseTransition(Duration.millis(delay));
        p.setOnFinished(e -> {
            stepIndex++;
            try {
                step.action().run();
            } catch (Throwable t) {
                failed++;
                System.out.println("FAIL: исключение в шаге — " + t);
                t.printStackTrace(System.out);
            }
            scheduleNext(-1);
        });
        p.play();
    }

    private void stopMockApi() {
        if (apiServer != null) {
            apiServer.stop(0);
            apiServer = null;
        }
    }

    @Override
    public void stop() {
        stopMockApi();
    }

    private void check(String name, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("PASS: " + name);
        } else {
            failed++;
            System.out.println("FAIL: " + name);
        }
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

    public static void main(String[] args) {
        launch(args);
    }
}
