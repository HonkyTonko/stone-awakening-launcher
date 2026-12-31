package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.i18n.L10n;
import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.LauncherSettings;
import javafx.animation.PauseTransition;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Slider;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * Экран настроек: RAM, автоподключение к серверу, папка игры, скрытие окна в игре и язык интерфейса.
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
    private final ToggleSwitch hideLauncherToggle;
    private final TextField serverField;
    private final Label serverHint;
    private final Label pathValue;
    private final Button languageRu;
    private final Button languageEn;
    private final PauseTransition saveDebounce = new PauseTransition(Duration.millis(280));
    private final int totalRamMb = AppConfig.totalRamMb();
    private boolean updating;
    private int maxRamMb;

    public SettingsView(LauncherRoot root, LauncherContext ctx) {
        this.root = root;
        this.ctx = ctx;
        setPrefSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMinSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMaxSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setPickOnBounds(false);

        var title = Ui.fittedUniform(Text.SETTINGS_TITLE.tr(), Theme.Weight.EXTRABOLD, 68, 168, 138, 430, 58,
                Theme.DARK_GREEN);
        var subtitle = Ui.label(Text.SETTINGS_SUBTITLE.tr(), Theme.Weight.REGULAR, 18, Theme.MUTED);
        subtitle.relocate(170, 208);

        LauncherSettings settings = ctx.settings();
        maxRamMb = resolveMaxRamMb(settings);

        // ---------------- Карточка 1: оперативная память ----------------
        Card ramCard = new Card(COL_X, 244, COL_W, 152);
        Label ramTitle = Ui.label(Text.RAM_TITLE.tr(), Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        ramTitle.relocate(PAD, 8);
        Label ramDesc = Ui.label(Text.RAM_DESC.tr(), Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        ramDesc.relocate(PAD, 54);

        ramGbLabel = new Label();
        ramGbLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 34));
        ramGbLabel.setTextFill(Theme.DARK_GREEN);
        ramGbLabel.setAlignment(Pos.CENTER_RIGHT);
        ramGbLabel.setPrefWidth(170);
        ramGbLabel.relocate(COL_W - PAD - 170, 4);

        ramMbLabel = new Label();
        ramMbLabel.setFont(Theme.font(Theme.Weight.MEDIUM, 13.5));
        ramMbLabel.setTextFill(Theme.MUTED);
        ramMbLabel.setAlignment(Pos.CENTER_RIGHT);
        ramMbLabel.setPrefWidth(190);
        ramMbLabel.relocate(COL_W - PAD - 190, 41);

        ramSlider = new Slider(0, maxSlot(), ramToSlot(settings.getRamMb()));
        ramSlider.getStyleClass().add("ram-slider");
        ramSlider.setBlockIncrement(1);
        ramSlider.setMajorTickUnit(1);
        ramSlider.setMinorTickCount(0);
        ramSlider.setSnapToTicks(true);
        ramSlider.setPrefWidth(INNER_W);
        ramSlider.setMinWidth(INNER_W);
        ramSlider.setMaxWidth(INNER_W);
        ramSlider.relocate(PAD - 4, 82);
        ramSlider.setFocusTraversable(false);

        ramMinLabel = Ui.label(Text.RAM_AUTO.tr(), Theme.Weight.MEDIUM, 13.5, Theme.MUTED);
        ramMinLabel.relocate(PAD, 118);
        ramMaxLabel = Ui.label(Ui.formatRam(maxRamMb), Theme.Weight.MEDIUM, 13.5, Theme.MUTED);
        ramMaxLabel.setPrefWidth(140);
        ramMaxLabel.setAlignment(Pos.CENTER_RIGHT);
        ramMaxLabel.relocate(COL_W - PAD - 140, 118);

        ramCard.getChildren().addAll(ramTitle, ramDesc, ramGbLabel, ramMbLabel, ramSlider, ramMinLabel, ramMaxLabel);

        // ---------------- Карточка 2: автоподключение ----------------
        Card connectCard = new Card(COL_X, 406, COL_W, 158);
        Label connectTitle = Ui.label(Text.CONNECT_TITLE.tr(), Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        connectTitle.relocate(PAD, 8);
        Label connectDesc = Ui.label(Text.CONNECT_DESC.tr(), Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        connectDesc.relocate(PAD, 40);

        autoConnectToggle = new ToggleSwitch(settings.isAutoConnectToServer());
        autoConnectToggle.relocate(COL_W - PAD - 48, 10);
        autoConnectToggle.setTooltip(new Tooltip(Text.CONNECT_TOOLTIP.tr()));

        serverField = new TextField(settings.getServerAddress() == null ? "" : settings.getServerAddress());
        serverField.getStyleClass().add("ui-field");
        serverField.setPromptText(Text.SERVER_PROMPT.tr());
        serverField.setFont(Theme.font(Theme.Weight.MEDIUM, 16));
        serverField.setPrefSize(INNER_W, 40);
        serverField.setMinSize(INNER_W, 40);
        serverField.setMaxSize(INNER_W, 40);
        serverField.relocate(PAD, 64);

        serverHint = Ui.wrappingLabel(Text.SERVER_HINT.tr(), Theme.Weight.REGULAR, 13.5, Theme.MUTED);
        serverHint.setPrefWidth(INNER_W);
        serverHint.relocate(PAD, 110);

        connectCard.getChildren().addAll(connectTitle, connectDesc, autoConnectToggle, serverField, serverHint);

        // ---------------- Карточка 3: папка игры ----------------
        Card folderCard = new Card(COL_X, 574, COL_W, 132);
        Label folderTitle = Ui.label(Text.FOLDER_TITLE.tr(), Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        folderTitle.relocate(PAD, 8);

        Button openFolder = new Button(Text.FOLDER_OPEN.tr());
        openFolder.getStyleClass().add("ui-button-primary");
        openFolder.setFont(Theme.font(Theme.Weight.BOLD, 16.5));
        openFolder.setTextFill(Color.WHITE);
        openFolder.setPrefSize(174, 42);
        openFolder.setMinSize(174, 42);
        openFolder.setMaxSize(174, 42);
        openFolder.relocate(COL_W - PAD - 174, 8);
        openFolder.setFocusTraversable(false);
        openFolder.setOnAction(e -> root.openGameFolder());
        Motion.pressable(openFolder, 1.03, 0.96);

        String actualPath = ctx.paths.gameDir().toString();
        pathValue = new Label("%APPDATA%\\.stoneawakening\n" + actualPath);
        pathValue.setFont(Theme.font(Theme.Weight.MEDIUM, 13.5));
        pathValue.setTextFill(Theme.MUTED_DARK);
        pathValue.setWrapText(false);
        pathValue.setTextOverrun(OverrunStyle.ELLIPSIS);
        pathValue.setMaxWidth(INNER_W);
        pathValue.setPrefWidth(INNER_W);
        pathValue.relocate(PAD, 44);
        Tooltip.install(pathValue, new Tooltip("%APPDATA%\\.stoneawakening\n" + actualPath));

        Label folderNote = Ui.wrappingLabel(Text.FOLDER_NOTE.tr(), Theme.Weight.REGULAR, 13.5, Theme.MUTED);
        folderNote.setPrefWidth(INNER_W);
        folderNote.relocate(PAD, 84);

        folderCard.getChildren().addAll(folderTitle, openFolder, pathValue, folderNote);

        // ---------------- Карточка 4: скрытие лаунчера в игре ----------------
        Card hideCard = new Card(COL_X, 716, COL_W, 84);
        Label hideTitle = Ui.label(Text.HIDE_TITLE.tr(), Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        hideTitle.relocate(PAD, 8);
        Label hideDesc = Ui.wrappingLabel(Text.HIDE_DESC.tr(), Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        hideDesc.setPrefWidth(INNER_W);
        hideDesc.relocate(PAD, 44);

        hideLauncherToggle = new ToggleSwitch(settings.isHideLauncherInGame());
        hideLauncherToggle.relocate(COL_W - PAD - 48, 10);
        hideLauncherToggle.setTooltip(new Tooltip(Text.HIDE_TOOLTIP.tr()));
        hideCard.getChildren().addAll(hideTitle, hideDesc, hideLauncherToggle);

        // ---------------- Карточка 5: язык интерфейса ----------------
        Card languageCard = new Card(COL_X, 810, COL_W, 84);
        Label languageTitle = Ui.label(Text.LANGUAGE_TITLE.tr(), Theme.Weight.BOLD, 23, Theme.DARK_GREEN);
        languageTitle.relocate(PAD, 8);
        Label languageDesc = Ui.wrappingLabel(Text.LANGUAGE_DESC.tr(), Theme.Weight.REGULAR, 14, Theme.MUTED);
        languageDesc.setPrefWidth(INNER_W);
        languageDesc.relocate(PAD, 50);

        languageRu = languageButton(Text.LANGUAGE_RU.tr(), 116);
        languageEn = languageButton(Text.LANGUAGE_EN.tr(), 104);
        languageRu.setOnAction(e -> root.changeLanguage(L10n.RUSSIAN));
        languageEn.setOnAction(e -> root.changeLanguage(L10n.ENGLISH));
        HBox languageBox = new HBox(8, languageRu, languageEn);
        languageBox.setAlignment(Pos.CENTER_LEFT);
        languageBox.relocate(COL_W - PAD - 228, 8);
        languageCard.getChildren().addAll(languageTitle, languageDesc, languageBox);

        Label footer = Ui.label(Text.SETTINGS_FOOTER.tr(AppConfig.CURRENT_LAUNCHER_VERSION,
                        AppConfig.TARGET_PROFILE_ID),
                Theme.Weight.MEDIUM, 12.5, Theme.MUTED);
        footer.relocate(170, 906);

        getChildren().addAll(title, subtitle, ramCard, connectCard, folderCard, hideCard, languageCard, footer);

        // ---------------- Реакции ----------------
        saveDebounce.setOnFinished(e -> ctx.settingsService.save());

        ramSlider.valueProperty().addListener((obs, oldV, newV) -> {
            if (updating) {
                return;
            }
            int mb = slotToRam((int) Math.round(newV.doubleValue()));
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

        hideLauncherToggle.setOnToggle(on -> {
            if (updating) {
                return;
            }
            settings.setHideLauncherInGame(on);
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
        maxRamMb = resolveMaxRamMb(settings);
        ramSlider.setMax(maxSlot());
        ramSlider.setValue(ramToSlot(settings.getRamMb()));
        updateRamLabels(slotToRam(ramToSlot(settings.getRamMb())));
        ramMaxLabel.setText(Ui.formatRam(maxRamMb));
        autoConnectToggle.setSelected(settings.isAutoConnectToServer());
        hideLauncherToggle.setSelected(settings.isHideLauncherInGame());
        serverField.setText(settings.getServerAddress() == null ? "" : settings.getServerAddress());
        styleLanguageButton(languageRu, L10n.RUSSIAN.equals(L10n.languageCode()));
        styleLanguageButton(languageEn, L10n.ENGLISH.equals(L10n.languageCode()));
        updating = false;
        updateServerFieldState();
    }

    private int resolveMaxRamMb(LauncherSettings settings) {
        int configured = Math.min(AppConfig.MAX_RAM_MB_HARD, roundRam(settings.getRamMb()));
        return Math.max(AppConfig.maxRamMb(totalRamMb), configured);
    }

    private void updateRamLabels(int mb) {
        if (mb <= AppConfig.RAM_AUTO) {
            ramGbLabel.setText(Text.RAM_AUTO.tr());
            ramMbLabel.setText(Text.RAM_AUTO_DETAIL.tr(Ui.formatRam(AppConfig.autoRamMb(totalRamMb))));
        } else {
            ramGbLabel.setText(Ui.formatRam(mb));
            ramMbLabel.setText(Text.RAM_MB.tr(mb));
        }
    }

    private void updateServerFieldState() {
        boolean on = autoConnectToggle.isSelected();
        serverField.setDisable(!on);
        serverField.setOpacity(on ? 1.0 : 0.6);
        serverHint.setOpacity(on ? 1.0 : 0.6);
    }

    private static Button languageButton(String text, double width) {
        Button button = new Button(text);
        button.setFont(Theme.font(Theme.Weight.BOLD, 14.5));
        button.setPrefSize(width, 42);
        button.setMinSize(width, 42);
        button.setMaxSize(width, 42);
        button.setFocusTraversable(false);
        Motion.pressable(button, 1.03, 0.96);
        return button;
    }

    private static void styleLanguageButton(Button button, boolean active) {
        button.getStyleClass().removeAll("ui-button-primary", "ui-button-secondary");
        button.getStyleClass().add(active ? "ui-button-primary" : "ui-button-secondary");
        button.setTextFill(active ? Color.WHITE : Theme.DARK_GREEN);
    }

    private int clampRam(int ramMb) {
        int rounded = roundRam(ramMb);
        return Math.max(AppConfig.MIN_RAM_MB, Math.min(maxRamMb, rounded));
    }

    private static int roundRam(int mb) {
        return Math.round(mb / (float) AppConfig.RAM_STEP_MB) * AppConfig.RAM_STEP_MB;
    }

    /** Номер деления ползунка: 0 — «Авто» (50% ОЗУ), 1..maxSlot — 1 ГБ, 1.5 ГБ и т. д. */
    private int maxSlot() {
        return 1 + Math.max(0, (maxRamMb - AppConfig.MIN_RAM_MB) / AppConfig.RAM_STEP_MB);
    }

    private int ramToSlot(int ramMb) {
        if (ramMb <= AppConfig.RAM_AUTO) {
            return 0;
        }
        return 1 + (clampRam(ramMb) - AppConfig.MIN_RAM_MB) / AppConfig.RAM_STEP_MB;
    }

    private int slotToRam(int slot) {
        int clampedSlot = Math.max(0, Math.min(maxSlot(), slot));
        if (clampedSlot == 0) {
            return AppConfig.RAM_AUTO;
        }
        return clampRam(AppConfig.MIN_RAM_MB + (clampedSlot - 1) * AppConfig.RAM_STEP_MB);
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
