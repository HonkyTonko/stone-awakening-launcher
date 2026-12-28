package com.stoneawakening.launcher.ui;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.control.TextArea;
import javafx.scene.effect.DropShadow;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Circle;

import java.util.List;

/** Модальные окна лаунчера: отчёт об ошибке, подтверждение обновления, информация. */
public final class ModalLayer extends StackPane {

    private Runnable escapeAction;
    private boolean showing;

    public ModalLayer() {
        setAlignment(Pos.CENTER);
        setStyle("-fx-background-color: rgba(9, 24, 13, 0.50);");
        setVisible(false);
        setManaged(false);
        setPickOnBounds(true);
        // Клики по затемнению не должны проходить к лаунчеру.
        setOnMouseClicked(e -> e.consume());
    }

    public boolean isShowing() {
        return showing;
    }

    public void handleEscape() {
        if (showing && escapeAction != null) {
            escapeAction.run();
        }
    }

    public void hide() {
        showing = false;
        escapeAction = null;
        getChildren().clear();
        setOpacity(1.0);
        setVisible(false);
        applyLayout();
    }

    private void show(Node card, Runnable escapeAction) {
        this.escapeAction = escapeAction;
        showing = true;
        getChildren().setAll(card);
        setVisible(true);
        applyLayout();
        // Плавное появление: затемнение проявляется, карточка всплывает с лёгким увеличением.
        setOpacity(0);
        card.setOpacity(0);
        card.setScaleX(0.95);
        card.setScaleY(0.95);
        card.setTranslateY(14);
        Motion.animateOpacity(this, 1.0, 180, Motion.EASE_OUT);
        Motion.animateOpacity(card, 1.0, 190, Motion.EASE_OUT);
        Motion.animateScale(card, 1.0, 300, Motion.SPRING);
        Motion.animateTranslate(card, 0, 0, 230, Motion.EASE_OUT);
    }

    /**
     * Слой остаётся неуправляемым (unmanaged), чтобы Pane-родитель не сжимал его до размера
     * карточки: размеры и позицию задаёт LauncherRoot.layoutChildren (центрирование по окну).
     */
    private void applyLayout() {
        if (getParent() != null) {
            getParent().requestLayout();
        }
        requestLayout();
    }

    // ------------------------------------------------------------------
    // Отчёт об ошибке
    // ------------------------------------------------------------------

    public void showCrashReport(String title, String subtitle, List<String> lastLines) {
        String log = (lastLines == null || lastLines.isEmpty())
                ? "(Лог пуст — игра не успела ничего вывести.)"
                : String.join(System.lineSeparator(), lastLines);

        VBox card = newCard(900);
        card.setPrefWidth(900);
        card.setMaxWidth(900);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        StackPane iconBadge = iconBadge(Color.web("#F8E1DB"), Theme.ERROR, "!");
        VBox titles = new VBox(3);
        Label titleLabel = new Label(title == null ? "Отчёт об ошибке" : title);
        titleLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 29));
        titleLabel.setTextFill(Theme.DARK_GREEN);
        Label subtitleLabel = Ui.wrappingLabel(subtitle == null ? "" : subtitle, Theme.Weight.REGULAR, 15, Theme.MUTED);
        subtitleLabel.setPrefWidth(740);
        titles.getChildren().addAll(titleLabel, subtitleLabel);
        HBox.setHgrow(titles, Priority.ALWAYS);
        header.getChildren().addAll(iconBadge, titles);

        TextArea logArea = new TextArea(log);
        logArea.getStyleClass().add("crash-log");
        logArea.setEditable(false);
        logArea.setWrapText(false);
        logArea.setPrefHeight(360);
        logArea.setPrefWidth(840);
        logArea.setMaxWidth(Double.MAX_VALUE);
        VBox.setVgrow(logArea, Priority.ALWAYS);

        Label caption = Ui.label("Последние 100 строк вывода игры", Theme.Weight.MEDIUM, 13.5, Theme.MUTED);

        Button copy = new Button("Скопировать лог в буфер обмена");
        copy.getStyleClass().add("ui-button-primary");
        copy.setFont(Theme.font(Theme.Weight.BOLD, 16));
        copy.setTextFill(Color.WHITE);
        copy.setPrefHeight(48);
        copy.setFocusTraversable(false);
        copy.setOnAction(e -> {
            ClipboardContent content = new ClipboardContent();
            content.putString(log);
            Clipboard.getSystemClipboard().setContent(content);
            copy.setText("Лог скопирован в буфер");
        });

        Button close = new Button("Закрыть");
        close.getStyleClass().add("ui-button-secondary");
        close.setFont(Theme.font(Theme.Weight.BOLD, 16));
        close.setTextFill(Theme.DARK_GREEN);
        close.setPrefHeight(48);
        close.setPrefWidth(130);
        close.setFocusTraversable(false);
        close.setOnAction(e -> hide());

        Motion.pressable(copy, 1.03, 0.96);
        Motion.pressable(close, 1.03, 0.96);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox footer = new HBox(12, caption, spacer, copy, close);
        footer.setAlignment(Pos.CENTER_LEFT);

        card.getChildren().addAll(header, logArea, footer);
        show(card, this::hide);
    }

    // ------------------------------------------------------------------
    // Подтверждение обновления лаунчера
    // ------------------------------------------------------------------

    public void showUpdateAvailable(String currentVersion, String newVersion, Runnable onUpdate, Runnable onLater) {
        showUpdateAvailable(currentVersion, newVersion, null, false, onUpdate, onLater);
    }

    /**
     * Окно доступного обновления лаунчера.
     *
     * @param notes    заметки к релизу (launcherNotes из manifest.json), могут быть null
     * @param required true — обновление обязательное (minLauncherVersion), кнопки «Позже» нет
     */
    public void showUpdateAvailable(String currentVersion, String newVersion, String notes, boolean required,
                                    Runnable onUpdate, Runnable onLater) {
        Runnable later = () -> {
            hide();
            if (onLater != null) {
                onLater.run();
            }
        };

        VBox card = newCard(590);
        card.setPrefWidth(590);
        card.setMaxWidth(590);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        StackPane iconBadge = iconBadge(Color.web("#DDEFD3"), Icons.arrowUp(22, 24, Theme.DARK_GREEN));
        VBox titles = new VBox(4);
        Label titleLabel = new Label(required ? "Требуется обновление лаунчера" : "Доступно обновление лаунчера");
        titleLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 27));
        titleLabel.setTextFill(Theme.DARK_GREEN);
        Label versionLabel = Ui.label("Установлена версия " + currentVersion + "  ·  новая версия " + newVersion,
                Theme.Weight.MEDIUM, 15, Theme.MUTED);
        titles.getChildren().addAll(titleLabel, versionLabel);
        header.getChildren().addAll(iconBadge, titles);

        Label text = Ui.wrappingLabel(
                "Лаунчер скачает установщик новой версии, проверит его SHA-256, тихо установит и перезапустится. "
                        + "Моды, конфиги, миры и личные файлы игрока останутся нетронутыми.",
                Theme.Weight.REGULAR, 15.5, Theme.MUTED_DARK);
        text.setPrefWidth(520);

        card.getChildren().addAll(header, text);
        if (notes != null && !notes.isBlank()) {
            Label notesTitle = Ui.label("Что нового", Theme.Weight.BOLD, 14, Theme.DARK_GREEN);
            Label notesLabel = Ui.wrappingLabel(notes.trim(), Theme.Weight.REGULAR, 14, Theme.MUTED_DARK);
            notesLabel.setPrefWidth(520);
            notesLabel.setMaxHeight(150);
            card.getChildren().addAll(notesTitle, notesLabel);
        }
        if (required) {
            Label requiredNote = Ui.wrappingLabel(
                    "Эта версия больше не поддерживается сервером — обновление обязательно для продолжения игры.",
                    Theme.Weight.MEDIUM, 14, Theme.ERROR);
            requiredNote.setPrefWidth(520);
            card.getChildren().add(requiredNote);
        }

        Button laterButton = new Button("Позже");
        laterButton.getStyleClass().add("ui-button-secondary");
        laterButton.setFont(Theme.font(Theme.Weight.BOLD, 16));
        laterButton.setTextFill(Theme.DARK_GREEN);
        laterButton.setPrefSize(140, 48);
        laterButton.setFocusTraversable(false);
        laterButton.setOnAction(e -> later.run());

        Button updateButton = new Button("Обновить и перезапустить");
        updateButton.getStyleClass().add("ui-button-primary");
        updateButton.setFont(Theme.font(Theme.Weight.BOLD, 16));
        updateButton.setTextFill(Color.WHITE);
        updateButton.setPrefHeight(48);
        updateButton.setFocusTraversable(false);
        updateButton.setOnAction(e -> {
            hide();
            if (onUpdate != null) {
                onUpdate.run();
            }
        });

        Motion.pressable(laterButton, 1.03, 0.96);
        Motion.pressable(updateButton, 1.03, 0.96);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(12, spacer);
        if (!required) {
            buttons.getChildren().add(laterButton);
        }
        buttons.getChildren().add(updateButton);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        card.getChildren().add(buttons);
        show(card, required ? null : later);
    }

    /** Окно ошибки синхронизации серверных файлов с кнопками «Повторить» и «Отмена». */
    public void showSyncError(String message, List<String> errors, Runnable onRetry) {
        VBox card = newCard(640);
        card.setPrefWidth(640);
        card.setMaxWidth(640);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        StackPane iconBadge = iconBadge(Color.web("#F8E1DB"), Theme.ERROR, "!");
        Label titleLabel = new Label("Не удалось обновить серверные файлы");
        titleLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 25));
        titleLabel.setTextFill(Theme.DARK_GREEN);
        header.getChildren().addAll(iconBadge, titleLabel);

        Label text = Ui.wrappingLabel(
                message == null || message.isBlank()
                        ? "Лаунчер не смог синхронизировать моды и конфиги сервера. Игра не запущена, чтобы не повредить сборку."
                        : message,
                Theme.Weight.REGULAR, 15.5, Theme.MUTED_DARK);
        text.setPrefWidth(570);
        card.getChildren().addAll(header, text);

        if (errors != null && !errors.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (String error : errors) {
                if (error == null || error.isBlank()) {
                    continue;
                }
                if (shown >= 8) {
                    sb.append("… и ещё ").append(errors.size() - shown).append(" ошибок (см. logs\\launcher.log)");
                    break;
                }
                if (sb.length() > 0) {
                    sb.append('\n');
                }
                sb.append("• ").append(error);
                shown++;
            }
            if (sb.length() > 0) {
                javafx.scene.control.TextArea area = new javafx.scene.control.TextArea(sb.toString());
                area.getStyleClass().add("crash-log");
                area.setEditable(false);
                area.setWrapText(true);
                area.setPrefHeight(150);
                area.setPrefWidth(570);
                area.setMaxWidth(Double.MAX_VALUE);
                card.getChildren().add(area);
            }
        }

        Label hint = Ui.label("Проверьте подключение к интернету и повторите попытку.", Theme.Weight.MEDIUM, 13.5, Theme.MUTED);
        Button cancel = new Button("Отмена");
        cancel.getStyleClass().add("ui-button-secondary");
        cancel.setFont(Theme.font(Theme.Weight.BOLD, 16));
        cancel.setTextFill(Theme.DARK_GREEN);
        cancel.setPrefSize(130, 48);
        cancel.setFocusTraversable(false);
        cancel.setOnAction(e -> hide());

        Button retry = new Button("Повторить");
        retry.getStyleClass().add("ui-button-primary");
        retry.setFont(Theme.font(Theme.Weight.BOLD, 16));
        retry.setTextFill(Color.WHITE);
        retry.setPrefSize(160, 48);
        retry.setFocusTraversable(false);
        retry.setOnAction(e -> {
            hide();
            if (onRetry != null) {
                onRetry.run();
            }
        });
        Motion.pressable(cancel, 1.03, 0.96);
        Motion.pressable(retry, 1.03, 0.96);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(12, hint, spacer, cancel, retry);
        buttons.setAlignment(Pos.CENTER_LEFT);
        card.getChildren().add(buttons);
        show(card, this::hide);
    }

    // ------------------------------------------------------------------
    // Прогресс обновления / информационное окно
    // ------------------------------------------------------------------

    public void showUpdateProgress(String title, String stage, double progress) {
        VBox card = newCard(590);
        card.setPrefWidth(590);
        card.setMaxWidth(590);

        Label titleLabel = new Label(title == null ? "Обновление лаунчера" : title);
        titleLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 27));
        titleLabel.setTextFill(Theme.DARK_GREEN);
        Label stageLabel = new Label(stage == null ? "" : stage);
        stageLabel.setFont(Theme.font(Theme.Weight.MEDIUM, 15.5));
        stageLabel.setTextFill(Theme.MUTED_DARK);

        ProgressBar bar = new ProgressBar(Math.max(0, Math.min(1, progress)));
        bar.getStyleClass().add("update-progress");
        bar.setPrefWidth(520);
        bar.setMaxWidth(Double.MAX_VALUE);

        card.getChildren().addAll(titleLabel, stageLabel, bar);
        show(card, null);
    }

    public void updateProgress(String stage, double progress) {
        if (!showing) {
            return;
        }
        for (Node node : getChildren()) {
            if (node instanceof VBox card) {
                for (Node child : card.getChildren()) {
                    if (child instanceof ProgressBar bar) {
                        bar.setProgress(Math.max(0, Math.min(1, progress)));
                    } else if (child instanceof Label label && label.getFont().getSize() < 20) {
                        label.setText(stage == null ? "" : stage);
                    }
                }
            }
        }
    }

    public void showInfo(String title, String message, Node extra, Runnable onClose) {
        Runnable closer = () -> {
            hide();
            if (onClose != null) {
                onClose.run();
            }
        };

        VBox card = newCard(590);
        card.setPrefWidth(590);
        card.setMaxWidth(590);

        HBox header = new HBox(16);
        header.setAlignment(Pos.CENTER_LEFT);
        StackPane iconBadge = iconBadge(Color.web("#DDEFD3"), Theme.DARK_GREEN, "i");
        Label titleLabel = new Label(title == null ? "" : title);
        titleLabel.setFont(Theme.font(Theme.Weight.EXTRABOLD, 27));
        titleLabel.setTextFill(Theme.DARK_GREEN);
        header.getChildren().addAll(iconBadge, titleLabel);

        Label text = Ui.wrappingLabel(message == null ? "" : message, Theme.Weight.REGULAR, 15.5, Theme.MUTED_DARK);
        text.setPrefWidth(520);

        Button ok = new Button("Закрыть");
        ok.getStyleClass().add("ui-button-primary");
        ok.setFont(Theme.font(Theme.Weight.BOLD, 16));
        ok.setTextFill(Color.WHITE);
        ok.setPrefSize(140, 48);
        ok.setFocusTraversable(false);
        ok.setOnAction(e -> closer.run());
        Motion.pressable(ok, 1.03, 0.96);

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        HBox buttons = new HBox(12, spacer, ok);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        card.getChildren().add(header);
        if (extra != null) {
            card.getChildren().add(extra);
        }
        card.getChildren().addAll(text, buttons);
        show(card, closer);
    }

    private VBox newCard(double width) {
        VBox card = new VBox(18);
        card.setPadding(new Insets(26, 30, 24, 30));
        card.setStyle("-fx-background-color: #FFF9EF; -fx-background-radius: 24px; "
                + "-fx-border-color: #E7D7C4; -fx-border-radius: 24px; -fx-border-width: 1.8px;");
        card.setEffect(new DropShadow(44, 0, 18, Color.rgb(3, 18, 8, 0.42)));
        card.setMaxHeight(Region.USE_PREF_SIZE);
        card.setOnMouseClicked(javafx.event.Event::consume);
        return card;
    }

    private static StackPane iconBadge(Color background, Color foreground, String symbol) {
        Label label = new Label(symbol);
        label.setFont(Theme.font(Theme.Weight.BLACK, 25));
        label.setTextFill(foreground);
        label.setMouseTransparent(true);
        return badge(background, label);
    }

    private static StackPane iconBadge(Color background, Node symbol) {
        return badge(background, symbol);
    }

    private static StackPane badge(Color background, Node symbol) {
        Circle circle = new Circle(24, background);
        StackPane pane = new StackPane(circle, symbol);
        pane.setMinSize(48, 48);
        pane.setPrefSize(48, 48);
        pane.setMaxSize(48, 48);
        return pane;
    }
}
