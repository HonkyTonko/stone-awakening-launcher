package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.i18n.L10n;
import com.stoneawakening.launcher.i18n.Text;
import com.stoneawakening.launcher.model.Account;
import com.stoneawakening.launcher.model.AuthResult;
import com.stoneawakening.launcher.model.LaunchException;
import com.stoneawakening.launcher.model.Manifest;
import com.stoneawakening.launcher.model.ModInfo;
import com.stoneawakening.launcher.model.Session;
import com.stoneawakening.launcher.model.SessionCheck;
import com.stoneawakening.launcher.model.SyncResult;
import com.stoneawakening.launcher.service.GameInstallService;
import com.stoneawakening.launcher.service.LaunchHandle;
import com.stoneawakening.launcher.service.ModService;
import com.stoneawakening.launcher.util.AppLog;
import javafx.animation.Animation;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.TextInputControl;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.transform.Scale;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Корневой контейнер окна: фон, масштабируемый слой макета 1662×946, оверлеи
 * (тосты, модальные окна) и вся логика взаимодействия с сервисами лаунчера.
 */
public final class LauncherRoot extends Region {

    private static final double DW = AppConfig.DESIGN_WIDTH;
    private static final double DH = AppConfig.DESIGN_HEIGHT;
    /** Ширина зоны захвата у краёв окна (px экрана). */
    private static final double RESIZE_EDGE = 7.0;
    /** Размер квадратной зоны захвата у углов окна (px экрана). */
    private static final double RESIZE_CORNER = 20.0;
    /** Отступ фоновой картинки от края окна (единицы макета): кремовая рамка вокруг фона. */
    private static final double BG_INSET = 12.0;

    private enum View { HOME, MODS, SKINS, SETTINGS }

    private enum ResizeZone { NONE, N, S, E, W, NE, NW, SE, SW }

    private final Stage stage;
    private final LauncherContext ctx;

    // Слои
    private final Pane bgLayer = new Pane();
    private final Pane contentGroup = new Pane();
    private final Pane designLayer = new Pane();
    private final Pane overlayLayer = new Pane();
    /** Кремовая подложка окна: видна как рамка вокруг фоновой картинки. */
    private final Rectangle windowFrame = new Rectangle();
    private final Rectangle bgClip = new Rectangle(DW, DH);
    private final Rectangle contentClip = new Rectangle(DW, DH);
    private final Rectangle overlayClip = new Rectangle();
    private final Rectangle windowBorder;

    // Экраны и элементы (пересоздаются при смене языка интерфейса)
    private HomeView homeView;
    private ModsView modsView;
    private SettingsView settingsView;
    private SkinsView skinsView;
    private Sidebar sidebar;
    private AccountHeader accountHeader;
    private WindowControls windowControls;
    private AccountPopup accountPopup;
    private final ModalLayer modalLayer;
    private final StackPane toastBox;
    private final Label toastLabel;
    private final PauseTransition toastTimer = new PauseTransition(Duration.millis(2900));
    private final PauseTransition toastHideTimer = new PauseTransition(Duration.millis(250));
    /** Снимает подсветку зоны модов, если перетаскивание .jar прекратилось вне окна. */
    private final PauseTransition modDragReset = new PauseTransition(Duration.millis(200));

    // Состояние
    private Account account;
    private GameInstallService.InstallStatus installStatus;
    private View currentView = View.HOME;
    private volatile boolean busy;
    private volatile boolean gameRunning;
    private boolean hiddenByGame;
    private LaunchHandle launchHandle;
    private String pendingLaunchWarning;
    private String pendingSyncSummary;
    private boolean maximized;
    private double restoreX, restoreY, restoreW, restoreH;
    private double dragOffsetX, dragOffsetY;
    private boolean dragging;

    // Ручной ресайз окна (StageStyle.TRANSPARENT не имеет системных рамок).
    private ResizeZone resizeZone = ResizeZone.NONE;
    private boolean resizing;
    private double resizeStartScreenX, resizeStartScreenY;
    private double resizeStartX, resizeStartY, resizeStartW, resizeStartH;

    // Анимации переходов.
    private Animation viewAnimation;
    /** Последняя применённая высота макета (в единицах 1662×946) — для HomeView.applyLayout. */
    private double lastDesignHeight = -1;

    public LauncherRoot(Stage stage, LauncherContext ctx) {
        this.stage = stage;
        this.ctx = ctx;
        // Прозрачный фон корня: иначе в скруглённых углах окна просвечивает белый фон Modena.
        setStyle("-fx-background-color: transparent;");

        // ---------- Фон: живописный берег из макета, режим cover ----------
        // Под фоном — кремовая подложка на всё окно: картинка вписана с небольшим отступом
        // от краёв (BG_INSET), поэтому по периметру остаётся тонкая кремовая рамка.
        windowFrame.setFill(Theme.CREAM);
        windowFrame.setMouseTransparent(true);
        try (var in = LauncherRoot.class.getResourceAsStream("/assets/ui/background.png")) {
            if (in != null) {
                ImageView bg = new ImageView(new Image(in));
                bg.setFitWidth(DW);
                bg.setFitHeight(DH);
                bg.setPreserveRatio(false);
                bg.setSmooth(true);
                bg.setMouseTransparent(true);
                bgLayer.getChildren().add(bg);
            }
        } catch (Exception e) {
            AppLog.warn("Не удалось загрузить фон интерфейса: " + e.getMessage());
        }
        bgLayer.setPickOnBounds(false);
        bgClip.setArcWidth(42);
        bgClip.setArcHeight(42);
        bgLayer.setClip(bgClip);

        // ---------- Экраны ----------
        designLayer.setPrefSize(DW, DH);
        designLayer.setMinSize(DW, DH);
        designLayer.setMaxSize(DW, DH);
        designLayer.setPickOnBounds(false);

        contentGroup.getChildren().add(designLayer);
        contentClip.setArcWidth(42);
        contentClip.setArcHeight(42);
        contentGroup.setClip(contentClip);

        windowBorder = new Rectangle(1, 1, DW - 2, DH - 2);
        windowBorder.setArcWidth(44);
        windowBorder.setArcHeight(44);
        windowBorder.setFill(Color.TRANSPARENT);
        windowBorder.setStroke(Color.web("#11180F", 0.94));
        windowBorder.setStrokeWidth(2.0);
        windowBorder.setMouseTransparent(true);
        contentGroup.getChildren().add(windowBorder);

        // ---------- Оверлеи: тост и модальные окна ----------
        toastLabel = new Label();
        toastLabel.setFont(Theme.font(Theme.Weight.SEMIBOLD, 16));
        toastLabel.setTextFill(Color.WHITE);
        toastLabel.setWrapText(true);
        toastLabel.setMaxWidth(760);
        toastLabel.setAlignment(Pos.CENTER);
        toastBox = new StackPane(toastLabel);
        toastBox.setStyle("-fx-background-color: rgba(10, 62, 22, 0.94); -fx-background-radius: 24px; -fx-padding: 13 28 13 28;");
        toastBox.setEffect(new DropShadow(18, 0, 8, Color.rgb(0, 0, 0, 0.25)));
        toastBox.setManaged(false);
        toastBox.setVisible(false);
        toastBox.setMouseTransparent(true);

        modalLayer = new ModalLayer();
        modalLayer.setManaged(false);
        overlayLayer.getChildren().addAll(toastBox, modalLayer);
        overlayLayer.setPickOnBounds(false);
        overlayLayer.setClip(overlayClip);

        getChildren().addAll(windowFrame, bgLayer, contentGroup, overlayLayer);

        // ---------- Перетаскивание, ресайз и разворот окна ----------
        addEventFilter(MouseEvent.MOUSE_PRESSED, this::onMousePressed);
        addEventFilter(MouseEvent.MOUSE_DRAGGED, this::onMouseDragged);
        addEventFilter(MouseEvent.MOUSE_RELEASED, this::onMouseReleased);
        addEventFilter(MouseEvent.MOUSE_CLICKED, this::onMouseClicked);
        addEventFilter(MouseEvent.MOUSE_MOVED, this::onMouseMoved);
        addEventFilter(MouseEvent.MOUSE_EXITED, this::onMouseExited);
        // Перетаскивание .jar на вкладку «Моды»: файл копируется в mods/ как личный мод.
        addEventFilter(DragEvent.DRAG_ENTERED, this::onRootDrag);
        addEventFilter(DragEvent.DRAG_OVER, this::onRootDrag);
        addEventFilter(DragEvent.DRAG_EXITED, this::onRootDrag);
        addEventFilter(DragEvent.DRAG_DROPPED, this::onRootDrag);
        modDragReset.setOnFinished(e -> modsView.setDropHighlight(false));

        toastTimer.setOnFinished(e -> {
            Motion.animateOpacity(toastBox, 0.0, 240, Motion.EASE_OUT);
            Motion.animateTranslate(toastBox, 0, 8, 240, Motion.EASE_OUT);
            toastHideTimer.playFromStart();
        });
        toastHideTimer.setOnFinished(ev -> {
            if (toastBox.getOpacity() <= 0.02) {
                toastBox.setVisible(false);
            }
        });

        // Быстрая стартовая проверка: без установленной версии кнопка показывает «Установить».
        installStatus = safeInspect(false);
        buildUi();
    }

    /**
     * Создаёт (или пересоздаёт после смены языка) экраны, сайдбар и элементы окна,
     * сохраняя текущую вкладку, аккаунт, состояние входа и запуска игры.
     */
    private void buildUi() {
        LoginPanel.Snapshot loginSnapshot = homeView == null ? null : homeView.loginPanel().snapshot();
        PlaySnapshot playSnapshot = null;
        if (homeView != null) {
            PlayButton oldPlay = homeView.playButton();
            playSnapshot = new PlaySnapshot(oldPlay.idleMode(), oldPlay.isBusy(), oldPlay.isStopping(),
                    oldPlay.isRunning(), oldPlay.stageText(), oldPlay.detailText(), oldPlay.currentProgress());
        }

        designLayer.getChildren().clear();

        // Клик по карточке сборки (в том числе по стрелке) открывает вкладку «Настройки».
        homeView = new HomeView(() -> showView(View.SETTINGS), new LoginPanel.Listener() {
            @Override
            public void onLogin(String login, String password, boolean remember) {
                submitOnlineLogin(login, password, remember);
            }

            @Override
            public void onRegister() {
                openRegistrationPage();
            }
        });
        modsView = new ModsView(this, ctx);
        settingsView = new SettingsView(this, ctx);
        skinsView = new SkinsView(this, ctx);

        accountHeader = new AccountHeader(ctx.paths.cachedSkinFile(), ctx.paths.cachedHeadFile());
        accountHeader.setOnClick(this::toggleAccountPopup);

        sidebar = new Sidebar(
                () -> showView(View.HOME),
                () -> showView(View.MODS),
                () -> showView(View.SKINS),
                this::openGameFolder,
                () -> showView(View.SETTINGS),
                () -> openUrl(AppConfig.DISCORD_URL, "Discord"),
                () -> openUrl(AppConfig.TELEGRAM_URL, "Telegram"));

        homeView.playButton().setOnPlay(this::handlePlay);
        homeView.playButton().setOnStop(this::handleStop);

        windowControls = new WindowControls(
                () -> stage.setIconified(true),
                this::toggleMaximize,
                this::closeApplication);

        accountPopup = new AccountPopup(() -> showView(View.SKINS), this::handleLogout);

        designLayer.getChildren().addAll(homeView, modsView, settingsView, skinsView,
                accountHeader, sidebar, windowControls, accountPopup);

        if (account != null) {
            accountHeader.setAccount(account);
            homeView.setAuthenticated(true, false);
            homeView.loginPanel().clearMessage();
            skinsView.refresh(account);
        } else {
            homeView.setAuthenticated(false, false);
            if (loginSnapshot != null) {
                homeView.loginPanel().restore(loginSnapshot);
            }
        }

        if (playSnapshot != null) {
            restorePlayState(playSnapshot);
        } else {
            applyPlayMode();
        }

        for (View v : View.values()) {
            viewNode(v).setVisible(v == currentView);
        }
        switch (currentView) {
            case HOME -> sidebar.setActive(Sidebar.Item.HOME);
            case MODS -> sidebar.setActive(Sidebar.Item.MODS);
            case SKINS -> sidebar.setActive(Sidebar.Item.SKINS);
            case SETTINGS -> sidebar.setActive(Sidebar.Item.SETTINGS);
        }
        if (currentView == View.MODS) {
            modsView.refresh();
        } else if (currentView == View.SETTINGS) {
            settingsView.refreshFromSettings();
        } else if (currentView == View.SKINS && account != null) {
            skinsView.refresh(account);
        }

        // Заставляем layoutChildren заново применить высоту макета к новым экранам.
        lastDesignHeight = -1;
        requestLayout();
    }

    private void restorePlayState(PlaySnapshot snapshot) {
        PlayButton button = homeView.playButton();
        button.setIdleMode(snapshot.idleMode());
        if (snapshot.running()) {
            button.setRunning();
        } else if (snapshot.stopping()) {
            button.setStopping();
        } else if (snapshot.busy()) {
            button.setBusy(snapshot.stage(), snapshot.progress(), snapshot.detail());
        } else {
            button.setIdle();
            applyPlayMode();
        }
    }

    private record PlaySnapshot(PlayButton.IdleMode idleMode, boolean busy, boolean stopping,
                                boolean running, String stage, String detail, double progress) {
    }

    /** Переключает язык интерфейса и сразу перестраивает все экраны без потери состояния. */
    public void changeLanguage(String language) {
        String normalized = L10n.normalizeLanguage(language);
        if (normalized.equals(L10n.languageCode())
                && normalized.equals(ctx.settings().getLanguage())) {
            return;
        }
        ctx.settings().setLanguage(normalized);
        ctx.settingsService.save();
        L10n.setLanguage(normalized);
        buildUi();
        String name = L10n.isEnglish() ? Text.LANGUAGE_EN.tr() : Text.LANGUAGE_RU.tr();
        showToast(Text.LANGUAGE_CHANGED.tr(name));
    }

    // ------------------------------------------------------------------
    // Разметка и масштабирование макета 1662×946
    // ------------------------------------------------------------------

    @Override
    protected void layoutChildren() {
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        double scale = Math.min(w / DW, h / DH);
        // Рабочая область макета расширяется под окно: при широком окне (> 1662/946)
        // справа открывается дополнительный фон, при высоком — снизу. Так содержимое
        // всегда заполняет окно целиком, а пропорции элементов не искажаются.
        double designW = w / scale;
        double designH = h / scale;
        // Фон в режиме cover: заполняет окно целиком, сохраняя пропорции изображения.
        double cover = Math.max(w / DW, h / DH);
        double bgX = (w - DW * cover) / 2.0;
        double bgY = (h - DH * cover) / 2.0;

        double arc = maximized ? 0.0 : 42.0;
        double screenArc = arc * scale;
        // Отступ фона от края окна: кремовая подложка windowFrame просвечивает по периметру.
        double insetPx = BG_INSET * scale;
        windowFrame.setX(0);
        windowFrame.setY(0);
        windowFrame.setWidth(w);
        windowFrame.setHeight(h);
        windowFrame.setArcWidth(screenArc);
        windowFrame.setArcHeight(screenArc);

        bgLayer.getTransforms().setAll(new Scale(cover, cover, 0, 0));
        bgLayer.setLayoutX(bgX);
        bgLayer.setLayoutY(bgY);
        bgLayer.resize(DW, DH);
        // Клип фона задан в локальных координатах bgLayer (до Scale/сдвига), поэтому
        // пересчитываем его так, чтобы в координатах окна он совпадал с областью
        // «окно минус кремовый отступ» пиксель в пиксель. Внутренний радиус скругления
        // уменьшается на величину отступа, повторяя форму внешнего контура.
        double innerArc = Math.max(0.0, screenArc - 2.0 * insetPx);
        bgClip.setX((insetPx - bgX) / cover);
        bgClip.setY((insetPx - bgY) / cover);
        bgClip.setWidth(Math.max(0.0, w - 2.0 * insetPx) / cover);
        bgClip.setHeight(Math.max(0.0, h - 2.0 * insetPx) / cover);
        bgClip.setArcWidth(innerArc / cover);
        bgClip.setArcHeight(innerArc / cover);

        contentGroup.getTransforms().setAll(new Scale(scale, scale, 0, 0));
        contentGroup.setLayoutX(0);
        contentGroup.setLayoutY(0);
        contentGroup.resize(designW, designH);
        contentClip.setX(0);
        contentClip.setY(0);
        contentClip.setWidth(designW);
        contentClip.setHeight(designH);
        contentClip.setArcWidth(arc);
        contentClip.setArcHeight(arc);

        windowBorder.setX(1);
        windowBorder.setY(1);
        windowBorder.setWidth(Math.max(0, designW - 2));
        windowBorder.setHeight(Math.max(0, designH - 2));
        windowBorder.setArcWidth(44);
        windowBorder.setArcHeight(44);
        windowBorder.setVisible(!maximized);

        if (Math.abs(designH - lastDesignHeight) > 0.25) {
            lastDesignHeight = designH;
            homeView.applyLayout(designH);
            sidebar.setPanelHeight(designH);
        }
        // Кнопки окна всегда прижаты к правому краю, даже если окно шире макета.
        windowControls.setLayoutX(designW - DW);

        overlayLayer.resizeRelocate(0, 0, w, h);
        overlayClip.setX(0);
        overlayClip.setY(0);
        overlayClip.setWidth(w);
        overlayClip.setHeight(h);
        overlayClip.setArcWidth(screenArc);
        overlayClip.setArcHeight(screenArc);

        modalLayer.resizeRelocate(0, 0, w, h);

        if (toastBox.isVisible()) {
            toastBox.autosize();
            double tw = toastBox.getWidth();
            double th = toastBox.getHeight();
            toastBox.relocate((w - tw) / 2.0, h - th - Math.max(20, 34 * scale));
        }
    }

    // ------------------------------------------------------------------
    // Окно: перетаскивание, ресайз за края/углы, разворот, закрытие
    // ------------------------------------------------------------------

    private void onMousePressed(MouseEvent e) {
        if (e.getButton() != MouseButton.PRIMARY) {
            return;
        }
        Object target = e.getTarget();
        if (accountPopup.isVisible() && !isInside(target, accountPopup) && !isInside(target, accountHeader)) {
            accountPopup.setVisible(false);
        }
        if (modalLayer.isShowing() || isInteractive(target)) {
            return;
        }
        ResizeZone zone = zoneAt(e.getX(), e.getY());
        if (zone != ResizeZone.NONE) {
            beginResize(zone, e);
            e.consume();
            return;
        }
        dragging = true;
        dragOffsetX = e.getScreenX() - stage.getX();
        dragOffsetY = e.getScreenY() - stage.getY();
    }

    private void beginResize(ResizeZone zone, MouseEvent e) {
        resizing = true;
        dragging = false;
        resizeZone = zone;
        resizeStartScreenX = e.getScreenX();
        resizeStartScreenY = e.getScreenY();
        resizeStartX = stage.getX();
        resizeStartY = stage.getY();
        resizeStartW = stage.getWidth();
        resizeStartH = stage.getHeight();
        updateResizeCursor(zone);
    }

    private void onMouseDragged(MouseEvent e) {
        if (resizing) {
            if (maximized) {
                endResize(e);
                return;
            }
            double dx = e.getScreenX() - resizeStartScreenX;
            double dy = e.getScreenY() - resizeStartScreenY;
            double newX = resizeStartX;
            double newY = resizeStartY;
            double newW = resizeStartW;
            double newH = resizeStartH;
            boolean west = resizeZone == ResizeZone.W || resizeZone == ResizeZone.NW || resizeZone == ResizeZone.SW;
            boolean east = resizeZone == ResizeZone.E || resizeZone == ResizeZone.NE || resizeZone == ResizeZone.SE;
            boolean north = resizeZone == ResizeZone.N || resizeZone == ResizeZone.NW || resizeZone == ResizeZone.NE;
            boolean south = resizeZone == ResizeZone.S || resizeZone == ResizeZone.SW || resizeZone == ResizeZone.SE;
            if (east) {
                newW = Math.max(AppConfig.MIN_WINDOW_WIDTH, resizeStartW + dx);
            } else if (west) {
                newW = Math.max(AppConfig.MIN_WINDOW_WIDTH, resizeStartW - dx);
                newX = resizeStartX + (resizeStartW - newW);
            }
            if (south) {
                newH = Math.max(AppConfig.MIN_WINDOW_HEIGHT, resizeStartH + dy);
            } else if (north) {
                newH = Math.max(AppConfig.MIN_WINDOW_HEIGHT, resizeStartH - dy);
                newY = resizeStartY + (resizeStartH - newH);
            }
            stage.setX(newX);
            stage.setY(newY);
            stage.setWidth(newW);
            stage.setHeight(newH);
            return;
        }
        if (!dragging || maximized || modalLayer.isShowing()) {
            return;
        }
        stage.setX(e.getScreenX() - dragOffsetX);
        stage.setY(e.getScreenY() - dragOffsetY);
    }

    private void onMouseReleased(MouseEvent e) {
        if (resizing) {
            endResize(e);
        }
        dragging = false;
    }

    private void endResize(MouseEvent e) {
        resizing = false;
        resizeZone = ResizeZone.NONE;
        persistWindowSize();
        updateResizeCursor(zoneAt(e.getX(), e.getY()));
    }

    private void onMouseClicked(MouseEvent e) {
        if (e.getButton() == MouseButton.PRIMARY && e.getClickCount() == 2
                && !modalLayer.isShowing() && !resizing
                && e.getTarget() != null && !isInteractive(e.getTarget())
                && zoneAt(e.getX(), e.getY()) == ResizeZone.NONE) {
            toggleMaximize();
        }
    }

    private void onMouseMoved(MouseEvent e) {
        if (!resizing) {
            updateResizeCursor(zoneAt(e.getX(), e.getY()));
        }
    }

    private void onMouseExited(MouseEvent e) {
        // Событие приходит и при переходе на дочерний узел; реагируем только на выход за пределы окна.
        if (e.getX() <= 0 || e.getY() <= 0 || e.getX() >= getWidth() || e.getY() >= getHeight()) {
            if (!resizing) {
                updateResizeCursor(ResizeZone.NONE);
            }
        }
    }

    /** Зона ресайза в точке (x, y) окна: края 7 px, квадраты углов 20×20 px. */
    private ResizeZone zoneAt(double x, double y) {
        if (maximized || modalLayer.isShowing()) {
            return ResizeZone.NONE;
        }
        double w = getWidth();
        double h = getHeight();
        if (w <= 0 || h <= 0 || x < 0 || y < 0 || x > w || y > h) {
            return ResizeZone.NONE;
        }
        boolean left = x <= RESIZE_CORNER;
        boolean right = x >= w - RESIZE_CORNER;
        boolean top = y <= RESIZE_CORNER;
        boolean bottom = y >= h - RESIZE_CORNER;
        if (left && top) {
            return ResizeZone.NW;
        }
        if (right && top) {
            return ResizeZone.NE;
        }
        if (left && bottom) {
            return ResizeZone.SW;
        }
        if (right && bottom) {
            return ResizeZone.SE;
        }
        if (y <= RESIZE_EDGE) {
            return ResizeZone.N;
        }
        if (y >= h - RESIZE_EDGE) {
            return ResizeZone.S;
        }
        if (x <= RESIZE_EDGE) {
            return ResizeZone.W;
        }
        if (x >= w - RESIZE_EDGE) {
            return ResizeZone.E;
        }
        return ResizeZone.NONE;
    }

    private void updateResizeCursor(ResizeZone zone) {
        Cursor cursor = switch (zone) {
            case NONE -> Cursor.DEFAULT;
            case N, S -> Cursor.V_RESIZE;
            case E, W -> Cursor.H_RESIZE;
            case NW, SE -> Cursor.NW_RESIZE;
            case NE, SW -> Cursor.NE_RESIZE;
        };
        if (getCursor() != cursor) {
            setCursor(cursor);
        }
    }

    private static boolean isInside(Object target, Node container) {
        Node node = target instanceof Node n ? n : null;
        while (node != null) {
            if (node == container) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }

    /** Интерактивные элементы не должны инициировать перетаскивание окна. */
    private boolean isInteractive(Object target) {
        Node node = target instanceof Node n ? n : null;
        while (node != null && node != this) {
            if (Boolean.TRUE.equals(node.getProperties().get("noDrag"))) {
                return true;
            }
            if (node instanceof ButtonBase || node instanceof TextInputControl || node instanceof Slider
                    || node instanceof ToggleSwitch || node instanceof ScrollPane || node instanceof ScrollBar) {
                return true;
            }
            node = node.getParent();
        }
        return false;
    }

    private void toggleMaximize() {
        if (maximized) {
            stage.setX(restoreX);
            stage.setY(restoreY);
            stage.setWidth(restoreW);
            stage.setHeight(restoreH);
            maximized = false;
        } else {
            restoreX = stage.getX();
            restoreY = stage.getY();
            restoreW = stage.getWidth();
            restoreH = stage.getHeight();
            Rectangle2D bounds = null;
            List<Screen> screens = Screen.getScreensForRectangle(stage.getX(), stage.getY(),
                    Math.max(1, stage.getWidth()), Math.max(1, stage.getHeight()));
            if (!screens.isEmpty()) {
                bounds = screens.get(0).getVisualBounds();
            }
            if (bounds == null) {
                bounds = Screen.getPrimary().getVisualBounds();
            }
            stage.setX(bounds.getMinX());
            stage.setY(bounds.getMinY());
            stage.setWidth(bounds.getWidth());
            stage.setHeight(bounds.getHeight());
            maximized = true;
        }
        applyCornerShape();
    }

    /**
     * При развороте на весь экран окно теряет скруглённые углы и рамку.
     * Геометрия клипов, рамки и кнопок окна пересчитывается в {@link #layoutChildren()}.
     */
    private void applyCornerShape() {
        updateResizeCursor(ResizeZone.NONE);
        requestLayout();
    }

    /** Запоминает размер окна в launcher_config.json (для следующего запуска). */
    private void persistWindowSize() {
        double w = maximized ? restoreW : stage.getWidth();
        double h = maximized ? restoreH : stage.getHeight();
        if (w < AppConfig.MIN_WINDOW_WIDTH || h < AppConfig.MIN_WINDOW_HEIGHT) {
            return;
        }
        var settings = ctx.settings();
        int iw = (int) Math.round(w);
        int ih = (int) Math.round(h);
        if (settings.getWindowWidth() == iw && settings.getWindowHeight() == ih) {
            return;
        }
        settings.setWindowWidth(iw);
        settings.setWindowHeight(ih);
        ctx.settingsService.save();
    }

    private void closeApplication() {
        if (gameRunning) {
            stage.setIconified(true);
            showToast(Text.TOAST_GAME_RUNNING_CLOSE.tr());
            return;
        }
        if (busy) {
            showToast(Text.TOAST_BUSY_CLOSE.tr());
            return;
        }
        persistWindowSize();
        modalLayer.hide();
        stage.close();
        Platform.exit();
    }

    // ------------------------------------------------------------------
    // Запуск приложения: сессия и проверка обновлений
    // ------------------------------------------------------------------

    /** Вызывается после показа окна. */
    public void init() {
        LoginPanel login = homeView.loginPanel();
        login.clearMessage();
        var settings = ctx.settings();
        login.prefill(settings.getLastLogin(), settings.isRememberMe(), true);

        Session saved = ctx.accountService.loadSession();
        if (saved != null && saved.getAccount() != null) {
            Account acc = saved.getAccount();
            applyAuthenticated(acc, false);
            if (!acc.offline()) {
                Thread t = new Thread(() -> validateSavedSession(saved), "stoneawakening-session-validate");
                t.setDaemon(true);
                t.start();
            }
        } else {
            homeView.setAuthenticated(false);
            login.focusLogin();
        }

        Thread updateThread = new Thread(this::checkLauncherUpdateSilently, "stoneawakening-update-check");
        updateThread.setDaemon(true);
        updateThread.start();
        refreshInstallStatusAsync();
    }

    private void validateSavedSession(Session saved) {
        SessionCheck check = ctx.accountService.validateSession(saved);
        Platform.runLater(() -> {
            if (account == null || account.offline()) {
                return;
            }
            if (!account.username().equalsIgnoreCase(saved.getAccount().username())) {
                return;
            }
            if (check.valid()) {
                if (check.account() != null) {
                    applyAuthenticated(check.account(), false);
                }
            } else if (check.networkError()) {
                showToast(Text.SESSION_CHECK_FAILED.tr(check.message()));
            } else {
                forceLogout(check.message());
                showToast(Text.SESSION_EXPIRED.tr());
            }
        });
    }

    private void checkLauncherUpdateSilently() {
        try {
            Manifest manifest = ctx.manifestService.fetchManifest();
            boolean available = ctx.manifestService.isUpdateAvailable(manifest);
            boolean required = ctx.manifestService.isUpdateRequired(manifest);
            if (!available && !required) {
                return;
            }
            Platform.runLater(() -> {
                if (!modalLayer.isShowing() && !busy && !gameRunning) {
                    modalLayer.showUpdateAvailable(AppConfig.CURRENT_LAUNCHER_VERSION,
                            manifest.getLauncherVersion(),
                            manifest.getLauncherNotes(), required,
                            () -> runLauncherUpdate(manifest), null);
                }
            });
        } catch (Exception e) {
            AppLog.info("Проверка обновлений лаунчера при старте не удалась: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------------
    // Навигация
    // ------------------------------------------------------------------

    private void showView(View view) {
        View previous = currentView;
        modDragReset.stop();
        modsView.setDropHighlight(false);
        currentView = view;
        Node target = viewNode(view);
        if (viewAnimation != null) {
            viewAnimation.stop();
            viewAnimation = null;
        }
        for (View v : View.values()) {
            Node node = viewNode(v);
            if (node != target) {
                node.setVisible(false);
                node.setOpacity(1);
                node.setTranslateX(0);
                node.setTranslateY(0);
            }
        }
        target.setVisible(true);
        target.setOpacity(1);
        target.setTranslateX(0);
        target.setTranslateY(0);
        if (previous != view) {
            // Плавное появление: новый экран всплывает со стороны выбранного пункта сайдбара.
            double dy = view.ordinal() > previous.ordinal() ? 22 : -22;
            viewAnimation = Motion.reveal(target, 0, dy, 230, 0);
            viewAnimation.setOnFinished(e -> {
                target.setTranslateY(0);
                viewAnimation = null;
            });
            viewAnimation.play();
        }
        switch (view) {
            case HOME -> sidebar.setActive(Sidebar.Item.HOME);
            case MODS -> sidebar.setActive(Sidebar.Item.MODS);
            case SKINS -> sidebar.setActive(Sidebar.Item.SKINS);
            case SETTINGS -> sidebar.setActive(Sidebar.Item.SETTINGS);
        }
        accountPopup.setVisible(false);
        if (view == View.MODS) {
            modsView.refresh();
        } else if (view == View.SETTINGS) {
            settingsView.refreshFromSettings();
        } else if (view == View.SKINS && account != null) {
            skinsView.refresh(account);
        }
    }

    private Node viewNode(View view) {
        return switch (view) {
            case HOME -> homeView;
            case MODS -> modsView;
            case SKINS -> skinsView;
            case SETTINGS -> settingsView;
        };
    }

    private void toggleAccountPopup() {
        if (account == null || modalLayer.isShowing()) {
            return;
        }
        if (accountPopup.isVisible()) {
            accountPopup.setVisible(false);
        } else {
            accountPopup.showFor(account);
        }
    }

    // ------------------------------------------------------------------
    // Вход, выход, сессия
    // ------------------------------------------------------------------

    private void submitOnlineLogin(String login, String password, boolean remember) {
        LoginPanel panel = homeView.loginPanel();
        if (panel.isBusy()) {
            return;
        }
        if (AppConfig.isWorkerPlaceholder(AppConfig.workerApiUrl())) {
            panel.showError(Text.AUTH_NOT_CONFIGURED.tr());
            return;
        }
        panel.clearMessage();
        panel.setLoading(true, Text.LOGIN_LOADING.tr());
        Thread t = new Thread(() -> {
            AuthResult result = ctx.accountService.loginOnline(login, password, remember);
            Platform.runLater(() -> {
                LoginPanel currentPanel = homeView.loginPanel();
                currentPanel.setLoading(false, null);
                if (result.success()) {
                    currentPanel.clearMessage();
                    applyAuthenticated(result.account(), true);
                } else {
                    currentPanel.showError(result.message());
                }
            });
        }, "stoneawakening-login");
        t.setDaemon(true);
        t.start();
    }

    private void applyAuthenticated(Account acc, boolean announce) {
        this.account = acc;
        accountHeader.setAccount(acc);
        homeView.setAuthenticated(true);
        homeView.loginPanel().clearMessage();
        accountPopup.setVisible(false);
        skinsView.refresh(acc);
        if (announce) {
            showToast(Text.TOAST_LOGIN_SUCCESS.tr(acc.username()));
        }
        requestLayout();
    }

    private void forceLogout(String errorMessage) {
        ctx.accountService.logout();
        account = null;
        accountHeader.clear();
        accountPopup.setVisible(false);
        homeView.setAuthenticated(false);
        LoginPanel panel = homeView.loginPanel();
        panel.prefill(ctx.settings().getLastLogin(), ctx.settings().isRememberMe(), true);
        if (errorMessage == null || errorMessage.isBlank()) {
            panel.clearMessage();
        } else {
            panel.showError(errorMessage);
        }
        showView(View.HOME);
    }

    /** Выход из аккаунта (кнопка «Выйти» в меню профиля). */
    public void handleLogout() {
        if (busy || gameRunning) {
            showToast(Text.TOAST_CANNOT_LOGOUT_BUSY.tr());
            return;
        }
        forceLogout(null);
        showToast(Text.TOAST_LOGGED_OUT.tr());
    }

    // ------------------------------------------------------------------
    // Запуск игры
    // ------------------------------------------------------------------

    private void handlePlay() {
        if (busy) {
            return;
        }
        if (gameRunning) {
            return;
        }
        if (account == null) {
            showView(View.HOME);
            homeView.loginPanel().focusLogin();
            return;
        }
        // Версия ещё не установлена — кнопка «Установить» запускает загрузку Minecraft 1.21.1 и NeoForge.
        if (installStatus == null || !installStatus.installed()) {
            handleInstall();
            return;
        }
        final Account current = account;
        busy = true;
        pendingLaunchWarning = null;
        pendingSyncSummary = null;
        homeView.playButton().setBusy(Text.PLAY_STAGE_UPDATES.tr(), 0.05, Text.PLAY_DETAIL_MANIFEST.tr());
        modsView.refresh();

        Thread t = new Thread(() -> runLaunchSequence(current), "stoneawakening-launch");
        t.setDaemon(true);
        t.start();
    }

    /** Установка Minecraft 1.21.1 с серверов Mojang и NeoForge по кнопке «Установить». */
    private void handleInstall() {
        if (busy || gameRunning) {
            return;
        }
        if (account == null) {
            showView(View.HOME);
            homeView.loginPanel().focusLogin();
            return;
        }
        busy = true;
        homeView.playButton().setBusy(Text.BUSY_INSTALL_MINECRAFT.tr(AppConfig.GAME_VERSION), 0.01,
                Text.BUSY_PREPARING_DOWNLOAD.tr());
        modsView.refresh();
        Thread t = new Thread(this::runInstallSequence, "stoneawakening-install");
        t.setDaemon(true);
        t.start();
    }

    private void runInstallSequence() {
        try {
            GameInstallService.InstallStatus status = ctx.gameInstallService.install(
                    (stage, progress, detail) -> fxBusy(stage, progress, detail));
            Platform.runLater(() -> {
                installStatus = status;
                finishBusy();
                showToast(Text.TOAST_INSTALL_DONE.tr(AppConfig.GAME_VERSION, AppConfig.NEOFORGE_VERSION));
            });
        } catch (LaunchException e) {
            AppLog.error("Не удалось установить Minecraft и NeoForge", e);
            final String message = e.getMessage() == null ? Text.ERROR_UNKNOWN_INSTALL.tr() : e.getMessage();
            Platform.runLater(() -> {
                finishBusy();
                showCrashReport(Text.CRASH_INSTALL_TITLE.tr(),
                        Text.CRASH_INSTALL_ABORTED.tr(AppConfig.GAME_VERSION, AppConfig.NEOFORGE_VERSION),
                        message, e);
                refreshInstallStatusAsync();
            });
        } catch (Throwable error) {
            AppLog.error("Непредвиденная ошибка установки версии", error);
            final String message = String.valueOf(error.getMessage());
            Platform.runLater(() -> {
                finishBusy();
                showCrashReport(Text.CRASH_INSTALL_TITLE.tr(),
                        Text.CRASH_INSTALL_UNEXPECTED.tr(AppConfig.GAME_VERSION, AppConfig.NEOFORGE_VERSION),
                        message, error);
                refreshInstallStatusAsync();
            });
        }
    }

    /** Окно Crash Report с сообщением об ошибке и трассировкой (до 100 строк). */
    private void showCrashReport(String title, String subtitle, String message, Throwable error) {
        List<String> lines = new ArrayList<>();
        lines.add(message == null || message.isBlank() ? Text.ERROR_UNKNOWN.tr() : message);
        lines.add("");
        if (error != null) {
            for (String line : AppLog.stackTrace(error).split("\\R")) {
                if (lines.size() >= 100) {
                    break;
                }
                lines.add(line);
            }
        }
        modalLayer.showCrashReport(title, subtitle, lines);
    }

    private void runLaunchSequence(Account current) {
        // 1. Манифест и проверка обновления лаунчера
        Manifest manifest = null;
        try {
            fxBusy(Text.PLAY_STAGE_UPDATES.tr(), 0.08, Text.PLAY_DETAIL_MANIFEST.tr());
            manifest = ctx.manifestService.fetchManifest();
        } catch (Exception e) {
            AppLog.warn("Не удалось получить manifest.json: " + e.getMessage());
            pendingLaunchWarning = Text.LAUNCH_WARNING_MANIFEST.tr();
        }
        if (manifest != null) {
            boolean available = ctx.manifestService.isUpdateAvailable(manifest);
            boolean required = ctx.manifestService.isUpdateRequired(manifest);
            if (available || required) {
                final Manifest update = manifest;
                Platform.runLater(() -> {
                    finishBusy();
                    modalLayer.showUpdateAvailable(AppConfig.CURRENT_LAUNCHER_VERSION,
                            update.getLauncherVersion(), update.getLauncherNotes(), required,
                            () -> runLauncherUpdate(update), null);
                });
                return;
            }
            // 2. Синхронизация серверных модов и конфигов по белому списку
            try {
                fxBusy(Text.FX_SYNC_MODS.tr(), 0.14, Text.FX_SYNC_CHECKING.tr());
                SyncResult result = ctx.fileSyncService.sync(manifest, (done, total, path) -> {
                    double fraction = total <= 0 ? 1.0 : (double) done / (double) total;
                    String detail;
                    if (total <= 0) {
                        detail = Text.FX_NO_SERVER_FILES.tr();
                    } else if (path == null || path.isBlank()) {
                        detail = Text.FX_PROGRESS_OF.tr(done, total);
                    } else {
                        detail = path + "  (" + done + "/" + total + ")";
                    }
                    fxBusy(Text.FX_SYNC_MODS.tr(), 0.14 + 0.58 * fraction, detail);
                });
                AppLog.info("Синхронизация файлов: " + result.summary());
                if (result.hasFailures()) {
                    final List<String> errors = new ArrayList<>(result.getErrors());
                    pendingLaunchWarning = null;
                    Platform.runLater(() -> {
                        finishBusy();
                        modalLayer.showSyncError(
                                Text.SYNC_FAILED_MESSAGE.tr(errors.size()),
                                errors, this::handlePlay);
                    });
                    return;
                }
                if (result.getDownloaded() > 0 || result.getUpdated() > 0 || result.getRemoved() > 0) {
                    pendingSyncSummary = Text.TOAST_SYNC_SUMMARY.tr(result.getDownloaded(),
                            result.getUpdated(), result.getRemoved());
                    Platform.runLater(() -> {
                        modsView.refresh();
                        skinsView.refreshIfVisible(current);
                    });
                }
            } catch (Exception e) {
                AppLog.error("Ошибка синхронизации файлов", e);
                final String message = e.getMessage() == null ? Text.ERROR_UNKNOWN.tr() : e.getMessage();
                pendingLaunchWarning = null;
                Platform.runLater(() -> {
                    finishBusy();
                    modalLayer.showSyncError(Text.SYNC_ERROR_PREFIX.tr(message),
                            List.of(), this::handlePlay);
                });
                return;
            }
        }

        // 3. Подготовка и запуск процесса игры
        fxBusy(Text.FX_LAUNCH_GAME.tr(), 0.8, Text.FX_PREPARING_JAVA.tr(AppConfig.TARGET_PROFILE_ID));
        try {
            LaunchHandle handle = ctx.launchService.launch(current, ctx.settings(), line -> {
                // Вывод игры читается фоновым потоком и пишется в logs/launcher-game.log.
            });
            Platform.runLater(() -> {
                launchHandle = handle;
                gameRunning = true;
                busy = false;
                homeView.playButton().setRunning();
                modsView.refresh();
                skinsView.refreshIfVisible(account);
                if (pendingLaunchWarning != null) {
                    showToast(pendingLaunchWarning);
                    pendingLaunchWarning = null;
                } else if (pendingSyncSummary != null) {
                    showToast(Text.TOAST_LAUNCHED_SYNC.tr(pendingSyncSummary, handle.pid()));
                } else {
                    showToast(Text.TOAST_LAUNCHED.tr(handle.pid()));
                }
                pendingSyncSummary = null;
                attachExitHandler(handle);
                if (ctx.settings().isHideLauncherInGame()) {
                    hideLauncherForGame();
                }
            });
        } catch (LaunchException e) {
            AppLog.error("Не удалось запустить игру", e);
            pendingLaunchWarning = null;
            pendingSyncSummary = null;
            final String message = e.getMessage() == null ? Text.ERROR_UNKNOWN_LAUNCH.tr() : e.getMessage();
            Platform.runLater(() -> {
                finishBusy();
                showCrashReport(Text.CRASH_LAUNCH_TITLE.tr(),
                        Text.CRASH_LAUNCH_SUBTITLE.tr(AppConfig.TARGET_PROFILE_ID),
                        message, e);
                // Если файлы версии удалили или повредили, кнопка снова станет «Установить».
                refreshInstallStatusAsync();
            });
        } catch (Throwable error) {
            AppLog.error("Непредвиденная ошибка запуска игры", error);
            pendingLaunchWarning = null;
            pendingSyncSummary = null;
            final String message = String.valueOf(error.getMessage());
            Platform.runLater(() -> {
                finishBusy();
                showCrashReport(Text.CRASH_LAUNCH_TITLE.tr(),
                        Text.CRASH_LAUNCH_UNEXPECTED.tr(AppConfig.TARGET_PROFILE_ID), message, error);
                refreshInstallStatusAsync();
            });
        }
    }

    /** Скрывает окно лаунчера на время игры (настройка «Скрывать лаунчер в игре»). */
    private void hideLauncherForGame() {
        if (!stage.isShowing()) {
            return;
        }
        hiddenByGame = true;
        stage.hide();
    }

    /** Возвращает окно лаунчера после выхода из игры, если оно было скрыто при её запуске. */
    private void restoreLauncherAfterGame() {
        if (!hiddenByGame) {
            return;
        }
        hiddenByGame = false;
        if (!stage.isShowing()) {
            stage.show();
        }
        stage.setIconified(false);
        stage.toFront();
    }

    private void attachExitHandler(LaunchHandle handle) {
        handle.onExit((code, tail) -> Platform.runLater(() -> {
            boolean requested = handle.isStopRequested();
            gameRunning = false;
            launchHandle = null;
            restoreLauncherAfterGame();
            homeView.playButton().setIdle();
            modsView.refresh();
            skinsView.refreshIfVisible(account);
            if (requested) {
                showToast(Text.TOAST_GAME_STOPPED.tr());
            } else if (code != 0) {
                modalLayer.showCrashReport(Text.CRASH_GAME_EXITED_TITLE.tr(),
                        Text.CRASH_GAME_EXITED_SUBTITLE.tr(code), tail);
            } else {
                showToast(Text.TOAST_GAME_FINISHED.tr());
            }
            AppLog.info("Игра завершилась, код " + code + (requested ? " (остановлена пользователем)" : ""));
        }));
    }

    private void handleStop() {
        LaunchHandle handle = launchHandle;
        if (handle == null || !gameRunning) {
            return;
        }
        homeView.playButton().setStopping();
        showToast(Text.TOAST_STOPPING_GAME.tr());
        Thread t = new Thread(handle::stop, "stoneawakening-stop");
        t.setDaemon(true);
        t.start();
    }

    /** Промежуточное обновление кнопки «Играть» из фонового потока. */
    private void fxBusy(String stage, double progress, String detail) {
        Platform.runLater(() -> {
            if (busy) {
                homeView.playButton().setBusy(stage, progress, detail);
            }
        });
    }

    private void finishBusy() {
        busy = false;
        if (!gameRunning) {
            applyPlayMode();
            homeView.playButton().setIdle();
        }
        modsView.refresh();
    }

    /** Показывает на кнопке «Играть» (версия установлена) или «Установить» (ещё нет). */
    private void applyPlayMode() {
        if (busy || gameRunning) {
            return;
        }
        boolean installed = installStatus != null && installStatus.installed();
        homeView.playButton().setIdleMode(installed ? PlayButton.IdleMode.PLAY : PlayButton.IdleMode.INSTALL);
    }

    private GameInstallService.InstallStatus safeInspect(boolean checkAssetObjects) {
        try {
            return ctx.gameInstallService.inspect(checkAssetObjects);
        } catch (Throwable e) {
            AppLog.warn("Не удалось проверить установку версии: " + e.getMessage());
            return null;
        }
    }

    /** Фоновая полная проверка установленной версии (профиль, библиотеки, клиент, ресурсы). */
    private void refreshInstallStatusAsync() {
        Thread t = new Thread(() -> {
            GameInstallService.InstallStatus status = safeInspect(true);
            if (status == null) {
                return;
            }
            Platform.runLater(() -> {
                installStatus = status;
                applyPlayMode();
            });
        }, "stoneawakening-install-inspect");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------
    // Обновление лаунчера (.exe + .bat-подмена)
    // ------------------------------------------------------------------

    private void runLauncherUpdate(Manifest manifest) {
        modalLayer.showUpdateProgress(Text.UPDATE_PROGRESS_TITLE.tr(), Text.UPDATE_STAGE_PREPARE.tr(), 0.03);
        Thread t = new Thread(() -> {
            try {
                var outcome = ctx.launcherUpdater.downloadAndApply(manifest, (stage, fraction) ->
                        Platform.runLater(() -> modalLayer.updateProgress(stage, fraction)));
                if (outcome.applied()) {
                    Platform.runLater(() -> {
                        modalLayer.updateProgress(Text.UPDATE_RESTARTING.tr(), 1.0);
                        PauseTransition pause = new PauseTransition(Duration.millis(800));
                        pause.setOnFinished(e -> {
                            stage.close();
                            Platform.exit();
                        });
                        pause.play();
                    });
                } else {
                    Platform.runLater(() -> {
                        modalLayer.hide();
                        modalLayer.showInfo(Text.UPDATE_DOWNLOADED_TITLE.tr(),
                                Text.UPDATE_DOWNLOADED_MESSAGE.tr(outcome.message(), outcome.downloadedFile()),
                                null, null);
                    });
                }
            } catch (Exception e) {
                AppLog.error("Ошибка обновления лаунчера", e);
                Platform.runLater(() -> {
                    modalLayer.hide();
                    modalLayer.showInfo(Text.UPDATE_FAILED_TITLE.tr(),
                            Text.UPDATE_FAILED_MESSAGE.tr(e.getMessage(),
                                    AppConfig.CURRENT_LAUNCHER_VERSION),
                            null, null);
                });
            }
        }, "stoneawakening-self-update");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------
    // Моды, папки, кэш скинов
    // ------------------------------------------------------------------

    // ------------------------------------------------------------------
    // Личные моды: перетаскивание .jar во вкладке «Моды»
    // ------------------------------------------------------------------

    private boolean canAcceptModDrop(Dragboard db) {
        if (currentView != View.MODS || modalLayer.isShowing() || busy || gameRunning) {
            return false;
        }
        if (db == null || !db.hasFiles()) {
            return false;
        }
        for (File file : db.getFiles()) {
            if (ModsView.isJarFile(file)) {
                return true;
            }
        }
        return false;
    }

    private void onRootDrag(DragEvent e) {
        if (e.getEventType() == DragEvent.DRAG_OVER) {
            if (canAcceptModDrop(e.getDragboard())) {
                e.acceptTransferModes(TransferMode.COPY);
                modDragReset.stop();
                modsView.setDropHighlight(true);
                e.consume();
            }
            return;
        }
        if (e.getEventType() == DragEvent.DRAG_ENTERED) {
            if (canAcceptModDrop(e.getDragboard())) {
                modDragReset.stop();
                modsView.setDropHighlight(true);
            }
            return;
        }
        if (e.getEventType() == DragEvent.DRAG_EXITED) {
            if (currentView == View.MODS && modsView.isDropHighlighted()) {
                modDragReset.playFromStart();
            }
            return;
        }
        if (e.getEventType() == DragEvent.DRAG_DROPPED) {
            Dragboard db = e.getDragboard();
            if (canAcceptModDrop(db)) {
                e.setDropCompleted(true);
                e.consume();
                modDragReset.stop();
                modsView.setDropHighlight(false);
                handlePersonalModDrop(db.getFiles());
            }
        }
    }

    /**
     * Импортирует перетащенные .jar-файлы как личные моды и показывает итог.
     * Серверные моды и файлы вне mods/ не затрагиваются.
     */
    public void handlePersonalModDrop(List<File> files) {
        if (files == null || files.isEmpty()) {
            return;
        }
        if (busy || gameRunning) {
            showToast(Text.TOAST_CANNOT_CHANGE_MODS.tr());
            return;
        }
        List<Path> jars = new ArrayList<>();
        int ignored = 0;
        for (File file : files) {
            if (ModsView.isJarFile(file)) {
                jars.add(file.toPath());
            } else {
                ignored++;
            }
        }
        if (jars.isEmpty()) {
            showToast(Text.TOAST_DROP_JAR.tr());
            return;
        }
        int added = 0;
        int replaced = 0;
        int same = 0;
        List<String> errors = new ArrayList<>();
        for (Path jar : jars) {
            ModService.ImportResult result = ctx.modService.importPersonalMod(jar);
            switch (result.status()) {
                case ADDED -> added++;
                case REPLACED -> replaced++;
                case SAME -> same++;
                case REJECTED -> errors.add(result.fileName() + ": " + result.detail());
            }
        }
        modsView.refresh();
        if (added > 0 || replaced > 0) {
            modsView.showPersonalFilter();
        }
        List<String> parts = new ArrayList<>();
        if (added > 0) {
            parts.add(Text.MOD_IMPORT_ADDED.tr(added));
        }
        if (replaced > 0) {
            parts.add(Text.MOD_IMPORT_REPLACED.tr(replaced));
        }
        if (same > 0) {
            parts.add(Text.MOD_IMPORT_SAME.tr(same));
        }
        if (ignored > 0) {
            parts.add(Text.MOD_IMPORT_SKIPPED.tr(ignored));
        }
        if (!errors.isEmpty()) {
            parts.add(Text.MOD_IMPORT_REJECTED.tr(errors.size()));
        }
        showToast(Text.TOAST_PERSONAL_MODS.tr(String.join(", ", parts)));
        if (errors.isEmpty()) {
            return;
        }
        modalLayer.showInfo(Text.MOD_IMPORT_ERROR_TITLE.tr(),
                String.join("\n", errors) + "\n\n" + Text.MOD_IMPORT_ERROR_NOTE.tr(),
                null, null);
    }

    /** Переключает мод (.jar ↔ .jar.disabled) и обновляет список. */
    public void handleToggleMod(ModInfo mod) {
        if (mod == null) {
            return;
        }
        if (busy || gameRunning) {
            showToast(Text.TOAST_CANNOT_CHANGE_MODS.tr());
            modsView.refresh();
            return;
        }
        try {
            ModInfo updated = ctx.modService.toggleMod(mod);
            modsView.refresh();
            showToast(updated.enabled()
                    ? Text.TOAST_MOD_ENABLED.tr(updated.displayName())
                    : Text.TOAST_MOD_DISABLED.tr(updated.displayName()));
        } catch (IOException e) {
            AppLog.warn("Не удалось переключить мод " + mod.baseName() + ": " + e.getMessage());
            modsView.refresh();
            showToast(Text.TOAST_MOD_TOGGLE_FAILED.tr(e.getMessage()));
        }
    }

    /** Открывает сайт Stone Awakening (регистрация аккаунта) в браузере по умолчанию. */
    public void openRegistrationPage() {
        openUrl(AppConfig.REGISTER_URL, Text.WHAT_REGISTER_PAGE.tr());
    }

    private void openUrl(String url, String what) {
        try {
            if (java.awt.Desktop.isDesktopSupported()) {
                java.awt.Desktop desktop = java.awt.Desktop.getDesktop();
                if (desktop.isSupported(java.awt.Desktop.Action.BROWSE)) {
                    desktop.browse(java.net.URI.create(url));
                    showToast(Text.TOAST_OPENING_BROWSER.tr(what));
                    return;
                }
            }
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("win")) {
                pb = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
            } else if (os.contains("mac")) {
                pb = new ProcessBuilder("open", url);
            } else {
                pb = new ProcessBuilder("xdg-open", url);
            }
            pb.start();
            showToast(Text.TOAST_OPENING_BROWSER.tr(what));
        } catch (Exception e) {
            AppLog.warn("Не удалось открыть " + what + " (" + url + "): " + e.getMessage());
            showToast(Text.TOAST_OPEN_FAILED.tr(what, e.getMessage()));
        }
    }

    public void openGameFolder() {
        openFolder(ctx.paths.gameDir());
    }

    private void openFolder(Path dir) {
        try {
            Files.createDirectories(dir);
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder pb;
            if (os.contains("win")) {
                pb = new ProcessBuilder("explorer.exe", dir.toAbsolutePath().toString());
            } else if (os.contains("mac")) {
                pb = new ProcessBuilder("open", dir.toAbsolutePath().toString());
            } else {
                pb = new ProcessBuilder("xdg-open", dir.toAbsolutePath().toString());
            }
            pb.start();
            showToast(Text.TOAST_FOLDER_OPENED.tr(dir.toAbsolutePath()));
        } catch (Exception e) {
            AppLog.warn("Не удалось открыть папку " + dir + ": " + e.getMessage());
            showToast(Text.TOAST_FOLDER_FAILED.tr(e.getMessage()));
        }
    }

    /** Вызывается после обновления кэша скина на вкладке «Скины». */
    public void onSkinCacheUpdated() {
        if (account == null) {
            return;
        }
        accountHeader.setAccount(account);
        skinsView.refresh(account);
    }

    // ------------------------------------------------------------------
    // Тосты и геттеры для экранов
    // ------------------------------------------------------------------

    /** Показывает короткое всплывающее уведомление внизу окна. */
    public void showToast(String message) {
        if (message == null || message.isBlank()) {
            return;
        }
        toastLabel.setText(message);
        toastHideTimer.stop();
        toastBox.setOpacity(0.0);
        toastBox.setTranslateY(10);
        toastBox.setVisible(true);
        requestLayout();
        Motion.animateOpacity(toastBox, 1.0, 180, Motion.EASE_OUT);
        Motion.animateTranslate(toastBox, 0, 0, 220, Motion.EASE_OUT);
        toastTimer.playFromStart();
    }

    public Account currentAccount() {
        return account;
    }

    public boolean isGameRunning() {
        return gameRunning;
    }

    public boolean isBusy() {
        return busy;
    }

    /** Обработка клавиши Esc: закрыть меню профиля или модальное окно. */
    public void handleEscape() {
        if (accountPopup.isVisible()) {
            accountPopup.setVisible(false);
            return;
        }
        modalLayer.handleEscape();
    }

    /** Доступ к слою макета (используется QA-хуком для снимков). */
    Node contentGroup() {
        return contentGroup;
    }
}
