package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.i18n.Text;
import javafx.geometry.Bounds;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.paint.Color;
import javafx.scene.paint.Paint;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.TextAlignment;
import javafx.scene.text.TextBoundsType;
import javafx.scene.transform.Scale;

/** Небольшие фабрики узлов, чтобы экраны оставались компактными и единообразными. */
public final class Ui {

    private Ui() {
    }

    /**
     * Текст, вписанный в точный прямоугольник по визуальным (чернильным) границам.
     * Нужен для пиксельного совпадения заголовков с макетом.
     */
    public static javafx.scene.text.Text fitted(String text, Theme.Weight weight, double baseSize,
                              double x, double y, double width, double height,
                              Color color) {
        return fitted(text, Theme.font(weight, baseSize), x, y, width, height, color);
    }

    public static javafx.scene.text.Text fitted(String text, Font baseFont, double x, double y, double width, double height,
                              Color color) {
        javafx.scene.text.Text node = new javafx.scene.text.Text(text);
        node.setFont(baseFont);
        node.setFill(color);
        node.setBoundsType(TextBoundsType.VISUAL);
        node.setX(0);
        node.setY(0);
        Bounds bounds = node.getLayoutBounds();
        double bw = Math.max(0.0001, bounds.getWidth());
        double bh = Math.max(0.0001, bounds.getHeight());
        double sx = width / bw;
        double sy = height / bh;
        node.getTransforms().add(new Scale(sx, sy, 0, 0));
        node.setLayoutX(x - bounds.getMinX() * sx);
        node.setLayoutY(y - bounds.getMinY() * sy);
        node.setMouseTransparent(true);
        return node;
    }

    /**
     * Текст, вписанный в прямоугольник с сохранением пропорций букв (уменьшается до
     * попадания в maxWidth × maxHeight и прижимается к левому верхнему углу).
     */
    public static javafx.scene.text.Text fittedUniform(String text, Theme.Weight weight, double baseSize,
                                     double x, double y, double maxWidth, double maxHeight,
                                     Color color) {
        javafx.scene.text.Text node = new javafx.scene.text.Text(text);
        node.setFont(Theme.font(weight, baseSize));
        node.setFill(color);
        node.setBoundsType(TextBoundsType.VISUAL);
        node.setX(0);
        node.setY(0);
        Bounds bounds = node.getLayoutBounds();
        double bw = Math.max(0.0001, bounds.getWidth());
        double bh = Math.max(0.0001, bounds.getHeight());
        double scale = Math.min(maxWidth / bw, maxHeight / bh);
        node.getTransforms().add(new Scale(scale, scale, 0, 0));
        node.setLayoutX(x - bounds.getMinX() * scale);
        node.setLayoutY(y - bounds.getMinY() * scale);
        node.setMouseTransparent(true);
        return node;
    }

    /** Текст без масштабирования, позиционируется по левому верхнему краю визуальных границ. */
    public static javafx.scene.text.Text inkText(String text, Theme.Weight weight, double size, Color color) {
        javafx.scene.text.Text node = new javafx.scene.text.Text(text);
        node.setFont(Theme.font(weight, size));
        node.setFill(color);
        node.setBoundsType(TextBoundsType.VISUAL);
        node.setX(0);
        node.setY(0);
        node.setMouseTransparent(true);
        return node;
    }

    public static Label label(String text, Theme.Weight weight, double size, Color color) {
        Label label = new Label(text);
        label.setFont(Theme.font(weight, size));
        label.setTextFill(color);
        label.setMouseTransparent(true);
        label.setPadding(javafx.geometry.Insets.EMPTY);
        return label;
    }

    public static Label wrappingLabel(String text, Theme.Weight weight, double size, Color color) {
        Label label = label(text, weight, size, color);
        label.setWrapText(true);
        label.setAlignment(Pos.TOP_LEFT);
        label.setTextAlignment(TextAlignment.LEFT);
        return label;
    }

    public static Rectangle rounded(double x, double y, double w, double h, double arc,
                                    Paint fill, Paint stroke, double strokeWidth) {
        Rectangle rect = new Rectangle(x, y, w, h);
        rect.setArcWidth(arc);
        rect.setArcHeight(arc);
        rect.setFill(fill);
        rect.setStroke(stroke);
        rect.setStrokeWidth(strokeWidth);
        if (fill == null) {
            rect.setFill(Color.TRANSPARENT);
        }
        return rect;
    }

    public static void hand(Node node) {
        node.setCursor(Cursor.HAND);
    }

    public static void mouseTransparentRecursive(Node node) {
        node.setMouseTransparent(true);
        if (node instanceof javafx.scene.Parent parent) {
            for (Node child : parent.getChildrenUnmodifiable()) {
                mouseTransparentRecursive(child);
            }
        }
    }

    public static String formatRam(int mb) {
        double gb = mb / 1024.0;
        String unit = Text.UNIT_GB.tr();
        if (Math.abs(gb - Math.rint(gb)) < 0.001) {
            return ((int) Math.rint(gb)) + " " + unit;
        }
        return String.format(java.util.Locale.ROOT, "%.1f ", gb) + unit;
    }
}
