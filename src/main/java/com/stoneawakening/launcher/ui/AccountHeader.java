package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.service.SkinImages;
import javafx.geometry.Bounds;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import javafx.scene.text.TextBoundsType;

import java.nio.file.Files;
import java.nio.file.Path;

/** Верхняя панель профиля: аватар со статусом, никнейм и стрелка меню аккаунта. */
public final class AccountHeader extends Pane {

    private final Path cachedSkinFile;
    private final Path cachedHeadFile;
    private final Pane content;
    private final Pane avatarLayer;
    private final Pane textLayer;
    private final Image defaultAvatar;
    private Runnable onClick;

    public AccountHeader(Path cachedSkinFile, Path cachedHeadFile) {
        this.cachedSkinFile = cachedSkinFile;
        this.cachedHeadFile = cachedHeadFile;
        setPrefSize(470, 104);
        setMinSize(470, 104);
        setMaxSize(470, 104);
        setPickOnBounds(false);

        Image img = null;
        try (var in = AccountHeader.class.getResourceAsStream("/assets/ui/avatar_alex.png")) {
            if (in != null) {
                img = new Image(in);
            }
        } catch (Exception ignored) {
            // без аватара останется только текст
        }
        defaultAvatar = img;

        avatarLayer = new Pane();
        avatarLayer.setPickOnBounds(false);
        textLayer = new Pane();
        textLayer.setPickOnBounds(false);
        content = new Pane();
        content.setPickOnBounds(false);
        content.getChildren().addAll(avatarLayer, textLayer);

        Rectangle hit = new Rectangle(150, 14, 306, 88);
        hit.setFill(Color.TRANSPARENT);
        hit.setCursor(Cursor.HAND);
        hit.getProperties().put("noDrag", Boolean.TRUE);
        hit.setOnMouseClicked(e -> {
            if (onClick != null) {
                onClick.run();
            }
            e.consume();
        });

        getChildren().addAll(content, hit);
        setVisible(false);
    }

    public void setOnClick(Runnable onClick) {
        this.onClick = onClick;
    }

    public void clear() {
        setVisible(false);
        avatarLayer.getChildren().clear();
        textLayer.getChildren().clear();
    }

    /**
     * Показывает профиль. Если есть локальный скин cache\skin.png — голова строится из его лица
     * (cache\head.png пересоздаётся), иначе рисуется стандартный аватар Alex.
     */
    public void setAccount(Account account) {
        if (account == null) {
            clear();
            return;
        }
        avatarLayer.getChildren().clear();
        textLayer.getChildren().clear();

        Image customHead = loadCustomHead();
        if (customHead != null) {
            buildCustomAvatar(customHead);
        } else if (defaultAvatar != null) {
            ImageView view = new ImageView(defaultAvatar);
            view.setX(158);
            view.setY(22);
            view.setFitWidth(70);
            view.setFitHeight(68);
            view.setPreserveRatio(false);
            view.setSmooth(true);
            view.setMouseTransparent(true);
            avatarLayer.getChildren().add(view);
        }

        String username = account.username();
        Text measure = new Text(username);
        measure.setFont(Theme.font(Theme.Weight.BOLD, 34));
        measure.setBoundsType(TextBoundsType.VISUAL);
        Bounds b = measure.getLayoutBounds();
        double scale = 24.4 / Math.max(1, b.getHeight());
        double width = Math.max(10, b.getWidth() * scale * 0.945);
        if (width > 250) {
            width = 250;
        }
        Text name = Ui.fitted(username, Theme.Weight.BOLD, 34, 236.6, 41.8, width, 24.4,
                Color.web("#0B4A17"));
        Node chevron = Icons.chevronDown(22, 13, Theme.DARK_GREEN, 3.4);
        chevron.relocate(236.6 + width + 12.3, 48.0);
        textLayer.getChildren().addAll(name, chevron);

        setVisible(true);
        content.setVisible(true);
    }

    private Image loadCustomHead() {
        try {
            if (cachedSkinFile != null && cachedHeadFile != null
                    && SkinImages.ensureHeadFromSkin(cachedSkinFile, cachedHeadFile)) {
                // Читаем байты напрямую, чтобы JavaFX не показал закэшированную старую голову.
                try (var in = Files.newInputStream(cachedHeadFile)) {
                    Image image = new Image(in, 112, 112, true, true);
                    if (!image.isError()) {
                        return image;
                    }
                }
            }
        } catch (Exception ignored) {
            // используем стандартный аватар
        }
        return null;
    }

    private void buildCustomAvatar(Image head) {
        Rectangle border = new Rectangle(161, 25, 60, 60);
        border.setArcWidth(24);
        border.setArcHeight(24);
        border.setFill(Color.WHITE);
        border.setEffect(new javafx.scene.effect.DropShadow(6, 0, 1, Color.rgb(80, 60, 30, 0.18)));
        border.setMouseTransparent(true);

        ImageView view = new ImageView(head);
        view.setX(163.5);
        view.setY(27.5);
        view.setFitWidth(55);
        view.setFitHeight(55);
        view.setPreserveRatio(false);
        view.setSmooth(true);
        view.setMouseTransparent(true);
        Rectangle clip = new Rectangle(163.5, 27.5, 55, 55);
        clip.setArcWidth(19);
        clip.setArcHeight(19);
        view.setClip(clip);

        Circle statusRing = new Circle(212.5, 78.5, 10.5, Color.WHITE);
        statusRing.setMouseTransparent(true);
        Circle statusDot = new Circle(212.5, 78.5, 8.0, Color.web("#36B22E"));
        statusDot.setMouseTransparent(true);
        avatarLayer.getChildren().addAll(border, view, statusRing, statusDot);
    }
}
