package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.model.LauncherSettings;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.lang.management.ManagementFactory;

/**
 * Экран настроек: RAM, автоподключение к серверу и папка игры.
 * Контент собран в левой кремовой колонке (543 px, как карточка сборки на главном экране),
 * чтобы иллюстрация острова справа оставалась открытой.
 */
public final class SettingsView extends Pane {

    private static final double COL_X = 164;
    private static final double COL_W = 543;
    private static final double PAD = 30;
    private static final double INNER_W = COL_W - 2 * PAD;

    private final LauncherRoot root;
    private final LauncherContext ctx;
    private final Slider ramSlider;
    private final Label ramGbLabel;
    private final Label ramMbLabel;
    private final Label ramMinLabel;
    private final Label ramMaxLabel;
    private final ToggleSwitch autoConnectToggle;
    private final TextField serverField;
    private final Label serverHint;
    private final Label pathValue;
    private final PauseTransition saveDebounce = new PauseTransition(Duration.millis(280));
    private boolean updating;
    private int maxRamMb;

    public SettingsView(LauncherRoot root, LauncherContext ctx) {
        this.root = root;
        this.ctx = ctx;
        setPrefSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMinSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMaxSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setPickOnBounds(false);

        var title = Ui.fittedUniform("Настройки", Theme.Weight.EXTRABOLD, 68, 168, 138, 430, 58,
                Theme.DARK_GREEN);
        var subtitle = Ui.label("Память, автоподключение и папки игры", Theme.Weight.REGULAR, 18, Theme.MUTED);
        subtitle.relocate(170, 208);

        LauncherSettings settings = ctx.settings();
        maxRamMb = Math.max(computeMaxRamMb(), roundRam(settings.getRamMb()));

        // ---------------- Карточка 1: оперативная память ----------------
        Card ramCard = new Card(COL_X, 254, COL_W, 190);
        Label ramTitle = Ui.label("Оперативная память", Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        ramTitle.relocate(PAD, 20);
        Label ramDesc = Ui.label("Сколько ОЗУ выделить Minecraft. Рекомендуется 4–8 ГБ.", Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        ramDesc.relocate(PAD, 68);

        ramGbLabel = new Label("4 ГБ");
        ramGbLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 34));
        ramGbLabel.setTextFill(Theme.DARK_GREEN);
        ramGbLabel.setAlignment(Pos.CENTER_RIGHT);
        ramGbLabel.setPrefWidth(150);
        ramGbLabel.relocate(COL_W - PAD - 150, 14);

        ramMbLabel = new Label("4096 МБ");
        ramMbLabel.setFont(Theme.font(Theme.Weight.MEDIUM, 13.5));
        ramMbLabel.setTextFill(Theme.MUTED);
        ramMbLabel.setAlignment(Pos.CENTER_RIGHT);
        ramMbLabel.setPrefWidth(150);
        ramMbLabel.relocate(COL_W - PAD - 150, 51);

        ramSlider = new Slider(AppConfig.MIN_RAM_MB, maxRamMb, clampRam(settings.getRamMb()));
        ramSlider.getStyleClass().add("ram-slider");
        ramSlider.setBlockIncrement(AppConfig.RAM_STEP_MB);
        ramSlider.setMajorTickUnit(AppConfig.RAM_STEP_MB);
        ramSlider.setMinorTickCount(0);
        ramSlider.setSnapToTicks(true);
        ramSlider.setPrefWidth(INNER_W);
        ramSlider.setMinWidth(INNER_W);
        ramSlider.setMaxWidth(INNER_W);
        ramSlider.relocate(PAD - 4, 104);
        ramSlider.setFocusTraversable(false);

        ramMinLabel = Ui.label("1 ГБ", Theme.Weight.MEDIUM, 13.5, Theme.MUTED);
        ramMinLabel.relocate(PAD, 144);
        ramMaxLabel = Ui.label(Ui.formatRam(maxRamMb), Theme.Weight.MEDIUM, 13.5, Theme.MUTED);
        ramMaxLabel.setPrefWidth(140);
        ramMaxLabel.setAlignment(Pos.CENTER_RIGHT);
        ramMaxLabel.relocate(COL_W - PAD - 140, 144);

        ramCard.getChildren().addAll(ramTitle, ramDesc, ramGbLabel, ramMbLabel, ramSlider, ramMinLabel, ramMaxLabel);

        // ---------------- Карточка 2: автоподключение ----------------
        Card connectCard = new Card(COL_X, 458, COL_W, 210);
        Label connectTitle = Ui.label("Автоподключение к серверу", Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        connectTitle.relocate(PAD, 20);
        Label connectDesc = Ui.label("Сразу подключаться к серверу сборки при запуске.", Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        connectDesc.relocate(PAD, 56);

        autoConnectToggle = new ToggleSwitch(settings.isAutoConnectToServer());
        autoConnectToggle.relocate(COL_W - PAD - 48, 24);
        autoConnectToggle.setTooltip(new Tooltip("Подключаться к серверу при старте игры"));

        serverField = new TextField(settings.getServerAddress() == null ? "" : settings.getServerAddress());
        serverField.getStyleClass().add("ui-field");
        serverField.setPromptText("Адрес сервера, например play.example.ru");
        serverField.setFont(Theme.font(Theme.Weight.MEDIUM, 16));
        serverField.setPrefSize(INNER_W, 46);
        serverField.setMinSize(INNER_W, 46);
        serverField.setMaxSize(INNER_W, 46);
        serverField.relocate(PAD, 92);

        serverHint = Ui.wrappingLabel("Адрес передаётся игре параметром --quickPlayMultiplayer (Minecraft 1.21.1+).",
                Theme.Weight.REGULAR, 13.5, Theme.MUTED);
        serverHint.setPrefWidth(INNER_W);
        serverHint.relocate(PAD, 148);

        connectCard.getChildren().addAll(connectTitle, connectDesc, autoConnectToggle, serverField, serverHint);

        // ---------------- Карточка 3: папка игры ----------------
        Card folderCard = new Card(COL_X, 682, COL_W, 190);
        Label folderTitle = Ui.label("Папка игры", Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        folderTitle.relocate(PAD, 20);

        Button openFolder = new Button("Открыть папку");
        openFolder.getStyleClass().add("ui-button-primary");
        openFolder.setFont(Theme.font(Theme.Weight.BOLD, 16.5));
        openFolder.setTextFill(Color.WHITE);
        openFolder.setPrefSize(170, 44);
        openFolder.setMinSize(170, 44);
        openFolder.setMaxSize(170, 44);
        openFolder.relocate(COL_W - PAD - 170, 16);
        openFolder.setFocusTraversable(false);
        openFolder.setOnAction(e -> root.openGameFolder());
        Motion.pressable(openFolder, 1.03, 0.96);

        String actualPath = ctx.paths.gameDir().toString();
        pathValue = new Label("%APPDATA%\\.stoneawakening\n" + actualPath);
        pathValue.setFont(Theme.font(Theme.Weight.MEDIUM, 13.5));
        pathValue.setTextFill(Theme.MUTED_DARK);
        pathValue.setWrapText(false);
        pathValue.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        pathValue.setMaxWidth(INNER_W);
        pathValue.setPrefWidth(INNER_W);
        pathValue.relocate(PAD, 62);
        Tooltip.install(pathValue, new Tooltip("%APPDATA%\\.stoneawakening\n" + actualPath));

        Label folderNote = Ui.wrappingLabel(
                "Моды, конфиги, миры, логи и кэш скинов. Файлы игрока лаунчер не изменяет.",
                Theme.Weight.REGULAR, 13.5, Theme.MUTED);
        folderNote.setPrefWidth(INNER_W);
        folderNote.relocate(PAD, 118);

        folderCard.getChildren().addAll(folderTitle, openFolder, pathValue, folderNote);

        Label footer = Ui.label("Версия " + AppConfig.CURRENT_LAUNCHER_VERSION
                        + "  ·  Java 21  ·  " + AppConfig.TARGET_PROFILE_ID,
                Theme.Weight.MEDIUM, 12.5, Theme.MUTED);
        footer.relocate(170, 890);

        getChildren().addAll(title, subtitle, ramCard, connectCard, folderCard, footer);

        // ---------------- Реакции ----------------
        saveDebounce.setOnFinished(e -> ctx.settingsService.save());

        ramSlider.valueProperty().addListener((obs, oldV, newV) -> {
            if (updating) {
                return;
            }
            int mb = clampRam((int) Math.round(newV.doubleValue() / AppConfig.RAM_STEP_MB) * AppConfig.RAM_STEP_MB);
            settings.setRamMb(mb);
            updateRamLabels(mb);
            saveDebounce.playFromStart();
        });

        autoConnectToggle.setOnToggle(on -> {
            if (updating) {
                return;
            }
            settings.setAutoConnectToServer(on);
            if (on && (serverField.getText() == null || serverField.getText().isBlank())) {
                updating = true;
                serverField.setText(AppConfig.DEFAULT_SERVER_ADDRESS);
                settings.setServerAddress(AppConfig.DEFAULT_SERVER_ADDRESS);
                updating = false;
            }
            updateServerFieldState();
            ctx.settingsService.save();
        });

        serverField.textProperty().addListener((obs, oldV, newV) -> {
            if (updating) {
                return;
            }
            settings.setServerAddress(newV);
            saveDebounce.playFromStart();
        });
        serverField.setOnAction(e -> ctx.settingsService.save());
        serverField.focusedProperty().addListener((obs, was, is) -> {
            if (!is) {
                ctx.settingsService.save();
            }
        });

        refreshFromSettings();
    }

    /** Перечитывает настройки в элементы управления (без запуска сохранения). */
    public void refreshFromSettings() {
        updating = true;
        LauncherSettings settings = ctx.settings();
        maxRamMb = Math.max(computeMaxRamMb(), roundRam(settings.getRamMb()));
        ramSlider.setMax(maxRamMb);
        int ram = clampRam(settings.getRamMb());
        ramSlider.setValue(ram);
        ramGbLabel.setText(Ui.formatRam(ram));
        ramMbLabel.setText(ram + " МБ");
        ramMaxLabel.setText(Ui.formatRam(maxRamMb));
        autoConnectToggle.setSelected(settings.isAutoConnectToServer());
        serverField.setText(settings.getServerAddress() == null ? "" : settings.getServerAddress());
        updating = false;
        updateServerFieldState();
    }

    private void updateRamLabels(int mb) {
        ramGbLabel.setText(Ui.formatRam(mb));
        ramMbLabel.setText(mb + " МБ");
    }

    private void updateServerFieldState() {
        boolean on = autoConnectToggle.isSelected();
        serverField.setDisable(!on);
        serverField.setOpacity(on ? 1.0 : 0.6);
        serverHint.setOpacity(on ? 1.0 : 0.6);
    }

    private int clampRam(int ramMb) {
        int rounded = roundRam(ramMb);
        return Math.max(AppConfig.MIN_RAM_MB, Math.min(maxRamMb, rounded));
    }

    private static int roundRam(int mb) {
        return Math.round(mb / (float) AppConfig.RAM_STEP_MB) * AppConfig.RAM_STEP_MB;
    }

    private static int computeMaxRamMb() {
        try {
            var os = ManagementFactory.getOperatingSystemMXBean();
            if (os instanceof com.sun.management.OperatingSystemMXBean sun) {
                long totalMb = sun.getTotalMemorySize() / (1024L * 1024L);
                if (totalMb > 0) {
                    int rounded = (int) ((totalMb / AppConfig.RAM_STEP_MB) * AppConfig.RAM_STEP_MB);
                    return Math.max(2048, Math.min(AppConfig.MAX_RAM_MB_HARD, rounded));
                }
            }
        } catch (Throwable ignored) {
            // не критично — используем значение по умолчанию
        }
        return 16384;
    }

    /** Непрозрачная кремовая карточка в стиле карточки сборки на главном экране. */
    private static final class Card extends Pane {
        Card(double x, double y, double w, double h) {
            setLayoutX(x);
            setLayoutY(y);
            setPrefSize(w, h);
            setMinSize(w, h);
            setMaxSize(w, h);
            setPickOnBounds(false);
            Rectangle bg = Ui.rounded(0, 0, w, h, 44, Theme.CARD_FILL, Theme.BORDER, 1.8);
            bg.setEffect(new DropShadow(18, 0, 6, Color.rgb(100, 70, 35, 0.09)));
            bg.setMouseTransparent(true);
            getChildren().add(bg);
        }
    }
}
