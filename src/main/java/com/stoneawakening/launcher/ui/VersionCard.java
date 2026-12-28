package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import javafx.animation.TranslateTransition;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * Карточка выбранной сборки: иконка блока травы, название, подпись и стрелка.
 * Наведение не меняет цвет карточки; клик по карточке (в том числе по стрелке) открывает настройки.
 */
public final class VersionCard extends Pane {

    public static final double WIDTH = 543;
    public static final double HEIGHT = 125;

    private static final LinearGradient FILL_NORMAL = new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
            new Stop(0, Color.rgb(255, 250, 242, 0.72)),
            new Stop(1, Color.rgb(255, 247, 236, 0.56)));

    private final Node chevron;
    private final TranslateTransition chevronNudge;

    public VersionCard(Runnable onClick) {
        setId("version-card");
        setPrefSize(WIDTH, HEIGHT);
        setMinSize(WIDTH, HEIGHT);
        setMaxSize(WIDTH, HEIGHT);
        setPickOnBounds(true);
        setCursor(Cursor.HAND);
        getProperties().put("noDrag", Boolean.TRUE);

        Rectangle borderRect = new Rectangle(1.2, 1.2, WIDTH - 2.4, HEIGHT - 2.4);
        borderRect.setArcWidth(46);
        borderRect.setArcHeight(46);
        borderRect.setFill(FILL_NORMAL);
        borderRect.setStroke(Theme.BORDER);
        borderRect.setStrokeWidth(2.2);
        borderRect.setEffect(new DropShadow(16, 0, 5, Color.rgb(120, 85, 45, 0.09)));
        borderRect.setMouseTransparent(true);

        ImageView grass = loadGrass();
        if (grass != null) {
            grass.setX(19);
            grass.setY(15);
            grass.setMouseTransparent(true);
        }

        // Крупное название загрузчика «NeoForge», под ним — заметно более мелкая версия «1.21.1».
        var title = Ui.fittedUniform(AppConfig.DISPLAY_VERSION_TITLE, Theme.Weight.EXTRABOLD, 40,
                138.2, 25.5, 223.2, 35.2, Color.web("#0A4A17"));
        var subtitle = Ui.fittedUniform(AppConfig.DISPLAY_VERSION_SUBTITLE, Theme.Weight.MEDIUM, 24,
                139.4, 77.4, 310, 17.0, Theme.MUTED);

        chevron = Icons.chevronDown(25, 15.0, Theme.DARK_GREEN, 3.0);
        chevron.setId("version-card-chevron");
        chevron.relocate(487, 56.2);

        chevronNudge = new TranslateTransition(Duration.millis(180), chevron);
        chevronNudge.setInterpolator(Motion.EASE_OUT);

        getChildren().add(borderRect);
        if (grass != null) {
            getChildren().add(grass);
        }
        getChildren().addAll(title, subtitle, chevron);

        Motion.pressable(this, 1.014, 0.985);

        // Цвет и заливка карточки при наведении не меняются: лёгкое движение стрелки вниз
        // лишь подсказывает, что по карточке можно нажать.
        setOnMouseEntered(e -> {
            chevronNudge.stop();
            chevronNudge.setToY(3.5);
            chevronNudge.playFromStart();
        });
        setOnMouseExited(e -> {
            chevronNudge.stop();
            chevronNudge.setToY(0);
            chevronNudge.playFromStart();
        });
        setOnMouseClicked(e -> {
            if (onClick != null) {
                onClick.run();
            }
            e.consume();
        });
    }

    private static ImageView loadGrass() {
        try (var in = VersionCard.class.getResourceAsStream("/assets/ui/grass_block.png")) {
            if (in == null) {
                return null;
            }
            ImageView view = new ImageView(new Image(in));
            view.setFitWidth(92);
            view.setFitHeight(96);
            view.setPreserveRatio(false);
            view.setSmooth(true);
            return view;
        } catch (Exception e) {
            return null;
        }
    }
}
