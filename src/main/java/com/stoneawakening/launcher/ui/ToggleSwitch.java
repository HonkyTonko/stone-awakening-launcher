package com.stoneawakening.launcher.ui;

import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.Cursor;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

import java.util.function.Consumer;

/** Аккуратный переключатель в стиле лаунчера (зелёный трек + белый бегунок). */
public final class ToggleSwitch extends Pane {

    private static final double TRACK_W = 48;
    private static final double TRACK_H = 28;
    private static final double KNOB_R = 10.5;

    private final BooleanProperty selected = new SimpleBooleanProperty(false);
    private final Rectangle track;
    private final Circle knob;
    private final Timeline animation;
    private Consumer<Boolean> onToggle;
    private boolean locked = false;

    public ToggleSwitch() {
        this(false);
    }

    public ToggleSwitch(boolean initial) {
        setPrefSize(TRACK_W, TRACK_H);
        setMinSize(TRACK_W, TRACK_H);
        setMaxSize(TRACK_W, TRACK_H);
        setPickOnBounds(true);

        track = new Rectangle(0, 0, TRACK_W, TRACK_H);
        track.setArcWidth(TRACK_H);
        track.setArcHeight(TRACK_H);
        track.setMouseTransparent(true);

        knob = new Circle(TRACK_H / 2.0, TRACK_H / 2.0, KNOB_R, Color.WHITE);
        knob.setMouseTransparent(true);
        knob.setEffect(new javafx.scene.effect.DropShadow(4, 0, 1, Color.rgb(0, 0, 0, 0.22)));

        getChildren().addAll(track, knob);
        setCursor(Cursor.HAND);

        animation = new Timeline();
        selected.addListener((obs, oldV, newV) -> {
            animateKnob(newV, false);
            updateColors(newV, false);
        });
        selected.set(initial);
        applyImmediate(initial);

        setOnMouseClicked(e -> {
            if (!locked) {
                toggle();
                e.consume();
            }
        });
        setOnMouseEntered(e -> {
            if (!locked) {
                Motion.animateScale(this, 1.06, 150, Motion.EASE_OUT);
            }
        });
        setOnMouseExited(e -> {
            Motion.animateScale(this, locked ? 0.94 : 1.0, 180, Motion.EASE_OUT);
        });
        setOnMousePressed(e -> {
            if (!locked && e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                Motion.animateScale(this, 0.93, 70, Motion.EASE_OUT);
            }
        });
        setOnMouseReleased(e -> {
            if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                Motion.animateScale(this, locked ? 0.94 : (isHover() ? 1.06 : 1.0), 240, Motion.SPRING);
            }
        });
    }

    private void applyImmediate(boolean on) {
        animateKnob(on, true);
        updateColors(on, true);
    }

    private void animateKnob(boolean on, boolean immediate) {
        double target = on ? TRACK_W - TRACK_H / 2.0 : TRACK_H / 2.0;
        animation.stop();
        animation.getKeyFrames().clear();
        if (immediate) {
            knob.setCenterX(target);
            return;
        }
        animation.getKeyFrames().add(new KeyFrame(Duration.millis(140),
                new KeyValue(knob.centerXProperty(), target, Interpolator.EASE_BOTH)));
        animation.play();
    }

    private void updateColors(boolean on, boolean immediate) {
        Color target = on ? Theme.PLAY_GREEN : Color.web("#D6CCBD");
        if (immediate) {
            track.setFill(target);
        } else {
            Timeline colorAnim = new Timeline(new KeyFrame(Duration.millis(140),
                    new KeyValue(track.fillProperty(), target, Interpolator.EASE_BOTH)));
            colorAnim.play();
        }
    }

    public void toggle() {
        setSelected(!isSelected());
        if (onToggle != null) {
            onToggle.accept(isSelected());
        }
    }

    public boolean isSelected() {
        return selected.get();
    }

    /** Программная установка без вызова onToggle. */
    public void setSelected(boolean value) {
        selected.set(value);
    }

    public BooleanProperty selectedProperty() {
        return selected;
    }

    public void setOnToggle(Consumer<Boolean> onToggle) {
        this.onToggle = onToggle;
    }

    /** Блокировка переключателя (например, во время запуска игры). */
    public void setLocked(boolean locked) {
        this.locked = locked;
        setCursor(locked ? Cursor.DEFAULT : Cursor.HAND);
        Motion.animateOpacity(this, locked ? 0.55 : 1.0, 150, Motion.EASE_OUT);
        Motion.animateScale(this, locked ? 0.94 : 1.0, 160, Motion.EASE_OUT);
    }

    public void setTooltip(javafx.scene.control.Tooltip tooltip) {
        javafx.scene.control.Tooltip.install(this, tooltip);
    }

    public boolean isLocked() {
        return locked;
    }
}
