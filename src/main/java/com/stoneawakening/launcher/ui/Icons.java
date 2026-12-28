package com.stoneawakening.launcher.ui;

import javafx.scene.paint.Color;
import javafx.scene.shape.SVGPath;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.shape.StrokeLineJoin;
import javafx.scene.transform.Scale;
import javafx.scene.layout.Pane;

/** Векторные иконки в стиле макета (тонкие линии, скруглённые окончания). */
public final class Icons {

    private Icons() {
    }

    private static final double R = Math.PI / 180.0;

    public static Pane home(double w, double h, Color color) {
        return strokeIcon("M12 2.8 L3.1 10.5 V20.2 H9.2 V15 H14.8 V20.2 H20.9 V10.5 Z",
                24, 24, w, h, color, 2.05);
    }

    public static Pane layers(double w, double h, Color color) {
        return strokeIcon("M12 3.2 L21 8 L12 12.8 L3 8 Z M3 12.1 L12 16.9 L21 12.1 M3 16.3 L12 21.1 L21 16.3",
                24, 24, w, h, color, 2.05);
    }

    public static Pane shirt(double w, double h, Color color) {
        return strokeIcon("M8.3 3.8 L4 5.8 L2.2 10 L6.3 11.9 L7.2 11.2 V20 H16.8 V11.2 L17.7 11.9 L21.8 10 L20 5.8 L15.7 3.8 "
                        + "C14.9 6.3 9.1 6.3 8.3 3.8 Z",
                24, 24, w, h, color, 2.2);
    }

    public static Pane folder(double w, double h, Color color) {
        return strokeIcon("M2.5 6 C2.5 4.6 3.4 3.7 4.8 3.7 H9 L11.1 6 H19.2 C20.6 6 21.5 6.9 21.5 8.3 V17.2 "
                        + "C21.5 18.6 20.6 19.5 19.2 19.5 H4.8 C3.4 19.5 2.5 18.6 2.5 17.2 Z",
                24, 23, w, h, color, 2.0);
    }

    public static Pane gear(double w, double h, Color color) {
        return strokeIcon(gearPath(), 24, 24, w, h, color, 1.85);
    }

    private static String gearPath() {
        StringBuilder sb = new StringBuilder();
        int teeth = 8;
        double rOuter = 10.2;
        double rRoot = 7.3;
        double toothHalf = 10.5;
        double rootHalf = 15.8;
        boolean first = true;
        double startX = 0, startY = 0;
        for (int i = 0; i < teeth; i++) {
            double a = i * 45.0 - 90.0;
            double[][] pts = {
                    {rRoot, a - rootHalf},
                    {rOuter, a - toothHalf},
                    {rOuter, a + toothHalf},
                    {rRoot, a + rootHalf}
            };
            for (double[] pt : pts) {
                double x = 12 + pt[0] * Math.cos(pt[1] * R);
                double y = 12 + pt[0] * Math.sin(pt[1] * R);
                if (first) {
                    startX = x;
                    startY = y;
                    sb.append(String.format(java.util.Locale.ROOT, "M%.2f %.2f ", x, y));
                    first = false;
                } else {
                    sb.append(String.format(java.util.Locale.ROOT, "L%.2f %.2f ", x, y));
                }
            }
        }
        sb.append(String.format(java.util.Locale.ROOT, "Z M12 8.35 A3.65 3.65 0 1 0 12 15.65 A3.65 3.65 0 1 0 12 8.35 Z"));
        return sb.toString();
    }

    public static Pane play(double w, double h, Color color) {
        Pane pane = strokeIcon("M3.2 2.3 L21 14 L3.2 25.7 Z", 24, 28, w, h, color, 3.6);
        SVGPath path = (SVGPath) pane.getChildren().get(0);
        path.setFill(color);
        return pane;
    }

    /** Стрелка вниз в лоток — кнопка «Установить». */
    public static Pane download(double w, double h, Color color) {
        return strokeIcon("M12 3.2 V14.8 M6.6 9.8 L12 15.2 L17.4 9.8 M4 20.2 H20",
                24, 24, w, h, color, 2.5);
    }

    /** Стрелка вверх из лотка — зона перетаскивания скина. */
    public static Pane upload(double w, double h, Color color) {
        return strokeIcon("M12 15.6 V3.8 M6.4 9.4 L12 3.8 L17.6 9.4 M4 20.2 H20",
                24, 24, w, h, color, 2.2);
    }

    /** Логотип Discord (фирменный знак, заливка). */
    public static Pane discord(double w, double h, Color color) {
        return filledIcon("M20.317 4.3698a19.7913 19.7913 0 00-4.8851-1.5152.0741.0741 0 00-.0785.0371"
                        + "c-.211.3753-.4447.8648-.6083 1.2495-1.8447-.2762-3.68-.2762-5.4868 0"
                        + "-.1636-.3933-.4058-.8742-.6177-1.2495a.077.077 0 00-.0785-.037 19.7363 19.7363 0 00-4.8852 1.515"
                        + ".0699.0699 0 00-.0321.0277C.5334 9.0458-.319 13.5799.0992 18.0578a.0824.0824 0 00.0312.0561"
                        + "c2.0528 1.5076 4.0413 2.4228 5.9929 3.0294a.0777.0777 0 00.0842-.0276c.4616-.6304.8731-1.2952 1.226-1.9942"
                        + "a.076.076 0 00-.0416-.1057c-.6528-.2476-1.2743-.5495-1.8722-.8923a.077.077 0 01-.0076-.1277"
                        + "c.1258-.0943.2517-.1923.3718-.2914a.0743.0743 0 01.0776-.0105c3.9278 1.7933 8.18 1.7933 12.0614 0"
                        + "a.0739.0739 0 01.0785.0095c.1202.099.246.1981.3728.2924a.077.077 0 01-.0066.1276 12.2986 12.2986 0 01-1.873.8914"
                        + ".0766.0766 0 00-.0407.1067c.3604.698.7719 1.3628 1.225 1.9932a.076.076 0 00.0842.0286"
                        + "c1.961-.6067 3.9495-1.5219 6.0023-3.0294a.077.077 0 00.0313-.0552c.5004-5.177-.8382-9.6739-3.5485-13.6604"
                        + "a.061.061 0 00-.0312-.0286zM8.02 15.3312c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9555-2.4189 2.157-2.4189"
                        + " 1.2108 0 2.1757 1.0952 2.1568 2.419 0 1.3332-.9555 2.4189-2.1569 2.4189zm7.9748 0"
                        + "c-1.1825 0-2.1569-1.0857-2.1569-2.419 0-1.3332.9554-2.4189 2.1569-2.4189 1.2108 0 2.1757 1.0952 2.1568 2.419"
                        + " 0 1.3332-.946 2.4189-2.1568 2.4189Z",
                24, 24, w, h, color);
    }

    /** Логотип Telegram (бумажный самолётик, заливка). */
    public static Pane telegram(double w, double h, Color color) {
        return filledIcon("M11.944 0A12 12 0 0 0 0 12a12 12 0 0 0 12 12 12 12 0 0 0 12-12A12 12 0 0 0 12 0a12 12 0 0 0-.056 0z"
                        + "m4.962 7.224c.1-.002.321.023.465.14a.506.506 0 0 1 .171.325c.016.093.036.306.02.472"
                        + "-.18 1.898-.962 6.502-1.36 8.627-.168.9-.499 1.201-.82 1.23-.696.065-1.225-.46-1.9-.902"
                        + "-1.056-.693-1.653-1.124-2.678-1.8-1.185-.78-.417-1.21.258-1.91.177-.184 3.247-2.977 3.307-3.23"
                        + ".007-.032.014-.15-.056-.212s-.174-.041-.249-.024c-.106.024-1.793 1.14-5.061 3.345"
                        + "-.48.33-.913.49-1.302.48-.428-.008-1.252-.241-1.865-.44-.752-.245-1.349-.374-1.297-.789"
                        + ".027-.216.325-.437.893-.663 3.498-1.524 5.83-2.529 6.998-3.014 3.332-1.386 4.025-1.627 4.476-1.635z",
                24, 24, w, h, color);
    }

    /** Залитая SVG-иконка (фирменные знаки) с масштабированием из viewBox. */
    public static Pane filledIcon(String pathData, double viewW, double viewH,
                                  double targetW, double targetH, Color color) {
        SVGPath path = new SVGPath();
        path.setContent(pathData);
        path.setFill(color);
        path.setStroke(null);
        double sx = targetW / viewW;
        double sy = targetH / viewH;
        path.getTransforms().add(new Scale(sx, sy, 0, 0));
        path.setMouseTransparent(true);
        Pane pane = new Pane(path);
        pane.setPrefSize(targetW, targetH);
        pane.setMinSize(targetW, targetH);
        pane.setMaxSize(targetW, targetH);
        pane.setPickOnBounds(false);
        pane.setMouseTransparent(true);
        return pane;
    }

    public static Pane chevronDown(double w, double h, Color color, double stroke) {
        return strokeIcon("M1.5 1.7 L8 8.5 L14.5 1.7", 16, 10, w, h, color, stroke);
    }

    public static Pane chevronDownSmall(double w, double h, Color color) {
        return chevronDown(w, h, color, 3.2);
    }

    public static Pane arrowUp(double w, double h, Color color) {
        return strokeIcon("M12 20 V4.6 M5.2 11.3 L12 4.3 L18.8 11.3", 24, 24, w, h, color, 2.8);
    }

    public static Pane search(double w, double h, Color color) {
        return strokeIcon("M10.3 2.5 A7.8 7.8 0 1 0 10.31 2.5 M16.2 16.2 L21.2 21.2", 24, 24, w, h, color, 2.2);
    }

    public static Pane refresh(double w, double h, Color color) {
        return strokeIcon("M20 12 A8 8 0 1 1 17.6 6.2 M17.8 2.8 V6.6 H14 M4 12 A8 8 0 0 1 6.4 6.2",
                24, 24, w, h, color, 2.1);
    }

    public static Pane check(double w, double h, Color color) {
        return strokeIcon("M4 12.5 L9.5 18 L20 5.5", 24, 24, w, h, color, 2.8);
    }

    public static Pane close(double w, double h, Color color) {
        return strokeIcon("M6 6 L18 18 M18 6 L6 18", 24, 24, w, h, color, 2.4);
    }

    public static Pane alert(double w, double h, Color color) {
        return strokeIcon("M12 3 L22 20.5 H2 Z M12 9.2 V14.4 M12 17.1 V17.4", 24, 24, w, h, color, 2.0);
    }

    public static Pane lock(double w, double h, Color color) {
        return strokeIcon("M6.5 10.5 V7.5 A5.5 5.5 0 0 1 17.5 7.5 V10.5 M5 10.5 H19 V20.5 H5 Z",
                24, 24, w, h, color, 2.0);
    }

    public static Pane info(double w, double h, Color color) {
        return strokeIcon("M12 2.6 A9.4 9.4 0 1 0 12.01 2.6 M12 10.5 V17 M12 7.1 V7.4", 24, 24, w, h, color, 2.0);
    }

    public static Pane user(double w, double h, Color color) {
        return strokeIcon("M12 12 A4.2 4.2 0 1 0 12 3.6 A4.2 4.2 0 1 0 12 12 M4.2 20.6 C5.2 16.8 8 14.8 12 14.8 C16 14.8 18.8 16.8 19.8 20.6",
                24, 24, w, h, color, 2.0);
    }

    /** Открытый глаз — показать пароль. */
    public static Pane eye(double w, double h, Color color) {
        return strokeIcon("M2.1 12 C4.9 7.3 8.3 4.9 12 4.9 C15.7 4.9 19.1 7.3 21.9 12 "
                        + "C19.1 16.7 15.7 19.1 12 19.1 C8.3 19.1 4.9 16.7 2.1 12 Z "
                        + "M12 8.4 A3.6 3.6 0 1 0 12.01 8.4",
                24, 24, w, h, color, 1.9);
    }

    /** Перечёркнутый глаз — скрыть пароль. */
    public static Pane eyeOff(double w, double h, Color color) {
        return strokeIcon("M2.1 12 C4.9 7.3 8.3 4.9 12 4.9 C15.7 4.9 19.1 7.3 21.9 12 "
                        + "C19.1 16.7 15.7 19.1 12 19.1 C8.3 19.1 4.9 16.7 2.1 12 Z "
                        + "M12 8.4 A3.6 3.6 0 1 0 12.01 8.4 M4.3 4.3 L19.7 19.7",
                24, 24, w, h, color, 1.9);
    }

    /** SVG-иконка: контур (или заливка) с масштабированием из системы координат viewBox. */
    public static Pane strokeIcon(String pathData, double viewW, double viewH,
                                  double targetW, double targetH, Color color, double strokeUnits) {
        SVGPath path = new SVGPath();
        path.setContent(pathData);
        path.setFill(null);
        path.setStroke(color);
        path.setStrokeWidth(strokeUnits);
        path.setStrokeLineCap(StrokeLineCap.ROUND);
        path.setStrokeLineJoin(StrokeLineJoin.ROUND);
        double sx = targetW / viewW;
        double sy = targetH / viewH;
        path.getTransforms().add(new Scale(sx, sy, 0, 0));
        path.setMouseTransparent(true);
        Pane pane = new Pane(path);
        pane.setPrefSize(targetW, targetH);
        pane.setMinSize(targetW, targetH);
        pane.setMaxSize(targetW, targetH);
        pane.setPickOnBounds(false);
        pane.setMouseTransparent(true);
        return pane;
    }
}
