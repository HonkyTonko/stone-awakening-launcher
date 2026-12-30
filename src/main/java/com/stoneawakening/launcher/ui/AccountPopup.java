package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.Account;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;

/** Небольшая карточка аккаунта под именем игрока: профиль и выход. */
public final class AccountPopup extends Pane {

    public static final double POPUP_W = 338;
    public static final double POPUP_H = 176;

    private final Label nameLabel;
    private final Label metaLabel;

    public AccountPopup(Runnable onProfile, Runnable onLogout) {
        setPrefSize(POPUP_W, POPUP_H);
        setMinSize(POPUP_W, POPUP_H);
        setMaxSize(POPUP_W, POPUP_H);
        setLayoutX(152);
        setLayoutY(100);
        setPickOnBounds(true);
        getProperties().put("noDrag", Boolean.TRUE);

        Rectangle bg = new Rectangle(0.5, 0.5, POPUP_W - 1, POPUP_H - 1);
        bg.setArcWidth(36);
        bg.setArcHeight(36);
        bg.setFill(Color.web("#FFF9EF", 0.985));
        bg.setStroke(Theme.BORDER);
        bg.setStrokeWidth(1.8);
        bg.setEffect(new DropShadow(26, 0, 12, Color.rgb(40, 35, 15, 0.22)));
        bg.setMouseTransparent(true);

        nameLabel = new Label("");
        nameLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 23));
        nameLabel.setTextFill(Theme.DARK_GREEN);
        nameLabel.relocate(24, 18);

        metaLabel = new Label("");
        metaLabel.setFont(Theme.font(Theme.Weight.MEDIUM, 14));
        metaLabel.setTextFill(Theme.MUTED);
        metaLabel.relocate(24, 52);

        Button profile = new Button(Text.POPUP_PROFILE.tr());
        profile.getStyleClass().add("ui-button-secondary");
        profile.setFont(Theme.font(Theme.Weight.BOLD, 15));
        profile.setTextFill(Theme.DARK_GREEN);
        profile.setPrefSize(174, 44);
        profile.setMinSize(174, 44);
        profile.setMaxSize(174, 44);
        profile.relocate(18, 114);
        profile.setFocusTraversable(false);
        profile.setOnAction(e -> {
            setVisible(false);
            if (onProfile != null) {
                onProfile.run();
            }
        });

        Button logout = new Button(Text.POPUP_LOGOUT.tr());
        logout.getStyleClass().add("ui-button-danger");
        logout.setFont(Theme.font(Theme.Weight.BOLD, 15));
        logout.setTextFill(Color.web("#9B3326"));
        logout.setPrefSize(116, 44);
        logout.setMinSize(116, 44);
        logout.setMaxSize(116, 44);
        logout.relocate(204, 114);
        logout.setFocusTraversable(false);
        logout.setOnAction(e -> {
            setVisible(false);
            if (onLogout != null) {
                onLogout.run();
            }
        });

        Motion.pressable(profile, 1.03, 0.96);
        Motion.pressable(logout, 1.03, 0.96);

        getChildren().addAll(bg, nameLabel, metaLabel, profile, logout);
        setVisible(false);
    }

    public void showFor(Account account) {
        if (account == null) {
            setVisible(false);
            return;
        }
        nameLabel.setText(account.username());
        metaLabel.setText(account.offline()
                ? Text.POPUP_OFFLINE.tr()
                : (account.login() == null || account.login().isBlank()
                        || account.login().equalsIgnoreCase(account.username())
                        ? Text.POPUP_ONLINE.tr()
                        : account.login() + "  ·  Stone Awakening"));
        setOpacity(0);
        setTranslateY(-10);
        setVisible(true);
        toFront();
        Motion.animateOpacity(this, 1.0, 180, Motion.EASE_OUT);
        Motion.animateTranslate(this, 0, 0, 220, Motion.EASE_OUT);
    }
}
