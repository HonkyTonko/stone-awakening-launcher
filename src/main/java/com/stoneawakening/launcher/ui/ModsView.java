package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.LauncherContext;
import com.stoneawakening.launcher.model.ModInfo;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.effect.DropShadow;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;
import javafx.scene.shape.StrokeLineCap;
import javafx.scene.text.TextAlignment;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Вкладка «Моды»: серверные и личные моды, поиск и переключатели.
 * Содержимое занимает левую кремовую колонку (543 px), иллюстрация справа не перекрывается.
 */
public final class ModsView extends Pane {

    private static final double COL_X = 164;
    private static final double COL_W = 543;
    private static final double PANEL_Y = 372;
    private static final double PANEL_H = 532;
    private static final double INNER_W = COL_W - 24;

    private final LauncherRoot root;
    private final LauncherContext ctx;

    private enum Filter { SERVER, PERSONAL }

    private Filter filter = Filter.SERVER;
    private List<ModInfo> allMods = List.of();

    private final TabButton serverTab;
    private final TabButton personalTab;
    private final TextField searchField;
    private final VBox listBox;
    private final ScrollPane scrollPane;
    private final StackPane emptyBox;
    private final Label emptyTitle;
    private final Label emptyText;
    private final Pane dropOverlay;
    private final Image grassImage;
    private boolean dropHighlighted;

    public ModsView(LauncherRoot root, LauncherContext ctx) {
        this.root = root;
        this.ctx = ctx;
        setPrefSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMinSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setMaxSize(AppConfig.DESIGN_WIDTH, AppConfig.DESIGN_HEIGHT);
        setPickOnBounds(false);

        Image grass = null;
        try (var in = ModsView.class.getResourceAsStream("/assets/ui/grass_block.png")) {
            if (in != null) {
                grass = new Image(in);
            }
        } catch (Exception ignored) {
            // без иконки списка интерфейс продолжает работать
        }
        grassImage = grass;

        var title = Ui.fittedUniform("Моды", Theme.Weight.EXTRABOLD, 68, 168, 138, 430, 58,
                Theme.DARK_GREEN);
        var subtitle = Ui.label("Серверные обновляются сами, личные — перетащите .jar сюда.",
                Theme.Weight.REGULAR, 15, Theme.MUTED);
        subtitle.relocate(170, 208);

        serverTab = new TabButton(COL_X, 234, 46, () -> {
            if (filter != Filter.SERVER) {
                filter = Filter.SERVER;
                rebuildList();
            }
        });
        personalTab = new TabButton(COL_X + 234 + 10, 190, 46, () -> {
            if (filter != Filter.PERSONAL) {
                filter = Filter.PERSONAL;
                rebuildList();
            }
        });

        // Поиск
        double searchY = 314;
        double refreshSize = 46;
        double searchW = COL_W - refreshSize - 10;
        Pane searchBox = new Pane();
        searchBox.setPrefSize(searchW, refreshSize);
        searchBox.setMinSize(searchW, refreshSize);
        searchBox.setMaxSize(searchW, refreshSize);
        searchBox.relocate(COL_X, searchY);
        Rectangle searchBg = Ui.rounded(0, 0, searchW, refreshSize, 30, Theme.CARD_FILL, Theme.BORDER, 1.8);
        searchBg.setMouseTransparent(true);
        Node searchIcon = Icons.search(19, 19, Theme.MUTED_DARK);
        searchIcon.relocate(16, 13.5);

        searchField = new TextField();
        searchField.setPromptText("Поиск по модам...");
        searchField.getStyleClass().add("mod-search-field");
        searchField.setFont(Theme.font(Theme.Weight.MEDIUM, 15.5));
        searchField.setPrefSize(searchW - 56, 30);
        searchField.setMinSize(searchW - 56, 30);
        searchField.setMaxSize(searchW - 56, 30);
        searchField.relocate(46, 8);
        searchField.textProperty().addListener((obs, oldV, newV) -> rebuildList());
        searchBox.getChildren().addAll(searchBg, searchIcon, searchField);

        // Кнопка обновления списка
        Pane refreshButton = new Pane();
        refreshButton.setPrefSize(refreshSize, refreshSize);
        refreshButton.setMinSize(refreshSize, refreshSize);
        refreshButton.setMaxSize(refreshSize, refreshSize);
        refreshButton.relocate(COL_X + COL_W - refreshSize, searchY);
        refreshButton.setCursor(Cursor.HAND);
        refreshButton.getProperties().put("noDrag", Boolean.TRUE);
        Rectangle refreshBg = Ui.rounded(1, 1, refreshSize - 2, refreshSize - 2, 30,
                Theme.CARD_FILL, Theme.BORDER, 1.8);
        refreshBg.setMouseTransparent(true);
        Node refreshIcon = Icons.refresh(22, 22, Theme.DARK_GREEN);
        refreshIcon.relocate(11, 11);
        refreshButton.getChildren().addAll(refreshBg, refreshIcon);
        refreshButton.setOnMouseEntered(e -> Motion.animateStroke(refreshBg, Theme.BORDER_STRONG, 160, Motion.EASE_OUT));
        refreshButton.setOnMouseExited(e -> Motion.animateStroke(refreshBg, Theme.BORDER, 180, Motion.EASE_OUT));
        refreshButton.setOnMouseClicked(e -> {
            refresh();
            Motion.animateRotate(refreshIcon, refreshIcon.getRotate() + 360, 420, Motion.EASE_OUT);
            root.showToast("Список модов обновлён");
        });
        Motion.pressable(refreshButton, 1.06, 0.92);
        Tooltip.install(refreshButton, new Tooltip("Пересканировать папку mods"));
        Motion.pressable(serverTab, 1.015, 0.965);
        Motion.pressable(personalTab, 1.015, 0.965);

        // Панель списка (непрозрачная, чтобы иллюстрация не просвечивала сквозь строки)
        Rectangle panelBg = Ui.rounded(COL_X, PANEL_Y, COL_W, PANEL_H, 44,
                Theme.CARD_FILL, Theme.BORDER, 1.8);
        panelBg.setEffect(new DropShadow(18, 0, 6, Color.rgb(95, 65, 30, 0.10)));
        panelBg.setMouseTransparent(true);

        listBox = new VBox(10);
        listBox.setFillWidth(true);
        listBox.setPadding(new Insets(4, 6, 8, 4));

        double inner = PANEL_H - 24;
        scrollPane = new ScrollPane(listBox);
        scrollPane.getStyleClass().add("mods-scroll");
        scrollPane.setFitToWidth(true);
        scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scrollPane.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scrollPane.setPrefSize(INNER_W, inner);
        scrollPane.setMinSize(INNER_W, inner);
        scrollPane.setMaxSize(INNER_W, inner);
        scrollPane.relocate(COL_X + 12, PANEL_Y + 12);
        scrollPane.setPannable(true);

        // Пустое состояние
        emptyBox = new StackPane();
        emptyBox.setPrefSize(INNER_W, inner);
        emptyBox.setMinSize(INNER_W, inner);
        emptyBox.setMaxSize(INNER_W, inner);
        emptyBox.relocate(COL_X + 12, PANEL_Y + 12);
        emptyBox.setMouseTransparent(true);

        VBox emptyContent = new VBox(10);
        emptyContent.setAlignment(Pos.CENTER);
        emptyContent.setMaxWidth(400);
        if (grass != null) {
            ImageView grassView = new ImageView(grass);
            grassView.setFitWidth(70);
            grassView.setFitHeight(73);
            grassView.setPreserveRatio(false);
            grassView.setOpacity(0.9);
            emptyContent.getChildren().add(grassView);
        }
        emptyTitle = Ui.label("Пока нет модов", Theme.Weight.EXTRABOLD, 24, Theme.DARK_GREEN);
        emptyText = Ui.wrappingLabel("", Theme.Weight.REGULAR, 14.5, Theme.MUTED);
        emptyText.setMaxWidth(380);
        emptyText.setTextAlignment(TextAlignment.CENTER);
        emptyText.setAlignment(Pos.CENTER);
        emptyContent.getChildren().addAll(emptyTitle, emptyText);
        emptyBox.getChildren().add(emptyContent);

        // Подсветка зоны списка, когда игрок перетаскивает .jar-файлы на вкладку «Моды».
        dropOverlay = new Pane();
        dropOverlay.setId("mods-drop-overlay");
        dropOverlay.setPrefSize(COL_W, PANEL_H);
        dropOverlay.setMinSize(COL_W, PANEL_H);
        dropOverlay.setMaxSize(COL_W, PANEL_H);
        dropOverlay.relocate(COL_X, PANEL_Y);
        dropOverlay.setMouseTransparent(true);
        dropOverlay.setVisible(false);
        dropOverlay.setPickOnBounds(false);
        Rectangle dropFill = Ui.rounded(0, 0, COL_W, PANEL_H, 44,
                Color.web("#EFF7E5", 0.94), Theme.PLAY_GREEN, 2.8);
        dropFill.getStrokeDashArray().setAll(12.0, 9.0);
        dropFill.setStrokeLineCap(StrokeLineCap.ROUND);
        Label dropLabel = Ui.label("Отпустите .jar, чтобы добавить личный мод", Theme.Weight.BOLD, 20, Theme.DARK_GREEN);
        dropLabel.setAlignment(Pos.CENTER);
        dropOverlay.getChildren().addAll(dropFill, dropLabel);

        getChildren().addAll(title, subtitle, serverTab, personalTab, searchBox, refreshButton,
                panelBg, scrollPane, emptyBox, dropOverlay);
    }

    /** true, если файл — существующий .jar (его можно перетащить во вкладку «Моды»). */
    public static boolean isJarFile(File file) {
        return file != null && file.isFile()
                && file.getName().toLowerCase(Locale.ROOT).endsWith(".jar");
    }

    /** Подсветка зоны списка во время перетаскивания .jar. */
    public void setDropHighlight(boolean on) {
        dropHighlighted = on;
        dropOverlay.setVisible(on);
    }

    public boolean isDropHighlighted() {
        return dropHighlighted;
    }

    /** Переключает вкладку на «Личные» — например, после добавления мода перетаскиванием. */
    public void showPersonalFilter() {
        if (filter != Filter.PERSONAL) {
            filter = Filter.PERSONAL;
            rebuildList();
        }
    }

    /** Перечитывает mods/ и обновляет список и счётчики вкладок. */
    public void refresh() {
        allMods = new ArrayList<>(ctx.modService.scanMods());
        rebuildList();
    }

    private void rebuildList() {
        long serverCount = allMods.stream().filter(ModInfo::serverManaged).count();
        long personalCount = allMods.size() - serverCount;
        serverTab.update(filter == Filter.SERVER, "Серверные  ·  " + serverCount);
        personalTab.update(filter == Filter.PERSONAL, "Личные  ·  " + personalCount);

        String query = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        List<ModInfo> visible = new ArrayList<>();
        for (ModInfo mod : allMods) {
            boolean matchesFilter = filter == Filter.SERVER ? mod.serverManaged() : !mod.serverManaged();
            if (!matchesFilter) {
                continue;
            }
            if (query.isEmpty() || haystack(mod).contains(query)) {
                visible.add(mod);
            }
        }

        listBox.getChildren().clear();
        boolean locked = root.isGameRunning() || root.isBusy();
        for (ModInfo mod : visible) {
            listBox.getChildren().add(buildCard(mod, locked));
        }

        boolean empty = visible.isEmpty();
        emptyBox.setVisible(empty);
        scrollPane.setVisible(!empty);
        if (empty) {
            if (allMods.isEmpty()) {
                emptyTitle.setText("Пока нет модов");
                emptyText.setText("Серверные моды появятся здесь после первой синхронизации, "
                        + "а личные можно перетащить сюда или положить в папку mods.");
            } else if (!query.isEmpty()) {
                emptyTitle.setText("Ничего не найдено");
                emptyText.setText("Попробуйте изменить запрос или переключить вкладку.");
            } else if (filter == Filter.SERVER) {
                emptyTitle.setText("Серверных модов пока нет");
                emptyText.setText("Они появятся после синхронизации сборки с manifest.json. "
                        + "Личные моды ищутся на соседней вкладке.");
            } else {
                emptyTitle.setText("Личных модов пока нет");
                emptyText.setText("Перетащите .jar-файл на эту вкладку или положите его в папку mods — "
                        + "он появится здесь, и его можно будет включать и выключать.");
            }
        }
    }

    private static String haystack(ModInfo mod) {
        return (mod.displayName() + " " + mod.baseName() + " " + mod.version() + " "
                + mod.description()).toLowerCase(Locale.ROOT);
    }

    private Node buildCard(ModInfo mod, boolean locked) {
        HBox card = new HBox(12);
        card.getStyleClass().add("mod-card");
        card.setAlignment(Pos.CENTER_LEFT);
        card.setMinHeight(98);
        card.setMaxWidth(Double.MAX_VALUE);

        StackPane iconTile = new StackPane();
        iconTile.getStyleClass().add("mod-icon-tile");
        iconTile.setPrefSize(52, 52);
        iconTile.setMinSize(52, 52);
        iconTile.setMaxSize(52, 52);
        if (grassImage != null) {
            ImageView grassView = new ImageView(grassImage);
            grassView.setFitWidth(38);
            grassView.setFitHeight(40);
            grassView.setPreserveRatio(false);
            grassView.setSmooth(true);
            iconTile.getChildren().add(grassView);
        } else {
            Label jar = Ui.label("JAR", Theme.Weight.EXTRABOLD, 14, Theme.DARK_GREEN);
            iconTile.getChildren().add(jar);
        }

        VBox textBox = new VBox(3);
        textBox.setAlignment(Pos.CENTER_LEFT);
        textBox.setPrefWidth(318);
        textBox.setMinWidth(318);
        textBox.setMaxWidth(318);

        HBox nameRow = new HBox(8);
        nameRow.setAlignment(Pos.CENTER_LEFT);
        Label name = new Label(mod.displayName());
        name.setFont(Theme.font(Theme.Weight.BOLD, 19.5));
        name.setTextFill(Color.web("#0B4A17"));
        name.setMaxWidth(232);
        Label badge = new Label(mod.serverManaged() ? "Серверный" : "Личный");
        badge.getStyleClass().add(mod.serverManaged() ? "mod-badge-server" : "mod-badge-personal");
        badge.setMinWidth(Region.USE_PREF_SIZE);
        nameRow.getChildren().addAll(name, badge);

        StringBuilder metaText = new StringBuilder(mod.metaLine());
        if (!mod.enabled()) {
            metaText.append("  ·  отключён");
        } else if (!mod.serverManaged()) {
            metaText.append("  ·  файл игрока");
        }
        Label meta = new Label(metaText.toString());
        meta.setFont(Theme.font(Theme.Weight.MEDIUM, 13));
        meta.setTextFill(mod.enabled() ? Theme.MUTED : Theme.WARNING);
        meta.setMaxWidth(318);
        Tooltip.install(meta, new Tooltip(metaText.toString()));

        String description = mod.description();
        if (description == null || description.isBlank()) {
            description = mod.serverManaged()
                    ? "Серверный мод сборки. При обновлении сохраняется выбранное состояние включения."
                    : "Личный мод игрока. Лаунчер не изменяет и не удаляет этот файл.";
        }
        Label desc = new Label(description);
        desc.setFont(Theme.font(Theme.Weight.REGULAR, 13));
        desc.setTextFill(Color.web("#77756C"));
        desc.setWrapText(true);
        desc.setMaxWidth(318);
        desc.setPrefWidth(318);
        textBox.getChildren().addAll(nameRow, meta, desc);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        ToggleSwitch toggle = new ToggleSwitch(mod.enabled());
        toggle.setTooltip(new Tooltip(mod.enabled() ? "Отключить мод" : "Включить мод"));
        toggle.setLocked(locked);
        toggle.setOnToggle(on -> root.handleToggleMod(mod));

        card.getChildren().addAll(iconTile, textBox, spacer, toggle);
        return card;
    }

    /** Кнопка-вкладка «Серверные» / «Личные». */
    private static final class TabButton extends Pane {
        private static final double Y = 260.0;
        private final Rectangle bg;
        private final Label label;
        private final double w;
        private final double h;

        TabButton(double x, double w, double h, Runnable onClick) {
            this.w = w;
            this.h = h;
            setPrefSize(w, h);
            setMinSize(w, h);
            setMaxSize(w, h);
            setLayoutX(x);
            setLayoutY(Y);
            setCursor(Cursor.HAND);
            setPickOnBounds(true);
            getProperties().put("noDrag", Boolean.TRUE);

            bg = new Rectangle(0, 0, w, h);
            bg.setStrokeWidth(1.8);
            bg.setMouseTransparent(true);

            label = new Label("");
            label.setFont(Theme.font(Theme.Weight.BOLD, 16.5));
            label.setAlignment(Pos.CENTER);
            label.setPrefSize(w, h);
            label.setMouseTransparent(true);

            getChildren().addAll(bg, label);
            setOnMouseClicked(e -> {
                onClick.run();
                e.consume();
            });
            update(false, "");
        }

        void update(boolean active, String text) {
            label.setText(text);
            bg.setArcWidth(Math.min(30, h));
            bg.setArcHeight(Math.min(30, h));
            if (active) {
                bg.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                        new Stop(0, Color.web("#1E8924")), new Stop(1, Color.web("#1A7D1F"))));
                bg.setStroke(Color.TRANSPARENT);
                label.setTextFill(Color.WHITE);
            } else {
                bg.setFill(Theme.CARD_FILL);
                bg.setStroke(Theme.BORDER);
                label.setTextFill(Theme.DARK_GREEN);
            }
        }
    }
}
