package com.stoneawakening.launcher.ui;

import com.stoneawakening.launcher.AppConfig;
import com.stoneawakening.launcher.i18n.Text;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextFormatter;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.paint.CycleMethod;
import javafx.scene.paint.LinearGradient;
import javafx.scene.paint.Stop;
import javafx.scene.shape.Rectangle;

/** Форма входа: никнейм, пароль с «глазиком», «Запомнить меня», «Войти» и «Зарегистрироваться на сайте». */
public final class LoginPanel extends Pane {

    public static final double WIDTH = 543;
    public static final double HEIGHT = 492;

    public interface Listener {
        void onLogin(String login, String password, boolean remember);

        /** Открыть страницу регистрации на сайте Stone Awakening. */
        void onRegister();
    }

    private final Listener listener;
    private final TextField loginField;
    private final PasswordInput passwordInput;
    private final CheckBox rememberCheck;
    private final Label messageLabel;
    private final Button loginButton;
    private final Button registerButton;
    private boolean busy;

    public LoginPanel(Listener listener) {
        this.listener = listener;
        setPrefSize(WIDTH, HEIGHT);
        setMinSize(WIDTH, HEIGHT);
        setMaxSize(WIDTH, HEIGHT);
        setPickOnBounds(true);

        Rectangle bg = new Rectangle(1.2, 1.2, WIDTH - 2.4, HEIGHT - 2.4);
        bg.setArcWidth(46);
        bg.setArcHeight(46);
        bg.setFill(new LinearGradient(0, 0, 0, 1, true, CycleMethod.NO_CYCLE,
                new Stop(0, Color.web("#FFFAF2")),
                new Stop(1, Color.web("#FFF6E8"))));
        bg.setStroke(Theme.BORDER);
        bg.setStrokeWidth(2.2);
        bg.setEffect(new DropShadow(22, 0, 8, Color.rgb(90, 60, 25, 0.14)));
        bg.setMouseTransparent(true);

        var title = Ui.label(Text.LOGIN_TITLE.tr(), Theme.Weight.EXTRABOLD, 31, Theme.DARK_GREEN);
        title.relocate(34, 22);

        Label subtitle = Ui.label(Text.LOGIN_SUBTITLE.tr(), Theme.Weight.REGULAR, 14.2, Theme.MUTED);
        subtitle.relocate(35, 66);

        Label loginLabel = Ui.label(Text.LOGIN_NICKNAME_LABEL.tr(), Theme.Weight.SEMIBOLD, 15, Theme.MUTED_DARK);
        loginLabel.relocate(36, 102);

        Label loginHint = Ui.label(Text.NICKNAME_RULE.tr(), Theme.Weight.REGULAR, 12.5, Theme.MUTED);
        loginHint.setAlignment(Pos.CENTER_RIGHT);
        loginHint.setPrefWidth(310);
        loginHint.setMinWidth(310);
        loginHint.setMaxWidth(310);
        loginHint.relocate(34 + 475 - 310, 104.5);

        loginField = new TextField();
        loginField.setPromptText(Text.LOGIN_NICKNAME_PROMPT.tr());
        loginField.getStyleClass().add("login-field");
        loginField.setFont(Theme.font(Theme.Weight.MEDIUM, 18));
        loginField.setPrefSize(475, 50);
        loginField.setMinSize(475, 50);
        loginField.setMaxSize(475, 50);
        loginField.relocate(34, 126);
        loginField.setTextFormatter(new TextFormatter<>(LoginPanel::filterNicknameChange));

        Label passwordLabel = Ui.label(Text.LOGIN_PASSWORD_LABEL.tr(), Theme.Weight.SEMIBOLD, 15, Theme.MUTED_DARK);
        passwordLabel.relocate(36, 190);

        passwordInput = new PasswordInput();
        passwordInput.relocate(34, 214);

        rememberCheck = new CheckBox(Text.LOGIN_REMEMBER.tr());
        rememberCheck.getStyleClass().add("remember-check");
        rememberCheck.setFont(Theme.font(Theme.Weight.MEDIUM, 16));
        rememberCheck.setTextFill(Theme.MUTED_DARK);
        rememberCheck.setSelected(true);
        rememberCheck.setFocusTraversable(false);
        rememberCheck.relocate(30, 272);

        messageLabel = Ui.wrappingLabel("", Theme.Weight.MEDIUM, 14, Theme.ERROR);
        messageLabel.setPrefSize(479, 40);
        messageLabel.setMinHeight(40);
        messageLabel.relocate(34, 306);

        loginButton = new Button(Text.LOGIN_BUTTON.tr());
        loginButton.getStyleClass().add("login-primary");
        loginButton.setFont(Theme.font(Theme.Weight.BOLD, 24));
        loginButton.setTextFill(Color.WHITE);
        loginButton.setPrefSize(475, 54);
        loginButton.setMinSize(475, 54);
        loginButton.setMaxSize(475, 54);
        loginButton.relocate(34, 346);
        loginButton.setFocusTraversable(false);

        registerButton = new Button(Text.LOGIN_REGISTER.tr());
        registerButton.getStyleClass().add("login-secondary");
        registerButton.setFont(Theme.font(Theme.Weight.BOLD, 20));
        registerButton.setTextFill(Theme.DARK_GREEN);
        registerButton.setPrefSize(475, 52);
        registerButton.setMinSize(475, 52);
        registerButton.setMaxSize(475, 52);
        registerButton.relocate(34, 412);
        registerButton.setFocusTraversable(false);

        Motion.pressable(loginButton, 1.022, 0.972);
        Motion.pressable(registerButton, 1.018, 0.972);

        getChildren().addAll(bg, title, subtitle, loginLabel, loginHint, loginField, passwordLabel,
                passwordInput, rememberCheck, messageLabel, loginButton, registerButton);

        loginField.setOnAction(e -> passwordInput.requestInputFocus());
        passwordInput.setOnAction(this::submitOnline);
        loginButton.setOnAction(e -> submitOnline());
        registerButton.setOnAction(e -> {
            if (!busy) {
                clearMessage();
                listener.onRegister();
            }
        });
    }

    /**
     * Фильтр ввода никнейма: пропускает только латиницу, цифры и «_», режет до 16 символов.
     * Русские буквы, пробелы, «@», «.», «-» и другие символы просто не вводятся.
     */
    private static TextFormatter.Change filterNicknameChange(TextFormatter.Change change) {
        if (!change.isContentChange()) {
            return change;
        }
        String raw = change.getText();
        if (raw == null || raw.isEmpty()) {
            return change; // удаление символов
        }
        String allowed = AppConfig.filterNicknameInput(raw);
        String current = change.getControl() instanceof TextField field && field.getText() != null
                ? field.getText() : "";
        int currentLength = current.length();
        int removed = change.getRangeEnd() - change.getRangeStart();
        int available = Math.max(0, AppConfig.NICKNAME_MAX_LENGTH - Math.max(0, currentLength - removed));
        if (allowed.length() > available) {
            allowed = allowed.substring(0, available);
        }
        if (allowed.isEmpty()) {
            // Ни одного допустимого символа: для вставки/замены отменяем изменение целиком.
            change.setRange(0, 0);
            change.setText("");
            return change;
        }
        if (!allowed.equals(raw)) {
            change.setText(allowed);
        }
        return change;
    }

    private String currentNickname() {
        return loginField.getText() == null ? "" : loginField.getText().trim();
    }

    private boolean validateNickname(String login, String emptyMessage) {
        if (login.isEmpty()) {
            showError(emptyMessage);
            loginField.requestFocus();
            return false;
        }
        if (!AppConfig.isValidNickname(login)) {
            showError(login.length() < AppConfig.NICKNAME_MIN_LENGTH
                    ? Text.NICKNAME_ERROR_SHORT.tr(Text.NICKNAME_RULE.tr())
                    : Text.NICKNAME_ERROR.tr(Text.NICKNAME_RULE.tr()));
            loginField.requestFocus();
            return false;
        }
        return true;
    }

    private void submitOnline() {
        if (busy) {
            return;
        }
        String login = currentNickname();
        if (!validateNickname(login, Text.LOGIN_ERROR_EMPTY_NICK.tr())) {
            return;
        }
        String password = passwordInput.getText();
        if (password.isEmpty()) {
            showError(Text.LOGIN_ERROR_EMPTY_PASSWORD.tr());
            passwordInput.requestInputFocus();
            return;
        }
        clearMessage();
        listener.onLogin(login, password, rememberCheck.isSelected());
    }

    private void setControlsDisabled(boolean disabled) {
        loginField.setDisable(disabled);
        passwordInput.setDisable(disabled);
        rememberCheck.setDisable(disabled);
        loginButton.setDisable(disabled);
        registerButton.setDisable(disabled);
    }

    public void setLoading(boolean loading, String stage) {
        this.busy = loading;
        setControlsDisabled(loading);
        loginButton.setText(loading ? Text.LOGIN_BUTTON_LOADING.tr() : Text.LOGIN_BUTTON.tr());
        if (loading) {
            messageLabel.setTextFill(Theme.MUTED_DARK);
            messageLabel.setText(stage == null ? "" : stage);
        }
    }

    public void showError(String message) {
        messageLabel.setTextFill(Theme.ERROR);
        messageLabel.setText(message == null ? Text.LOGIN_ERROR_DEFAULT.tr() : message);
    }

    public void clearMessage() {
        messageLabel.setText("");
        messageLabel.setTextFill(Theme.ERROR);
    }

    public void prefill(String login, boolean remember, boolean clearPassword) {
        if (login != null && AppConfig.isValidNickname(login.trim())) {
            loginField.setText(login.trim());
        } else {
            loginField.clear();
        }
        rememberCheck.setSelected(remember);
        if (clearPassword) {
            passwordInput.clear();
        }
        clearMessage();
    }

    public void focusLogin() {
        Platform.runLater(() -> {
            if (!busy) {
                loginField.requestFocus();
                loginField.selectAll();
            }
        });
    }

    public boolean isBusy() {
        return busy;
    }

    /** Снимок состояния формы для сохранения введённых данных при смене языка. */
    public record Snapshot(String login, String password, boolean remember, boolean showPassword,
                           boolean busy, String message, boolean error) {
    }

    Snapshot snapshot() {
        return new Snapshot(
                loginField.getText() == null ? "" : loginField.getText(),
                passwordInput.getText(),
                rememberCheck.isSelected(),
                passwordInput.isShowingPassword(),
                busy,
                messageLabel.getText() == null ? "" : messageLabel.getText(),
                Theme.ERROR.equals(messageLabel.getTextFill()));
    }

    void restore(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        loginField.setText(snapshot.login());
        rememberCheck.setSelected(snapshot.remember());
        passwordInput.setText(snapshot.password());
        if (snapshot.showPassword() && !passwordInput.isShowingPassword()) {
            passwordInput.toggleVisibility();
        }
        busy = snapshot.busy();
        setControlsDisabled(busy);
        loginButton.setText(busy ? Text.LOGIN_BUTTON_LOADING.tr() : Text.LOGIN_BUTTON.tr());
        if (snapshot.message().isBlank()) {
            clearMessage();
        } else {
            messageLabel.setText(snapshot.message());
            messageLabel.setTextFill(snapshot.error() ? Theme.ERROR : Theme.MUTED_DARK);
        }
    }

    /** Доступ для QA-снимков: заполнить поля и при необходимости показать пароль. */
    void setCredentialsForQa(String login, String password, boolean showPassword) {
        loginField.setText(login);
        passwordInput.setText(password);
        if (showPassword) {
            passwordInput.toggleVisibility();
        }
    }

    /** Доступ для QA-снимков: переключить видимость пароля. */
    void togglePasswordForQa() {
        passwordInput.toggleVisibility();
    }

    @Override
    protected void layoutChildren() {
        super.layoutChildren();
        // Button внутри Pane не растягивается автоматически — размеры уже заданы.
    }
}
