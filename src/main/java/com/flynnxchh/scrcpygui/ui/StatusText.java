package com.flynnxchh.scrcpygui.ui;

import java.util.Locale;
import javafx.animation.Animation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.ParallelTransition;
import javafx.animation.Timeline;
import javafx.animation.TranslateTransition;
import javafx.css.PseudoClass;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.paint.Paint;

/**
 * A device or session status: plain text in its status color (DESIGN-GUI.md §6.6). When the status of the same
 * subject changes, the text slides and fades in over a pill-shaped wash that comes and goes once.
 */
public final class StatusText extends StackPane {

    /** Each tone is a CSS pseudo-class, e.g. {@code .status:running}. */
    public enum Tone {
        READY, RUNNING, BUSY, ERROR, MUTED;

        private final PseudoClass pseudoClass = PseudoClass.getPseudoClass(name().toLowerCase(Locale.ROOT));
    }

    private static final double SLIDE = 3;

    private final Region wash = new Region();
    private final Label label = new Label();
    private Object subject;
    private Tone tone; // null until the first show()
    private Animation change; // null when at rest
    private Paint restingFill; // where the running animation's color ends

    public StatusText() {
        getStyleClass().add("status");
        wash.getStyleClass().add("status-wash");
        wash.setOpacity(0);
        label.getStyleClass().add("status-label");
        getChildren().setAll(wash, label);
        setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE); // the wash hugs the text
    }

    /**
     * Shows a status. FX thread.
     *
     * @param newSubject what the status belongs to (a device serial). Only a change for the same subject animates,
     *                   so the first status and switching to another device just swap the text.
     */
    public void show(Object newSubject, Tone newTone, String text) {
        boolean changed = newTone != tone || !text.equals(label.getText());
        boolean sameSubject = newSubject.equals(subject);
        if (!changed && sameSubject) {
            return; // called on every refresh: leave a running animation alone
        }
        boolean animate = tone != null && changed && sameSubject && !Motion.reduced() && getScene() != null;
        Paint from = label.getTextFill();
        settle();
        subject = newSubject;
        tone = newTone;
        label.setText(text);
        for (Tone t : Tone.values()) {
            pseudoClassStateChanged(t.pseudoClass, t == newTone);
        }
        if (animate) {
            applyCss(); // resolves the new tone's color now, so the fade knows where it ends
            play(from, label.getTextFill());
        }
    }

    private void play(Paint from, Paint to) {
        TranslateTransition slide = new TranslateTransition(Motion.STATUS, label);
        slide.setFromY(SLIDE);
        slide.setToY(0);
        slide.setInterpolator(Interpolator.EASE_OUT);
        FadeTransition fade = new FadeTransition(Motion.STATUS, label);
        fade.setFromValue(0.35);
        fade.setToValue(1);
        fade.setInterpolator(Interpolator.EASE_OUT);
        Timeline color = new Timeline(
                new KeyFrame(javafx.util.Duration.ZERO, new KeyValue(label.textFillProperty(), from)),
                new KeyFrame(Motion.STATUS, new KeyValue(label.textFillProperty(), to, Interpolator.EASE_OUT)));
        Timeline pill = new Timeline(
                new KeyFrame(javafx.util.Duration.ZERO, new KeyValue(wash.opacityProperty(), 0)),
                new KeyFrame(Motion.STATUS.multiply(0.4),
                        new KeyValue(wash.opacityProperty(), 1, Interpolator.EASE_OUT)),
                new KeyFrame(Motion.STATUS, new KeyValue(wash.opacityProperty(), 0, Interpolator.EASE_OUT)));
        restingFill = to;
        change = new ParallelTransition(slide, fade, color, pill);
        change.setOnFinished(e -> settle());
        change.play();
    }

    /** Ends a running animation in its resting look. */
    private void settle() {
        if (change == null) {
            return;
        }
        change.stop();
        change = null;
        label.setTranslateY(0);
        label.setOpacity(1);
        label.setTextFill(restingFill);
        wash.setOpacity(0);
    }

    /** The running animation, or null at rest. */
    Animation animation() {
        return change;
    }
}
