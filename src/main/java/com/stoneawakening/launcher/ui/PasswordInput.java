package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.i18n.Text;
import javafx.application.Platform;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.scene.Cursor;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Pane;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.util.Duration;

/**
 * Поле пароля в стиле лаунчера: скрытый ввод отображается точками (системный шрифт маски),
 * а справа внутри поля находится кнопка-«глазик» для показа/скрытия пароля.
 */
public final class PasswordInput extends Pane {

    public static final double WIDTH = 475;
    public static final double HEIGHT = 50;

    private static final Color BG_NORMAL = Color.web("#FFFCF5");
    private static final Color BG_FOCUSED = Color.web("#FFFFFF");
    private static final Color STROKE_NORMAL = Color.web("#E3D2BC");
    private static final Color STROKE_FOCUSED = Color.web("#1B8020");
    private static final Color EYE_HOVER = Color.web("#1B8020", 0.10);

    private final Rectangle bg;
    private final PasswordField maskedField;
    private final TextField visibleField;
    private final Label promptLabel;
    private final StackPane eyeButton;
    private final Rectangle eyeHover;
    private final StackPane eyeIcon;
    private final Timeline borderAnimation;

    private boolean showing;
    private boolean syncing;
    private boolean fieldFocused;
    private boolean switching;
    private Runnable onAction;

    public PasswordInput() {
        setPrefSize(WIDTH, HEIGHT);
        setMinSize(WIDTH, HEIGHT);
        setMaxSize(WIDTH, HEIGHT);
        setPickOnBounds(true);
        getProperties().put("noDrag", Boolean.TRUE);

        bg = new Rectangle(0.8, 0.8, WIDTH - 1.6, HEIGHT - 1.6);
        bg.setArcWidth(28);
        bg.setArcHeight(28);
        bg.setFill(BG_NORMAL);
        bg.setStroke(STROKE_NORMAL);
        bg.setStrokeWidth(1.6);
        bg.setMouseTransparent(true);

        double fieldX = 16;
        double fieldW = WIDTH - fieldX - 48;
        double fieldH = HEIGHT;

        maskedField = new PasswordField();
        maskedField.getStyleClass().add("password-input-field");
        maskedField.setFont(Theme.passwordMaskFont(24));
        maskedField.setPrefSize(fieldW, fieldH);
        maskedField.setMinSize(fieldW, fieldH);
        maskedField.setMaxSize(fieldW, fieldH);
        maskedField.relocate(fieldX, 0);

        visibleField = new TextField();
        visibleField.getStyleClass().add("password-input-field");
        visibleField.setFont(Theme.font(Theme.Weight.MEDIUM, 18));
        visibleField.setPrefSize(fieldW, fieldH);
        visibleField.setMinSize(fieldW, fieldH);
        visibleField.setMaxSize(fieldW, fieldH);
        visibleField.relocate(fieldX, 0);

        promptLabel = Ui.label(Text.PASSWORD_PROMPT.tr(), Theme.Weight.MEDIUM, 18, Color.web("#AAA498"));
        promptLabel.relocate(fieldX + 1, 12.5);

        // Кнопка-«глазик» в конце строки.
        eyeHover = new Rectangle(44, 46);
        eyeHover.setArcWidth(24);
        eyeHover.setArcHeight(24);
        eyeHover.setFill(EYE_HOVER);
        eyeHover.setOpacity(0);
        eyeHover.setMouseTransparent(true);

        eyeIcon = new StackPane();
        eyeIcon.setPrefSize(25, 21);
        eyeIcon.setMinSize(25, 21);
        eyeIcon.setMaxSize(25, 21);
        eyeIcon.getChildren().setAll(Icons.eye(25, 21, Theme.DARK_GREEN));

        eyeButton = new StackPane(eyeHover, eyeIcon);
        eyeButton.setPrefSize(44, 46);
        eyeButton.setMinSize(44, 46);
        eyeButton.setMaxSize(44, 46);
        eyeButton.relocate(WIDTH - 44 - 3, 2);
        eyeButton.setCursor(Cursor.HAND);
        eyeButton.setPickOnBounds(true);
        eyeButton.getProperties().put("noDrag", Boolean.TRUE);

        getChildren().addAll(bg, maskedField, visibleField, promptLabel, eyeButton);

        showing = false;
        visibleField.setVisible(false);
        visibleField.setManaged(false);

        borderAnimation = new Timeline();

        // Синхронизация текста между скрытым и открытым полем.
        maskedField.textProperty().addListener((obs, oldV, newV) -> {
            if (syncing) {
                return;
            }
            syncing = true;
            visibleField.setText(newV == null ? "" : newV);
            syncing = false;
            updatePrompt();
        });
        visibleField.textProperty().addListener((obs, oldV, newV) -> {
            if (syncing) {
                return;
            }
            syncing = true;
            maskedField.setText(newV == null ? "" : newV);
            syncing = false;
            updatePrompt();
        });

        maskedField.focusedProperty().addListener((obs, was, is) -> refreshFocus());
        visibleField.focusedProperty().addListener((obs, was, is) -> refreshFocus());
        maskedField.setOnAction(e -> fireAction());
        visibleField.setOnAction(e -> fireAction());

        disabledProperty().addListener((obs, was, disabled) -> {
            setOpacity(disabled ? 0.6 : 1.0);
            refreshFocus();
        });

        // Клик по пустой области поля (скруглённые края, отступы) фокусирует ввод.
        addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
            if (e.getButton() == MouseButton.PRIMARY && !isDisabled()
                    && (e.getTarget() == this || e.getTarget() == bg)) {
                activeField().requestFocus();
            }
        });

        eyeButton.setOnMouseEntered(e -> {
            if (isDisabled()) {
                return;
            }
            Motion.animateOpacity(eyeHover, 1.0, 140, Motion.EASE_OUT);
            Motion.animateScale(eyeIcon, 1.08, 150, Motion.EASE_OUT);
        });
        eyeButton.setOnMouseExited(e -> {
            Motion.animateOpacity(eyeHover, 0.0, 160, Motion.EASE_OUT);
            Motion.animateScale(eyeIcon, 1.0, 180, Motion.EASE_OUT);
        });
        eyeButton.setOnMousePressed(e -> {
            if (e.getButton() == MouseButton.PRIMARY && !isDisabled()) {
                Motion.animateScale(eyeIcon, 0.88, 80, Motion.EASE_OUT);
            }
        });
        eyeButton.setOnMouseReleased(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                Motion.animateScale(eyeIcon, eyeButton.isHover() ? 1.06 : 1.0, 220, Motion.SPRING);
            }
        });
        eyeButton.setOnMouseClicked(e -> {
            if (!isDisabled()) {
                toggleVisibility();
            }
            e.consume();
        });
    }

    private void fireAction() {
        if (!isDisabled() && onAction != null) {
            onAction.run();
        }
    }

    private TextField activeField() {
        return showing ? visibleField : maskedField;
    }

    private void refreshFocus() {
        if (switching) {
            return;
        }
        boolean focused = maskedField.isFocused() || visibleField.isFocused();
        if (focused == fieldFocused) {
            updatePrompt();
            return;
        }
        fieldFocused = focused;
        borderAnimation.stop();
        borderAnimation.getKeyFrames().setAll(new KeyFrame(Duration.millis(150),
                new KeyValue(bg.strokeProperty(), focused ? STROKE_FOCUSED : STROKE_NORMAL, Motion.EASE_OUT),
                new KeyValue(bg.fillProperty(), focused ? BG_FOCUSED : BG_NORMAL, Motion.EASE_OUT)));
        borderAnimation.play();
        updatePrompt();
    }

    private void updatePrompt() {
        promptLabel.setVisible(getText().isEmpty());
    }

    /** Показывает или скрывает пароль, не снимая фокус с поля. */
    public void toggleVisibility() {
        boolean hadFocus = fieldFocused || maskedField.isFocused() || visibleField.isFocused();
        boolean show = !showing;
        showing = show;
        switching = true;
        maskedField.setVisible(!show);
        maskedField.setManaged(!show);
        visibleField.setVisible(show);
        visibleField.setManaged(show);
        eyeIcon.getChildren().setAll(show
                ? Icons.eyeOff(25, 21, Theme.DARK_GREEN)
                : Icons.eye(25, 21, Theme.DARK_GREEN));
        updatePrompt();
        TextField target = activeField();
        if (hadFocus) {
            target.requestFocus();
        }
        switching = false;
        fieldFocused = false;
        refreshFocus();
        if (hadFocus) {
            Platform.runLater(() -> {
                target.requestFocus();
                target.positionCaret(target.getText() == null ? 0 : target.getText().length());
            });
        }
    }

    public boolean isShowingPassword() {
        return showing;
    }

    public String getText() {
        String text = maskedField.getText();
        return text == null ? "" : text;
    }

    public void setText(String text) {
        String value = text == null ? "" : text;
        syncing = true;
        maskedField.setText(value);
        visibleField.setText(value);
        syncing = false;
        updatePrompt();
    }

    public void clear() {
        setText("");
    }

    public void setOnAction(Runnable onAction) {
        this.onAction = onAction;
    }

    /** Переводит фокус в поле и ставит курсор в конец. */
    public void requestInputFocus() {
        TextField target = activeField();
        target.requestFocus();
        target.positionCaret(getText().length());
    }

    @Override
    protected void layoutChildren() {
        // Pane не раскладывает дочерние узлы сам при переопределённом layoutChildren,
        // поэтому поле ввода, подсказку и кнопку-«глазик» раскладываем вручную.
        double w = getWidth() > 0 ? getWidth() : WIDTH;
        double h = getHeight() > 0 ? getHeight() : HEIGHT;
        bg.setX(0.8);
        bg.setY(0.8);
        bg.setWidth(Math.max(0, w - 1.6));
        bg.setHeight(Math.max(0, h - 1.6));

        double fieldX = 16;
        double fieldW = Math.max(10, w - fieldX - 48);
        maskedField.resizeRelocate(fieldX, 0, fieldW, h);
        visibleField.resizeRelocate(fieldX, 0, fieldW, h);

        promptLabel.autosize();
        promptLabel.relocate(fieldX + 1, (h - promptLabel.getHeight()) / 2.0);

        eyeButton.resizeRelocate(w - 44 - 3, (h - 46) / 2.0, 44, 46);
    }
}
