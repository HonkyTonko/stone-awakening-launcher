package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.service.SkinImages;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.stage.FileChooser;
import javafx.stage.Window;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

/**
 * Вкладка «Скины»: одна крупная карточка-зона, в которую перетаскивают PNG-файл скина
 * (или нажимают на неё и выбирают файл). Превью и голова в меню сразу обновляются.
 * Панель занимает левую кремовую колонку (543 px), как карточка сборки и форма входа.
 */
public final class SkinsView extends Pane {

    private static final double COL_X = 164;
    private static final double COL_Y = 258;
    private static final double COL_W = 543;
    private static final double COL_H = 646;
    private static final double TILE_SIZE = 232;
    private static final double PREVIEW_SIZE = 160;

    private final LauncherRoot root;
    private final LauncherContext ctx;

    private final Pane dropZone;
    private final Rectangle hoverTint;
    private final Rectangle dragTint;
    private final StackPane uploadBadge;
    private final StackPane previewBox;
    private final Label previewCaption;
    private boolean dragHover;

    public SkinsView(LauncherRoot root, LauncherContext ctx) {
        this.root = root;
        this.ctx = ctx;
        setPrefSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMinSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMaxSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setPickOnBounds(false);

        var title = Ui.fittedUniform(Text.SKINS_TITLE.tr(), Theme.Weight.EXTRABOLD, 68, 168, 138, 430, 58,
                Theme.DARK_GREEN);
        var subtitle = Ui.label(Text.SKINS_SUBTITLE.tr(),
                Theme.Weight.REGULAR, 18, Theme.MUTED);
        subtitle.relocate(170, 208);

        // ---------- Карточка-зона перетаскивания ----------
        dropZone = new Pane();
        dropZone.setPrefSize(COL_W, COL_H);
        dropZone.setMinSize(COL_W, COL_H);
        dropZone.setMaxSize(COL_W, COL_H);
        dropZone.relocate(COL_X, COL_Y);
        dropZone.setPickOnBounds(true);
        dropZone.setCursor(Cursor.HAND);
        dropZone.getProperties().put("noDrag", Boolean.TRUE);
        dropZone.setId("skins-drop-zone");

        Rectangle cardBg = cardShape(Theme.CARD_FILL, Color.web("#D3BFA4"), 2.2);
        cardBg.setEffect(new DropShadow(18, 0, 6, Color.rgb(95, 65, 30, 0.10)));
        hoverTint = cardShape(Color.web("#FFFDF8"), Theme.BORDER_STRONG, 2.2);
        hoverTint.setOpacity(0);
        dragTint = cardShape(Color.web("#EFF7E5"), Theme.PLAY_GREEN, 2.6);
        dragTint.setOpacity(0);

        // Превью скина в мягкой плитке
        StackPane previewTile = new StackPane();
        previewTile.setPrefSize(TILE_SIZE, TILE_SIZE);
        previewTile.setMinSize(TILE_SIZE, TILE_SIZE);
        previewTile.setMaxSize(TILE_SIZE, TILE_SIZE);
        previewTile.setMouseTransparent(true);
        Rectangle tileBg = Ui.rounded(0, 0, TILE_SIZE, TILE_SIZE, 36,
                new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                        new Stop(0, Color.web("#FFFCF6")),
                        new Stop(1, Color.web("#F8EEDF"))),
                Color.web("#E6D6C2"), 1.6);
        tileBg.setEffect(new DropShadow(10, 0, 4, Color.rgb(90, 60, 25, 0.08)));
        tileBg.setMouseTransparent(true);

        previewBox = new StackPane();
        previewBox.setPrefSize(PREVIEW_SIZE, PREVIEW_SIZE);
        previewBox.setMinSize(PREVIEW_SIZE, PREVIEW_SIZE);
        previewBox.setMaxSize(PREVIEW_SIZE, PREVIEW_SIZE);
        previewBox.setMouseTransparent(true);
        previewTile.getChildren().addAll(tileBg, previewBox);

        previewCaption = new Label(Text.SKINS_CAPTION_DEFAULT.tr());
        previewCaption.setFont(Theme.font(Theme.Weight.BOLD, 17));
        previewCaption.setTextFill(Theme.DARK_GREEN);
        previewCaption.setAlignment(Pos.CENTER);

        // Значок загрузки и подсказки внутри зоны
        uploadBadge = new StackPane();
        uploadBadge.setPrefSize(68, 68);
        uploadBadge.setMinSize(68, 68);
        uploadBadge.setMaxSize(68, 68);
        uploadBadge.setMouseTransparent(true);
        Circle badgeBg = new Circle(34, Theme.TILE_GREEN);
        badgeBg.setEffect(new DropShadow(8, 0, 3, Color.rgb(60, 100, 30, 0.18)));
        uploadBadge.getChildren().addAll(badgeBg, Icons.upload(30, 30, Theme.DARK_GREEN));

        Label mainText = Ui.label(Text.SKINS_DROP_MAIN.tr(), Theme.Weight.BOLD, 24, Theme.DARK_GREEN);
        mainText.setAlignment(Pos.CENTER);
        Label subText = Ui.label(Text.SKINS_DROP_SUB.tr(), Theme.Weight.MEDIUM, 15, Theme.MUTED);
        subText.setAlignment(Pos.CENTER);
        Label noteText = Ui.label(Text.SKINS_DROP_NOTE.tr(), Theme.Weight.REGULAR, 12.5, Theme.MUTED);
        noteText.setAlignment(Pos.CENTER);

        VBox content = new VBox();
        content.setPrefSize(COL_W, COL_H);
        content.setMinSize(COL_W, COL_H);
        content.setMaxSize(COL_W, COL_H);
        content.setAlignment(Pos.CENTER);
        content.setPickOnBounds(false);
        content.getChildren().addAll(previewTile, previewCaption, uploadBadge, mainText, subText, noteText);
        VBox.setMargin(previewCaption, new Insets(14, 0, 0, 0));
        VBox.setMargin(uploadBadge, new Insets(26, 0, 0, 0));
        VBox.setMargin(mainText, new Insets(16, 0, 0, 0));
        VBox.setMargin(subText, new Insets(2, 0, 0, 0));
        VBox.setMargin(noteText, new Insets(10, 0, 0, 0));

        dropZone.getChildren().addAll(cardBg, hoverTint, dragTint, content);

        // Клик по карточке открывает выбор файла, перетаскивание PNG применяет скин сразу.
        dropZone.setOnMouseEntered(e -> Motion.animateOpacity(hoverTint, 1.0, 170, Motion.EASE_OUT));
        dropZone.setOnMouseExited(e -> Motion.animateOpacity(hoverTint, 0.0, 190, Motion.EASE_OUT));
        dropZone.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                chooseLocalSkin();
            }
            e.consume();
        });
        dropZone.setOnDragEntered(e -> {
            if (hasPngFile(e.getDragboard())) {
                setDragHover(true);
            }
            e.consume();
        });
        dropZone.setOnDragOver(e -> {
            if (hasPngFile(e.getDragboard())) {
                e.acceptTransferModes(TransferMode.COPY);
                setDragHover(true);
            } else {
                setDragHover(false);
            }
            e.consume();
        });
        dropZone.setOnDragExited(e -> {
            setDragHover(false);
            e.consume();
        });
        dropZone.setOnDragDropped(e -> {
            boolean applied = false;
            Dragboard db = e.getDragboard();
            if (db != null && db.hasFiles()) {
                for (File file : db.getFiles()) {
                    if (isSkinFile(file)) {
                        applySkinFile(file.toPath());
                        applied = true;
                        break;
                    }
                }
            }
            e.setDropCompleted(applied);
            setDragHover(false);
            e.consume();
        });

        getChildren().addAll(title, subtitle, dropZone);
    }

    /** Прямоугольник карточки с пунктирной обводкой. */
    private static Rectangle cardShape(Color fill, Color stroke, double strokeWidth) {
        Rectangle rect = Ui.rounded(1.2, 1.2, COL_W - 2.4, COL_H - 2.4, 46, fill, stroke, strokeWidth);
        rect.getStrokeDashArray().setAll(12.0, 9.0);
        rect.setStrokeLineCap(StrokeLineCap.ROUND);
        rect.setMouseTransparent(true);
        return rect;
    }

    /** Подсветка зоны, когда над ней находится перетаскиваемый PNG-файл. */
    private void setDragHover(boolean on) {
        if (dragHover == on) {
            return;
        }
        dragHover = on;
        Motion.animateOpacity(dragTint, on ? 1.0 : 0.0, on ? 130 : 180, Motion.EASE_OUT);
        Motion.animateOpacity(hoverTint, on ? 0.0 : (dropZone.isHover() ? 1.0 : 0.0), 150, Motion.EASE_OUT);
        Motion.animateScale(uploadBadge, on ? 1.12 : 1.0, on ? 170 : 200,
                on ? Motion.EASE_OUT : Motion.SPRING);
    }

    /** Открывает выбор PNG-файла скина и применяет его локально. */
    private void chooseLocalSkin() {
        FileChooser chooser = new FileChooser();
        chooser.setTitle(Text.SKINS_CHOOSER_TITLE.tr());
        chooser.getExtensionFilters().add(
                new FileChooser.ExtensionFilter(Text.SKINS_CHOOSER_FILTER.tr(), "*.png"));
        File home = new File(System.getProperty("user.home", "."));
        if (home.isDirectory()) {
            chooser.setInitialDirectory(home);
        }
        Window owner = getScene() == null ? null : getScene().getWindow();
        File selected = chooser.showOpenDialog(owner);
        if (selected != null) {
            applySkinFile(selected.toPath());
        }
    }

    /** Применяет локальный PNG-скин, обновляет превью, голову в меню и показывает тост. */
    void applySkinFile(Path file) {
        if (file == null) {
            return;
        }
        try {
            ctx.accountService.applyLocalSkin(file);
            root.onSkinCacheUpdated();
            root.showToast(Text.SKINS_APPLIED.tr(file.getFileName()));
        } catch (IllegalArgumentException | IOException e) {
            root.showToast(Text.SKINS_APPLY_FAILED.tr(e.getMessage()));
        }
    }

    private static boolean hasPngFile(Dragboard db) {
        if (db == null || !db.hasFiles()) {
            return false;
        }
        for (File file : db.getFiles()) {
            if (isSkinFile(file)) {
                return true;
            }
        }
        return false;
    }

    /** true, если файл существует и это PNG (расширение .png, регистр не важен). */
    static boolean isSkinFile(File file) {
        return file != null && file.isFile()
                && file.getName().toLowerCase(Locale.ROOT).endsWith(".png");
    }

    /** Обновляет экран, только если он сейчас открыт. */
    public void refreshIfVisible(Account account) {
        if (isVisible()) {
            refresh(account);
        }
    }

    /** Обновляет превью локального скина из cache\skin.png (или стандартного Alex). */
    public void refresh(Account account) {
        updatePreview();
    }

    private void updatePreview() {
        BufferedImage skin = SkinImages.readSkin(ctx.paths.cachedSkinFile());
        boolean hasSkin = skin != null;
        if (hasSkin) {
            ctx.accountService.ensureHeadFromSkin();
        }
        previewCaption.setText(hasSkin ? Text.SKINS_CAPTION_LOCAL.tr() : Text.SKINS_CAPTION_DEFAULT.tr());

        previewBox.getChildren().clear();
        BufferedImage previewSource = hasSkin ? skin : SkinImages.defaultSkin();
        if (previewSource != null) {
            showSkinPreview(SkinImages.frontPreview(previewSource));
        } else {
            showFallbackAvatar();
        }
    }

    private void showSkinPreview(BufferedImage preview) {
        Image image = toFxImage(preview);
        ImageView view = new ImageView(image);
        view.setFitWidth(SkinImages.FRONT_WIDTH * SkinImages.PREVIEW_SCALE);
        view.setFitHeight(SkinImages.FRONT_HEIGHT * SkinImages.PREVIEW_SCALE);
        view.setPreserveRatio(true);
        view.setSmooth(false);
        view.setEffect(new DropShadow(14, 0, 6, Color.rgb(90, 60, 25, 0.18)));
        view.setMouseTransparent(true);
        previewBox.getChildren().add(view);
    }

    private void showFallbackAvatar() {
        try (var in = SkinsView.class.getResourceAsStream("/assets/ui/avatar_alex.png")) {
            if (in == null) {
                return;
            }
            ImageView view = new ImageView(new Image(in));
            view.setFitWidth(152);
            view.setFitHeight(148);
            view.setPreserveRatio(false);
            view.setSmooth(true);
            view.setEffect(new DropShadow(14, 0, 6, Color.rgb(90, 60, 25, 0.16)));
            previewBox.getChildren().add(view);
        } catch (Exception ignored) {
            // останется пустое превью
        }
    }

    private static Image toFxImage(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        WritableImage fx = new WritableImage(width, height);
        int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
        fx.getPixelWriter().setPixels(0, 0, width, height,
                PixelFormat.getIntArgbInstance(), pixels, 0, width);
        return fx;
    }
}
