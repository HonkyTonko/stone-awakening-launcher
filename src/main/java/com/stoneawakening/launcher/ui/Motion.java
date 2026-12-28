package com.stoneawakening.launcher.ui;

import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.scene.Node;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.MouseButton;
import javafx.scene.paint.Color;
import javafx.scene.shape.Shape;
import javafx.util.Duration;

/**
 * Небольшая библиотека плавных анимаций интерфейса: наведение, нажатие, появление
 * элементов и смена цветов. Все движения короткие (90–320 мс) и используют общие
 * кривые ускорения, чтобы интерфейс ощущался единым.
 */
public final class Motion {

    private Motion() {
    }

    /** Быстрое начало, мягкое торможение — для появления и наведения. */
    public static final Interpolator EASE_OUT = Interpolator.SPLINE(0.22, 1.0, 0.36, 1.0);
    /** Плавное начало и торможение — для перемещений между состояниями. */
    public static final Interpolator EASE_IN_OUT = Interpolator.SPLINE(0.45, 0.0, 0.2, 1.0);
    /**
     * С лёгким перелётом (~3%) в конце движения — для отпускания кнопки и появления плиток.
     * SPLINE не допускает контрольные точки вне [0,1], поэтому используется easeOutBack.
     */
    public static final Interpolator SPRING = new Interpolator() {
        @Override
        protected double curve(double t) {
            double c1 = 0.85;
            double c3 = c1 + 1.0;
            double u = t - 1.0;
            return 1.0 + c3 * u * u * u + c1 * u * u;
        }
    };

    private static final String KEY_SCALE = "sa.motion.scale";
    private static final String KEY_OPACITY = "sa.motion.opacity";
    private static final String KEY_TRANSLATE = "sa.motion.translate";
    private static final String KEY_ROTATE = "sa.motion.rotate";

    // ------------------------------------------------------------------
    // Наведение и нажатие
    // ------------------------------------------------------------------

    /** Стандартная реакция кнопки: лёгкое увеличение при наведении и сжатие при нажатии. */
    public static void pressable(Node node) {
        pressable(node, 1.025, 0.965);
    }

    /**
     * Плавно масштабирует узел при наведении/нажатии (вокруг центра).
     * Не использует scaleX/scaleY узла в других целях.
     */
    public static void pressable(Node node, double hoverScale, double pressScale) {
        if (node == null) {
            return;
        }
        boolean[] hovered = {false};
        boolean[] pressed = {false};
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_ENTERED, e -> {
            hovered[0] = true;
            if (!pressed[0] && !node.isDisabled()) {
                animateScale(node, hoverScale, 150, EASE_OUT);
            }
        });
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_EXITED, e -> {
            hovered[0] = false;
            if (!pressed[0]) {
                animateScale(node, 1.0, 200, EASE_OUT);
            }
        });
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.PRIMARY && !node.isDisabled()) {
                pressed[0] = true;
                animateScale(node, pressScale, 85, EASE_OUT);
            }
        });
        node.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_RELEASED, e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                pressed[0] = false;
                double target = hovered[0] && !node.isDisabled() ? hoverScale : 1.0;
                animateScale(node, target, 240, SPRING);
            }
        });
        node.disabledProperty().addListener((obs, was, disabled) -> {
            if (disabled) {
                hovered[0] = false;
                pressed[0] = false;
                animateScale(node, 1.0, 120, EASE_OUT);
            }
        });
    }

    /** Анимирует масштаб узла по обеим осям. */
    public static void animateScale(Node node, double target, double millis, Interpolator easing) {
        stop(node, KEY_SCALE);
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(node.scaleXProperty(), target, easing),
                new KeyValue(node.scaleYProperty(), target, easing)));
        node.getProperties().put(KEY_SCALE, timeline);
        timeline.play();
    }

    // ------------------------------------------------------------------
    // Прозрачность и появление
    // ------------------------------------------------------------------

    /** Плавно меняет прозрачность узла. */
    public static void animateOpacity(Node node, double target, double millis, Interpolator easing) {
        stop(node, KEY_OPACITY);
        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setToValue(target);
        fade.setInterpolator(easing);
        node.getProperties().put(KEY_OPACITY, fade);
        fade.play();
    }

    /** Плавно смещает узел в точку (x, y) относительно его раскладки. */
    public static void animateTranslate(Node node, double x, double y, double millis, Interpolator easing) {
        stop(node, KEY_TRANSLATE);
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(node.translateXProperty(), x, easing),
                new KeyValue(node.translateYProperty(), y, easing)));
        node.getProperties().put(KEY_TRANSLATE, timeline);
        timeline.play();
    }

    /** Плавно поворачивает узел до заданного угла (градусы). */
    public static void animateRotate(Node node, double targetDegrees, double millis, Interpolator easing) {
        stop(node, KEY_ROTATE);
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(node.rotateProperty(), targetDegrees, easing)));
        node.getProperties().put(KEY_ROTATE, timeline);
        timeline.play();
    }

    /**
     * Появление узла: плавное проявление и подъезд из смещения (dx, dy) в ноль.
     * Узел становится видимым сразу; стартовые opacity/translate выставляются здесь.
     */
    public static ParallelTransition reveal(Node node, double dx, double dy, double millis, double delayMs) {
        node.setVisible(true);
        node.setOpacity(0);
        if (dx != 0) {
            node.setTranslateX(dx);
        }
        if (dy != 0) {
            node.setTranslateY(dy);
        }
        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.setDelay(Duration.millis(delayMs));
        fade.setInterpolator(EASE_OUT);
        ParallelTransition transition = new ParallelTransition(fade);
        if (dx != 0 || dy != 0) {
            TranslateTransition slide = new TranslateTransition(Duration.millis(millis + 70), node);
            slide.setToX(0);
            slide.setToY(0);
            slide.setDelay(Duration.millis(delayMs));
            slide.setInterpolator(EASE_OUT);
            transition.getChildren().add(slide);
        }
        return transition;
    }

    /** Уход узла: плавное растворение со смещением; по завершении вызывается onFinished. */
    public static ParallelTransition fadeAway(Node node, double dx, double dy, double millis, Runnable onFinished) {
        FadeTransition fade = new FadeTransition(Duration.millis(millis), node);
        fade.setToValue(0);
        fade.setInterpolator(EASE_OUT);
        ParallelTransition transition = new ParallelTransition(fade);
        if (dx != 0 || dy != 0) {
            TranslateTransition slide = new TranslateTransition(Duration.millis(millis), node);
            slide.setToX(dx);
            slide.setToY(dy);
            slide.setInterpolator(EASE_OUT);
            transition.getChildren().add(slide);
        }
        if (onFinished != null) {
            transition.setOnFinished(e -> onFinished.run());
        }
        return transition;
    }

    // ------------------------------------------------------------------
    // Цвета и тени
    // ------------------------------------------------------------------

    /** Плавно меняет цвет заливки фигуры. */
    public static void animateFill(Shape shape, Color target, double millis, Interpolator easing) {
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(shape.fillProperty(), target, easing)));
        timeline.play();
    }

    /** Плавно меняет цвет обводки фигуры. */
    public static void animateStroke(Shape shape, Color target, double millis, Interpolator easing) {
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(shape.strokeProperty(), target, easing)));
        timeline.play();
    }

    /** Плавно меняет радиус и вертикальное смещение тени (эффект приподнятия). */
    public static void animateShadow(DropShadow shadow, double radius, double offsetY, double millis,
                                     Interpolator easing) {
        Timeline timeline = new Timeline(new KeyFrame(Duration.millis(millis),
                new KeyValue(shadow.radiusProperty(), radius, easing),
                new KeyValue(shadow.offsetYProperty(), offsetY, easing)));
        timeline.play();
    }

    private static void stop(Node node, String key) {
        Object old = node.getProperties().get(key);
        if (old instanceof javafx.animation.Animation animation) {
            animation.stop();
        }
    }
}
