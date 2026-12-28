package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextBoundsType;
import javafx.scene.transform.Scale;
import javafx.util.Duration;

/**
 * Главный экран: двухстрочный логотип «Stone Awakening», карточка сборки и кнопка запуска
 * (в авторизованном состоянии) либо форма входа по центру высоты окна.
 */
public final class HomeView extends Pane {

    private static final double TITLE_X = 164;
    private static final double TITLE_MAX_W = 530;
    private static final double TITLE_MAX_H = 158;
    private static final double TITLE_GAP = 8;
    /** Заголовок-логотип поднят вверх слева; форма входа — по центру высоты окна. */
    private static final double LOGIN_TITLE_TOP = 40;
    private static final double AUTH_TITLE_TOP = 196;
    private static final double AUTH_CARD_Y = 402;
    private static final double AUTH_PLAY_Y = 560;

    private final Pane titleGroup = new Pane();
    private final double titleBlockHeight;
    private final VersionCard versionCard;
    private final PlayButton playButton;
    private final LoginPanel loginPanel;

    private boolean authenticated;
    private boolean initialized;
    private Animation stateAnimation;

    private double designHeight = AppConfig.DESIGN_HEIGHT;
    private double titleBaseY = LOGIN_TITLE_TOP;
    private double authTitleY = AUTH_TITLE_TOP;
    private double loginTitleY = LOGIN_TITLE_TOP;
    private double loginPanelY = (AppConfig.DESIGN_HEIGHT - LoginPanel.HEIGHT) / 2.0;
    private double cardY = AUTH_CARD_Y;
    private double playY = AUTH_PLAY_Y;

    public HomeView(Runnable onVersionCardClick, LoginPanel.Listener loginListener) {
        setPrefSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMinSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMaxSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setPickOnBounds(false);

        // Двухстрочный логотип «Stone / Awakening»: обе строки одного кегля, выровнены по левому краю.
        Text m1 = measureTitle(AppConfig.PROJECT_TITLE_LINE_1);
        Text m2 = measureTitle(AppConfig.PROJECT_TITLE_LINE_2);
        Bounds b1 = m1.getLayoutBounds();
        Bounds b2 = m2.getLayoutBounds();
        double maxW = Math.max(b1.getWidth(), b2.getWidth());
        double h1 = b1.getHeight();
        double h2 = b2.getHeight();
        double scale = Math.min(TITLE_MAX_W / Math.max(1, maxW),
                (TITLE_MAX_H - TITLE_GAP) / Math.max(1, h1 + h2));
        double line1H = h1 * scale;
        double line2H = h2 * scale;
        titleBlockHeight = line1H + TITLE_GAP + line2H;

        Text line1 = buildTitleLine(AppConfig.PROJECT_TITLE_LINE_1, scale, 0, 0);
        Text line2 = buildTitleLine(AppConfig.PROJECT_TITLE_LINE_2, scale, 0, line1H + TITLE_GAP);
        titleGroup.setPickOnBounds(false);
        titleGroup.setMouseTransparent(true);
        titleGroup.getChildren().addAll(line1, line2);
        titleGroup.relocate(TITLE_X, LOGIN_TITLE_TOP);

        versionCard = new VersionCard(onVersionCardClick);
        versionCard.relocate(TITLE_X, AUTH_CARD_Y);

        playButton = new PlayButton();
        playButton.relocate(TITLE_X, AUTH_PLAY_Y);

        loginPanel = new LoginPanel(loginListener);
        loginPanel.relocate(TITLE_X, loginPanelY);

        getChildren().addAll(titleGroup, versionCard, playButton, loginPanel);
        applyLayout(AppConfig.DESIGN_HEIGHT);
    }

    private static Text measureTitle(String value) {
        Text text = new Text(value);
        text.setFont(Theme.font(Theme.Weight.EXTRABOLD, 100));
        text.setBoundsType(TextBoundsType.VISUAL);
        return text;
    }

    private static Text buildTitleLine(String value, double scale, double x, double y) {
        Text text = new Text(value);
        text.setFont(Theme.font(Theme.Weight.EXTRABOLD, 100));
        text.setFill(Theme.DEEP_GREEN);
        text.setBoundsType(TextBoundsType.VISUAL);
        Bounds bounds = text.getLayoutBounds();
        text.getTransforms().add(new Scale(scale, scale, 0, 0));
        text.setLayoutX(x - bounds.getMinX() * scale);
        text.setLayoutY(y - bounds.getMinY() * scale);
        text.setMouseTransparent(true);
        return text;
    }

    /**
     * Пересчитывает вертикальные позиции под текущую высоту макета (в единицах 1662×946).
     * Вызывается из LauncherRoot.layoutChildren при любом размере окна.
     */
    public void applyLayout(double heightInDesignUnits) {
        this.designHeight = Math.max(600, heightInDesignUnits);
        double delta = designHeight - AppConfig.DESIGN_HEIGHT;
        loginTitleY = LOGIN_TITLE_TOP + delta * 0.10;
        authTitleY = AUTH_TITLE_TOP + delta * 0.30;
        loginPanelY = (designHeight - LoginPanel.HEIGHT) / 2.0;
        cardY = AUTH_CARD_Y + delta * 0.55;
        playY = AUTH_PLAY_Y + delta * 0.65;
        // При нехватке высоты (не должно случаться при min-height) не даём блоку уехать за окно.
        cardY = Math.min(cardY, designHeight - VersionCard.HEIGHT - 36 - PlayButton.HEIGHT - 24);
        playY = Math.min(playY, designHeight - PlayButton.HEIGHT - 24);

        if (stateAnimation != null) {
            // Ресайз во время перехода: досрочно фиксируем конечное состояние.
            stopStateAnimation();
            applyStateSnapshot(authenticated);
            return;
        }
        // Только переставляем блоки: состояние кнопки «Играть» (запуск/игра) сохраняется.
        titleBaseY = authenticated ? authTitleY : loginTitleY;
        titleGroup.setLayoutY(titleBaseY);
        loginPanel.relocate(TITLE_X, loginPanelY);
        versionCard.relocate(TITLE_X, cardY);
        playButton.relocate(TITLE_X, playY);
    }

    private void applyStateSnapshot(boolean state) {
        titleBaseY = state ? authTitleY : loginTitleY;
        titleGroup.setLayoutY(titleBaseY);
        titleGroup.setTranslateY(0);

        loginPanel.relocate(TITLE_X, loginPanelY);
        versionCard.relocate(TITLE_X, cardY);
        playButton.relocate(TITLE_X, playY);

        loginPanel.setVisible(!state);
        loginPanel.setOpacity(1);
        loginPanel.setTranslateX(0);
        loginPanel.setTranslateY(0);

        versionCard.setVisible(state);
        versionCard.setOpacity(1);
        versionCard.setTranslateY(0);
        playButton.setVisible(state);
        playButton.setOpacity(1);
        playButton.setTranslateY(0);
        if (state) {
            playButton.setIdle();
        }
    }

    /** Переключает состояние входа с плавной анимацией. */
    public void setAuthenticated(boolean value) {
        setAuthenticated(value, true);
    }

    /** Переключает состояние входа; animate=false — мгновенно (старт приложения, resize). */
    public void setAuthenticated(boolean value, boolean animate) {
        if (initialized && this.authenticated == value && stateAnimation == null) {
            return;
        }
        boolean previous = this.authenticated;
        this.authenticated = value;
        boolean canAnimate = animate && initialized;
        initialized = true;
        stopStateAnimation();
        if (!canAnimate || previous == value) {
            applyStateSnapshot(value);
            return;
        }
        applyStateSnapshot(previous);
        animateTransition(previous, value);
    }

    private void animateTransition(boolean fromAuth, boolean toAuth) {
        double fromY = fromAuth ? authTitleY : loginTitleY;
        double toY = toAuth ? authTitleY : loginTitleY;
        titleBaseY = toY;
        titleGroup.setLayoutY(toY);
        titleGroup.setTranslateY(fromY - toY);
        Timeline titleSlide = new Timeline(new KeyFrame(Duration.millis(360),
                new KeyValue(titleGroup.translateYProperty(), 0, Motion.EASE_IN_OUT)));

        ParallelTransition all;
        if (toAuth) {
            // Вход: форма уходит влево и растворяется, карточка и кнопка «Играть» всплывают.
            ParallelTransition loginOut = Motion.fadeAway(loginPanel, -20, 0, 150, null);
            ParallelTransition cardIn = Motion.reveal(versionCard, 0, 16, 260, 90);
            ParallelTransition playIn = Motion.reveal(playButton, 0, 20, 280, 150);
            all = new ParallelTransition(titleSlide, loginOut, cardIn, playIn);
            all.setOnFinished(e -> {
                stateAnimation = null;
                loginPanel.setVisible(false);
                loginPanel.setOpacity(1);
                loginPanel.setTranslateX(0);
            });
        } else {
            // Выход: карточка и кнопка растворяются, форма входа плавно появляется.
            ParallelTransition cardOut = Motion.fadeAway(versionCard, 0, -12, 150, null);
            ParallelTransition playOut = Motion.fadeAway(playButton, 0, -12, 150, null);
            ParallelTransition loginIn = Motion.reveal(loginPanel, -22, 0, 250, 70);
            all = new ParallelTransition(titleSlide, cardOut, playOut, loginIn);
            all.setOnFinished(e -> {
                stateAnimation = null;
                versionCard.setVisible(false);
                versionCard.setOpacity(1);
                versionCard.setTranslateY(0);
                playButton.setVisible(false);
                playButton.setOpacity(1);
                playButton.setTranslateY(0);
                Platform.runLater(loginPanel::focusLogin);
            });
        }
        stateAnimation = all;
        all.play();
    }

    private void stopStateAnimation() {
        if (stateAnimation != null) {
            stateAnimation.stop();
            stateAnimation = null;
        }
    }

    public boolean isAuthenticated() {
        return authenticated;
    }

    public VersionCard versionCard() {
        return versionCard;
    }

    public PlayButton playButton() {
        return playButton;
    }

    public LoginPanel loginPanel() {
        return loginPanel;
    }

    /** Текущий статус анимации перехода (для QA-прогона). */
    boolean isTransitionAnimating() {
        return stateAnimation != null && stateAnimation.getStatus() == Animation.Status.RUNNING;
    }

    /** Заголовок-логотип (для QA-снимков). */
    Pane titleGroup() {
        return titleGroup;
    }
}
