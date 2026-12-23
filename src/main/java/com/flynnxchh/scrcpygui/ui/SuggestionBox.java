package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.perf.PerfAdvisor.Suggestion;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** One performance suggestion with Apply and Dismiss. Hidden while there is none. */
public final class SuggestionBox extends VBox {

    /** @param recording a restart would cut the video, so Apply isn't offered */
    record Shown(Suggestion suggestion, boolean canApply, boolean recording) {
    }

    private final Label text = new Label();
    private final Label note = new Label();
    private final Button apply = new Button("Apply");
    private final Button dismiss = new Button("Dismiss");

    public SuggestionBox() {
        getStyleClass().addAll("tile", "suggestion");
        text.setWrapText(true);
        text.setMinHeight(USE_PREF_SIZE);
        note.getStyleClass().add("row-subtitle");
        note.setMinWidth(0);
        note.setWrapText(true);
        note.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(note, Priority.ALWAYS);
        apply.getStyleClass().add("btn-outline");
        dismiss.getStyleClass().add("btn-outline");
        apply.setMinWidth(USE_PREF_SIZE);
        dismiss.setMinWidth(USE_PREF_SIZE);
        HBox buttons = new HBox(8, note, apply, dismiss);
        buttons.setAlignment(Pos.CENTER_LEFT);
        getChildren().setAll(text, buttons);
        show(null);
    }

    void init(Runnable onApply, Runnable onDismiss) {
        apply.setOnAction(e -> onApply.run());
        dismiss.setOnAction(e -> onDismiss.run());
    }

    /** @param s null hides the box */
    void show(Shown s) {
        setVisible(s != null);
        setManaged(s != null);
        if (s == null) {
            return;
        }
        text.setText(s.suggestion().text());
        boolean offer = s.canApply() && !s.recording();
        apply.setVisible(offer);
        apply.setManaged(offer);
        note.setText(!s.canApply() ? "" : s.recording() ? "After this recording" : "Restarts the mirror");
    }

    Button applyButton() {
        return apply;
    }
}
