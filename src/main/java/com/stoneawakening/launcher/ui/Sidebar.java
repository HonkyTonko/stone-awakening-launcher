package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.i18n.Text;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/** Левая навигационная панель: логотип, разделы, сообщества (Discord/Telegram) и настройки. */
public final class Sidebar extends Pane {

    public enum Item { HOME, MODS, SKINS, SETTINGS }

    private static final double NAV_X = 23.5;
    private static final double NAV_TILE_W = 74;
    private static final double NAV_TILE_H = 78;
    /** Квадратные плитки кнопок сообществ — меньше навигационных. */
    private static final double SOCIAL_TILE = 62;
    private static final double SOCIAL_X = NAV_X + (NAV_TILE_W - SOCIAL_TILE) / 2.0;
    private static final double SETTINGS_Y = 858.0;
    private static final double DISCORD_Y = 776.0;
    private static final double TELEGRAM_Y = 706.0;

    private final NavButton home;
    private final NavButton mods;
    private final NavButton skins;
    private final NavButton folder;
    private final NavButton settings;
    private final NavButton telegram;
    private final NavButton discord;
    private final Rectangle divider;
    private double panelHeight = 946;

    public Sidebar(Runnable onHome, Runnable onMods, Runnable onSkins, Runnable onFolder, Runnable onSettings,
                   Runnable onDiscord, Runnable onTelegram) {
        setPrefSize(140, 946);
        setMinSize(140, 946);
        setMaxSize(140, 946);
        setPickOnBounds(false);

        divider = new Rectangle(118.6, 0, 1.4, 946);
        divider.setFill(Color.web("#D9C3AA", 0.46));
        divider.setMouseTransparent(true);

        try (var in = Sidebar.class.getResourceAsStream("/assets/ui/logo.png")) {
            if (in != null) {
                ImageView logo = new ImageView(new Image(in));
                logo.setX(36);
                logo.setY(40);
                logo.setFitWidth(48);
                logo.setFitHeight(44);
                logo.setPreserveRatio(false);
                logo.setSmooth(true);
                logo.setMouseTransparent(true);
                getChildren().add(logo);
            }
        } catch (Exception ignored) {
            // без логотипа интерфейс продолжает работать
        }

        // Размеры и позиции иконок сверены с макетом по «чернильным» границам.
        home = new NavButton(Icons.home(45, 46.4, Theme.DARK_GREEN), -0.8, -0.1, Text.NAV_HOME.tr(), onHome, 174.5,
                NAV_X, NAV_TILE_W, NAV_TILE_H);
        mods = new NavButton(Icons.layers(47.3, 46.8, Theme.DARK_GREEN), 0.6, -0.3, Text.NAV_MODS.tr(), onMods, 259.0,
                NAV_X, NAV_TILE_W, NAV_TILE_H);
        skins = new NavButton(Icons.shirt(42.9, 46.5, Theme.DARK_GREEN), -0.5, 0.1, Text.NAV_SKINS.tr(), onSkins, 343.0,
                NAV_X, NAV_TILE_W, NAV_TILE_H);
        folder = new NavButton(Icons.folder(45.8, 42.2, Theme.DARK_GREEN), 0.0, 0.5, Text.NAV_FOLDER.tr(), onFolder, 423.5,
                NAV_X, NAV_TILE_W, NAV_TILE_H);
        settings = new NavButton(Icons.gear(44.3, 43.4, Theme.DARK_GREEN), 0.4, 0.6, Text.NAV_SETTINGS.tr(), onSettings, SETTINGS_Y,
                NAV_X, NAV_TILE_W, NAV_TILE_H);
        home.setId("sidebar-home");
        mods.setId("sidebar-mods");
        skins.setId("sidebar-skins");
        folder.setId("sidebar-folder");
        settings.setId("sidebar-settings");

        // Сообщество Stone Awakening: Discord и Telegram над кнопкой настроек.
        telegram = new NavButton(Icons.telegram(34, 34, Theme.DARK_GREEN), 0.0, 0.0,
                Text.NAV_TELEGRAM.tr(), onTelegram, TELEGRAM_Y, SOCIAL_X, SOCIAL_TILE, SOCIAL_TILE);
        telegram.setId("sidebar-telegram");
        discord = new NavButton(Icons.discord(38, 38, Theme.DARK_GREEN), 0.0, 0.5,
                Text.NAV_DISCORD.tr(), onDiscord, DISCORD_Y, SOCIAL_X, SOCIAL_TILE, SOCIAL_TILE);
        discord.setId("sidebar-discord");

        getChildren().addAll(divider, home, mods, skins, folder, telegram, discord, settings);
        setActive(Item.HOME);
    }

    public void setActive(Item active) {
        home.setActive(active == Item.HOME);
        mods.setActive(active == Item.MODS);
        skins.setActive(active == Item.SKINS);
        settings.setActive(active == Item.SETTINGS);
    }

    /**
     * Высота панели в единицах макета. При высоком окне разделитель тянется до низа,
     * а кнопки сообществ и «Настройки» остаются прижатыми к нижнему краю.
     */
    public void setPanelHeight(double height) {
        double h = Math.max(946, height);
        if (Math.abs(h - panelHeight) < 0.25) {
            return;
        }
        panelHeight = h;
        setPrefSize(140, h);
        setMinSize(140, h);
        setMaxSize(140, h);
        divider.setHeight(h);
        double delta = h - 946.0;
        settings.setCenterY(SETTINGS_Y + delta);
        discord.setCenterY(DISCORD_Y + delta);
        telegram.setCenterY(TELEGRAM_Y + delta);
    }

    /** Кнопка сайдбара: плитка-подсветка, иконка, подсказка и реакция на наведение/нажатие. */
    private static final class NavButton extends StackPane {
        private final Rectangle tile;
        private final Node icon;
        private boolean active;
        private boolean hovered;
        private boolean pressed;

        NavButton(Node icon, double iconTx, double iconTy, String tooltip, Runnable action, double centerY,
                  double layoutX, double tileW, double tileH) {
            this.icon = icon;
            setPrefSize(tileW, tileH);
            setMinSize(tileW, tileH);
            setMaxSize(tileW, tileH);
            setLayoutX(layoutX);
            setLayoutY(centerY - tileH / 2.0);
            setPickOnBounds(true);
            setCursor(Cursor.HAND);
            setAlignment(Pos.CENTER);
            getProperties().put("noDrag", Boolean.TRUE);
            icon.setTranslateX(iconTx);
            icon.setTranslateY(iconTy);

            tile = new Rectangle(tileW, tileH);
            double arc = Math.min(42.0, tileW * 0.58);
            tile.setArcWidth(arc);
            tile.setArcHeight(arc);
            // лёгкий градиент, как на макете
            tile.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                    new Stop(0, Color.web("#CDECAB")),
                    new Stop(1, Color.web("#CCEDA8"))));
            tile.setEffect(new DropShadow(8, 0, 2, Color.rgb(80, 110, 40, 0.10)));
            tile.setOpacity(0);
            tile.setMouseTransparent(true);

            getChildren().addAll(tile, icon);

            setOnMouseClicked(e -> {
                action.run();
                e.consume();
            });
            setOnMouseEntered(e -> {
                hovered = true;
                updateHover();
            });
            setOnMouseExited(e -> {
                hovered = false;
                pressed = false;
                updateHover();
            });
            setOnMousePressed(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    pressed = true;
                    Motion.animateScale(this, 0.93, 80, Motion.EASE_OUT);
                }
            });
            setOnMouseReleased(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    pressed = false;
                    Motion.animateScale(this, 1.0, 250, Motion.SPRING);
                }
            });

            Tooltip tip = new Tooltip(tooltip);
            tip.setShowDelay(Duration.millis(350));
            tip.setHideDelay(Duration.millis(80));
            Tooltip.install(this, tip);
        }

        private void updateHover() {
            double tileTarget = active ? 1.0 : (hovered ? 0.46 : 0.0);
            Motion.animateOpacity(tile, tileTarget, hovered ? 150 : 190, Motion.EASE_OUT);
            if (!pressed) {
                Motion.animateScale(icon, hovered && !active ? 1.08 : 1.0, 170, Motion.EASE_OUT);
            }
        }

        void setCenterY(double centerY) {
            setLayoutY(centerY - getPrefHeight() / 2.0);
        }

        void setActive(boolean value) {
            if (active == value) {
                return;
            }
            active = value;
            if (value) {
                tile.setScaleX(0.86);
                tile.setScaleY(0.86);
                Motion.animateScale(tile, 1.0, 290, Motion.SPRING);
            } else {
                Motion.animateScale(tile, 1.0, 160, Motion.EASE_OUT);
            }
            updateHover();
        }
    }
}
