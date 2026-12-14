package com.flynnxchh.scrcpygui.ui;

import javafx.animation.FadeTransition;
import javafx.animation.PauseTransition;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.util.Duration;

/**
 * Short messages at the bottom center, on top of the page (DESIGN-GUI.md §6.10): put it last in a StackPane. One
 * toast at a time; a new one replaces the old one. Clicks beside the toast reach the page below.
 */
public final class ToastHost extends StackPane {

    static final Duration SHOWN = Duration.seconds(3);

    private final Label message = new Label();
    private final Hyperlink action = new Hyperlink();
    private final HBox toast = new HBox(message, action);
    private final FadeTransition fade = new FadeTransition(Motion.BASE, toast);
    private final PauseTransition timeout = new PauseTransition(SHOWN);

    public ToastHost() {
        getStyleClass().add("toast-host");
        setPickOnBounds(false);
        toast.getStyleClass().add("toast");
        toast.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
        toast.setVisible(false);
        action.setMinWidth(USE_PREF_SIZE); // a long message is cut, never the link
        StackPane.setAlignment(toast, Pos.BOTTOM_CENTER);
        getChildren().setAll(toast);
        timeout.setOnFinished(e -> fadeTo(0));
        fade.setOnFinished(e -> toast.setVisible(toast.getOpacity() > 0));
    }

    /** Safe from any thread. */
    public void show(String text) {
        show(text, null, null);
    }

    /** @param actionText link that runs {@code onAction} and closes the toast, e.g. "Open folder"; null = no link */
    public void show(String text, String actionText, Runnable onAction) {
        if (!Platform.isFxApplicationThread()) {
            Platform.runLater(() -> show(text, actionText, onAction));
            return;
        }
        message.setText(text);
        action.setText(actionText);
        action.setVisible(actionText != null);
        action.setManaged(actionText != null);
        action.setOnAction(e -> {
            timeout.stop();
            fadeTo(0);
            onAction.run();
        });
        if (!toast.isVisible()) {
            toast.setOpacity(0);
            toast.setVisible(true);
        }
        fadeTo(1);
        timeout.playFromStart();
    }

    private void fadeTo(double opacity) {
        fade.stop();
        if (Motion.reduced()) {
            toast.setOpacity(opacity);
            toast.setVisible(opacity > 0);
            return;
        }
        fade.setFromValue(toast.getOpacity());
        fade.setToValue(opacity);
        fade.play();
    }
}
