package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.i18n.Text;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * Крупная кнопка запуска, превращающаяся в прогресс-бар во время работы.
 * В состоянии покоя показывает «Играть», если версия установлена, или «Установить»,
 * если Minecraft 1.21.1 и NeoForge ещё не скачаны.
 */
public final class PlayButton extends Pane {

    public static final double WIDTH = 543;
    public static final double HEIGHT = 107;

    /** Надпись кнопки в состоянии покоя. */
    public enum IdleMode { PLAY, INSTALL }

    private enum State { IDLE, BUSY, RUNNING, STOPPING }

    private final Rectangle background;
    private final Rectangle hoverOverlay;
    private final Rectangle pressOverlay;
    private final DropShadow shadow;
    private final Pane idleGroup;
    private final Pane comprehensiveOverlay;
    private final Rectangle progressFill;
    private final Label stageLabel;
    private final Label detailLabel;
    private final StackPane runningBox;

    private State state = State.IDLE;
    private IdleMode idleMode = IdleMode.PLAY;
    private String idleText = Text.PLAY_BUTTON.tr();
    private double currentProgress = 0;
    private Timeline progressAnimation;
    private Runnable onPlay;
    private Runnable onStop;

    public PlayButton() {
        setPrefSize(WIDTH, HEIGHT);
        setMinSize(WIDTH, HEIGHT);
        setMaxSize(WIDTH, HEIGHT);
        setPickOnBounds(true);
        setCursor(Cursor.HAND);
        getProperties().put("noDrag", Boolean.TRUE);

        shadow = new DropShadow(18, 0, 5, Color.rgb(22, 98, 28, 0.18));

        background = new Rectangle(0, 0, WIDTH, HEIGHT);
        background.setArcWidth(42);
        background.setArcHeight(42);
        background.setFill(idleFill());
        background.setEffect(shadow);
        background.setMouseTransparent(true);

        hoverOverlay = overlayFill(hoverFill());
        pressOverlay = overlayFill(pressedFill());

        // Содержимое кнопки в состоянии покоя (точные координаты макета для «Играть»).
        idleGroup = new Pane();
        idleGroup.setPrefSize(WIDTH, HEIGHT);
        idleGroup.setPickOnBounds(false);
        rebuildIdleContent();

        // Содержимое состояния «игра запущена»: кнопка остановки.
        runningBox = new StackPane();
        runningBox.setPrefSize(WIDTH, HEIGHT);
        runningBox.setAlignment(Pos.CENTER);
        HBox runContent = new HBox(16);
        runContent.setAlignment(Pos.CENTER);
        Rectangle stopIcon = new Rectangle(22, 22);
        stopIcon.setArcWidth(7);
        stopIcon.setArcHeight(7);
        stopIcon.setFill(Color.WHITE);
        Label stopLabel = new Label(Text.STOP_BUTTON.tr());
        stopLabel.setFont(Theme.font(Theme.Weight.BOLD, 40));
        stopLabel.setTextFill(Color.WHITE);
        runContent.getChildren().addAll(stopIcon, stopLabel);
        runningBox.getChildren().add(runContent);
        runningBox.setVisible(false);
        runningBox.setMouseTransparent(true);

        // Прогресс-бар внутри кнопки.
        comprehensiveOverlay = new Pane();
        comprehensiveOverlay.setPrefSize(WIDTH, HEIGHT);
        comprehensiveOverlay.setPickOnBounds(false);
        comprehensiveOverlay.setVisible(false);

        progressFill = new Rectangle(0, 0, 0, HEIGHT);
        progressFill.setArcWidth(42);
        progressFill.setArcHeight(42);
        progressFill.setFill(Color.rgb(255, 255, 255, 0.18));
        progressFill.setMouseTransparent(true);

        stageLabel = new Label(Text.PLAY_STAGE_UPDATES.tr());
        stageLabel.setFont(Theme.font(Theme.Weight.BOLD, 26));
        stageLabel.setTextFill(Color.WHITE);
        stageLabel.setPrefWidth(WIDTH);
        stageLabel.setAlignment(Pos.CENTER);
        stageLabel.setLayoutX(0);
        stageLabel.setLayoutY(24);
        stageLabel.setMouseTransparent(true);

        detailLabel = new Label("");
        detailLabel.setFont(Theme.font(Theme.Weight.MEDIUM, 15));
        detailLabel.setTextFill(Color.rgb(255, 255, 255, 0.88));
        detailLabel.setPrefWidth(WIDTH - 60);
        detailLabel.setAlignment(Pos.CENTER);
        detailLabel.setLayoutX(30);
        detailLabel.setLayoutY(60);
        detailLabel.setMouseTransparent(true);

        comprehensiveOverlay.getChildren().addAll(progressFill, stageLabel, detailLabel);
        getChildren().addAll(background, hoverOverlay, pressOverlay, idleGroup, runningBox, comprehensiveOverlay);

        Motion.pressable(this, 1.012, 0.984);

        setOnMouseEntered(e -> {
            if (state == State.IDLE || state == State.RUNNING) {
                Motion.animateOpacity(hoverOverlay, 1.0, 150, Motion.EASE_OUT);
                Motion.animateShadow(shadow, 26, 9, 180, Motion.EASE_OUT);
            }
        });
        setOnMouseExited(e -> {
            Motion.animateOpacity(hoverOverlay, 0.0, 200, Motion.EASE_OUT);
            Motion.animateOpacity(pressOverlay, 0.0, 200, Motion.EASE_OUT);
            Motion.animateShadow(shadow, 18, 5, 220, Motion.EASE_OUT);
        });
        setOnMousePressed(e -> {
            if (state == State.IDLE || state == State.RUNNING) {
                Motion.animateOpacity(pressOverlay, 1.0, 80, Motion.EASE_OUT);
                Motion.animateShadow(shadow, 12, 3, 100, Motion.EASE_OUT);
            }
        });
        setOnMouseReleased(e -> {
            Motion.animateOpacity(pressOverlay, 0.0, 220, Motion.EASE_OUT);
            boolean active = state == State.IDLE || state == State.RUNNING;
            Motion.animateOpacity(hoverOverlay, active && isHover() ? 1.0 : 0.0, 180, Motion.EASE_OUT);
            Motion.animateShadow(shadow, active && isHover() ? 26 : 18, active && isHover() ? 9 : 5, 220, Motion.EASE_OUT);
        });
        setOnMouseClicked(e -> {
            if (state == State.IDLE && onPlay != null) {
                onPlay.run();
            } else if (state == State.RUNNING && onStop != null) {
                onStop.run();
            }
            e.consume();
        });
    }

    private static Rectangle overlayFill(LinearGradient fill) {
        Rectangle rect = new Rectangle(0, 0, WIDTH, HEIGHT);
        rect.setArcWidth(42);
        rect.setArcHeight(42);
        rect.setFill(fill);
        rect.setOpacity(0);
        rect.setMouseTransparent(true);
        return rect;
    }

    /** Перестраивает содержимое состояния покоя под текущий режим («Играть» / «Установить»). */
    private void rebuildIdleContent() {
        idleGroup.getChildren().clear();
        if (idleMode == IdleMode.INSTALL) {
            idleText = Text.INSTALL_BUTTON.tr();
            addIdleContent(Icons.download(40, 40, Color.WHITE), 40, 46, 18);
        } else {
            idleText = Text.PLAY_BUTTON.tr();
            addIdleContent(Icons.play(38.2, 44.6, Color.WHITE), 38.2, 51, 24);
        }
        setAccessibleText(idleText);
    }

    /** Размещает иконку и надпись по центру кнопки (иконка + промежуток + «чернильная» ширина текста). */
    private void addIdleContent(Pane icon, double iconW, double fontSize, double gap) {
        javafx.scene.text.Text label = Ui.inkText(idleText, Theme.Weight.BOLD, fontSize, Color.WHITE);
        Bounds tb = label.getLayoutBounds();
        double total = iconW + gap + tb.getWidth();
        double x0 = Math.round((WIDTH - total) / 2.0);
        double contentH = Math.max(icon.getPrefHeight(), tb.getHeight());
        double top = (HEIGHT - contentH) / 2.0;
        icon.relocate(x0, top + (contentH - icon.getPrefHeight()) / 2.0);
        label.setLayoutX(x0 + iconW + gap - tb.getMinX());
        label.setLayoutY(top + (contentH - tb.getHeight()) / 2.0 - tb.getMinY());
        idleGroup.getChildren().addAll(icon, label);
    }

    public IdleMode idleMode() {
        return idleMode;
    }

    /** Меняет надпись кнопки в состоянии покоя: «Играть» или «Установить». */
    public void setIdleMode(IdleMode mode) {
        IdleMode next = mode == null ? IdleMode.PLAY : mode;
        if (next == idleMode) {
            return;
        }
        idleMode = next;
        rebuildIdleContent();
        if (state == State.IDLE) {
            showOnly(idleGroup);
        }
    }

    /** Текст, который кнопка показывает в состоянии покоя. */
    public String idleText() {
        return idleText;
    }

    public void setOnPlay(Runnable onPlay) {
        this.onPlay = onPlay;
    }

    public void setOnStop(Runnable onStop) {
        this.onStop = onStop;
    }

    public boolean isIdle() {
        return state == State.IDLE;
    }

    public boolean isRunning() {
        return state == State.RUNNING;
    }

    public boolean isBusy() {
        return state == State.BUSY || state == State.STOPPING;
    }

    public boolean isStopping() {
        return state == State.STOPPING;
    }

    public String stageText() {
        return stageLabel.getText();
    }

    public String detailText() {
        return detailLabel.getText();
    }

    public void setIdle() {
        state = State.IDLE;
        setCursor(Cursor.HAND);
        resetButtonSurface();
        showOnly(idleGroup);
        currentProgress = 0;
        progressFill.setWidth(0);
    }

    /** Включает режим прогресса и плавно устанавливает прогресс 0..1. */
    public void setBusy(String stage, double progress, String detail) {
        boolean entering = state != State.BUSY;
        state = State.BUSY;
        setCursor(Cursor.DEFAULT);
        resetButtonSurface();
        showOnly(comprehensiveOverlay);
        if (entering) {
            currentProgress = 0;
            progressFill.setWidth(0);
        }
        if (stage != null && !stage.isBlank()) {
            stageLabel.setText(stage);
        }
        detailLabel.setText(detail == null ? "" : detail);
        animateProgress(progress);
    }

    public void setStopping() {
        state = State.STOPPING;
        setCursor(Cursor.DEFAULT);
        resetButtonSurface();
        showOnly(comprehensiveOverlay);
        stageLabel.setText(Text.STOPPING_STAGE.tr());
        detailLabel.setText(Text.STOPPING_DETAIL.tr());
        animateProgress(1.0);
    }

    public void setRunning() {
        state = State.RUNNING;
        setCursor(Cursor.HAND);
        resetButtonSurface();
        showOnly(runningBox);
    }

    /** Сбрасывает подсветку наведения/нажатия (например, при смене состояния). */
    private void resetButtonSurface() {
        Motion.animateOpacity(hoverOverlay, 0.0, 140, Motion.EASE_OUT);
        Motion.animateOpacity(pressOverlay, 0.0, 140, Motion.EASE_OUT);
        Motion.animateShadow(shadow, 18, 5, 160, Motion.EASE_OUT);
        if (isHover() && (state == State.IDLE || state == State.RUNNING)) {
            Motion.animateOpacity(hoverOverlay, 1.0, 150, Motion.EASE_OUT);
        }
    }

    /** Показывает одну из групп содержимого с коротким проявлением. */
    private void showOnly(Node target) {
        for (Node group : new Node[]{idleGroup, runningBox, comprehensiveOverlay}) {
            if (group == target) {
                if (!group.isVisible()) {
                    group.setOpacity(0);
                    group.setVisible(true);
                    Motion.animateOpacity(group, 1.0, 160, Motion.EASE_OUT);
                }
            } else {
                group.setVisible(false);
                group.setOpacity(1);
            }
        }
    }

    private void animateProgress(double target) {
        double clamped = Math.max(0, Math.min(1, target));
        if (progressAnimation != null) {
            progressAnimation.stop();
        }
        progressAnimation = new Timeline(new KeyFrame(Duration.millis(280),
                new KeyValue(progressFill.widthProperty(), WIDTH * clamped, Interpolator.EASE_BOTH)));
        progressAnimation.play();
        currentProgress = clamped;
    }

    public double currentProgress() {
        return currentProgress;
    }

    private static LinearGradient idleFill() {
        return new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#1D8522")), new Stop(0.5, Color.web("#1B8020")),
                new Stop(1, Color.web("#197A1D")));
    }

    private static LinearGradient hoverFill() {
        return new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#22942A")), new Stop(1, Color.web("#1D8823")));
    }

    private static LinearGradient pressedFill() {
        return new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#176E1C")), new Stop(1, Color.web("#166A1A")));
    }
}
