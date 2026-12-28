package com.stoneawakening.launcher.ui;

import javafx.scene.Cursor;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;

/** Кнопки окна в правом верхнем углу: свернуть, развернуть, закрыть. */
public final class WindowControls extends Pane {

    public WindowControls(Runnable onMinimize, Runnable onMaximize, Runnable onClose) {
        setPrefSize(1662, 64);
        setMinSize(1662, 64);
        setMaxSize(1662, 64);
        setLayoutX(0);
        setLayoutY(0);
        setPickOnBounds(false);

        IconButton minimize = new IconButton(1477, 10, 50, 46, () -> buildMinus(), false);
        minimize.setOnAction(onMinimize);

        IconButton maximize = new IconButton(1535, 12, 50, 46, () -> buildSquare(), false);
        maximize.setOnAction(onMaximize);

        IconButton close = new IconButton(1594, 10, 50, 46, () -> buildClose(), true);
        close.setOnAction(onClose);

        getChildren().addAll(minimize, maximize, close);
    }

    private static Pane buildMinus() {
        Line line = new Line(17.6, 22.4, 32.2, 22.4);
        line.setStroke(Theme.DARK_GREEN);
        line.setStrokeWidth(3.2);
        line.setStrokeLineCap(StrokeLineCap.ROUND);
        line.setMouseTransparent(true);
        Pane pane = new Pane(line);
        pane.setMouseTransparent(true);
        pane.setPrefSize(50, 46);
        return pane;
    }

    private static Pane buildSquare() {
        Rectangle rect = new Rectangle(16.5, 11.6, 17.8, 17.8);
        rect.setArcWidth(5.4);
        rect.setArcHeight(5.4);
        rect.setFill(null);
        rect.setStroke(Theme.DARK_GREEN);
        rect.setStrokeWidth(3.2);
        rect.setStrokeLineJoin(javafx.scene.shape.StrokeLineJoin.ROUND);
        rect.setMouseTransparent(true);
        Pane pane = new Pane(rect);
        pane.setMouseTransparent(true);
        pane.setPrefSize(50, 46);
        return pane;
    }

    private static Pane buildClose() {
        Line a = new Line(18.1, 15.3, 33.3, 30.5);
        Line b = new Line(33.3, 15.3, 18.1, 30.5);
        for (Line line : new Line[]{a, b}) {
            line.setStroke(Theme.DARK_GREEN);
            line.setStrokeWidth(3.25);
            line.setStrokeLineCap(StrokeLineCap.ROUND);
            line.setMouseTransparent(true);
        }
        Pane pane = new Pane(a, b);
        pane.setMouseTransparent(true);
        pane.setPrefSize(50, 46);
        return pane;
    }

    private static final class IconButton extends Pane {
        private final Pane icon;
        private final Rectangle hoverBg;
        private final boolean danger;
        private Runnable action;

        IconButton(double x, double y, double w, double h, java.util.function.Supplier<Pane> iconFactory, boolean danger) {
            this.danger = danger;
            setLayoutX(x);
            setLayoutY(y);
            setPrefSize(w, h);
            setMinSize(w, h);
            setMaxSize(w, h);
            setPickOnBounds(true);
            setCursor(Cursor.HAND);
            getProperties().put("noDrag", Boolean.TRUE);

            hoverBg = new Rectangle(1, 1, w - 2, h - 2);
            hoverBg.setArcWidth(14);
            hoverBg.setArcHeight(14);
            hoverBg.setFill(danger ? Color.web("#F7DED6") : Color.web("#E9F2DC"));
            hoverBg.setOpacity(0);
            hoverBg.setMouseTransparent(true);

            icon = iconFactory.get();
            icon.setLayoutX(0);
            icon.setLayoutY(0);

            getChildren().addAll(hoverBg, icon);

            setOnMouseEntered(e -> {
                Motion.animateOpacity(hoverBg, 1.0, 140, Motion.EASE_OUT);
                Motion.animateScale(icon, 1.06, 150, Motion.EASE_OUT);
            });
            setOnMouseExited(e -> {
                Motion.animateOpacity(hoverBg, 0.0, 170, Motion.EASE_OUT);
                Motion.animateScale(icon, 1.0, 180, Motion.EASE_OUT);
            });
            setOnMousePressed(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    Motion.animateScale(icon, 0.86, 70, Motion.EASE_OUT);
                }
            });
            setOnMouseReleased(e -> {
                if (e.getButton() == javafx.scene.input.MouseButton.PRIMARY) {
                    Motion.animateScale(icon, isHover() ? 1.06 : 1.0, 230, Motion.SPRING);
                }
            });
            setOnMouseClicked(e -> {
                if (action != null) {
                    action.run();
                }
                e.consume();
            });
        }

        void setOnAction(Runnable action) {
            this.action = action;
        }
    }
}
