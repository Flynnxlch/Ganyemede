package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher.HistoryEntry;
import com.flynnxchh.scrcpygui.ui.StatusText.Tone;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import javafx.geometry.Pos;
import javafx.scene.AccessibleRole;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/** Launches as rows: device, time and duration, status. Rows are reused, so a status change animates in place. */
public final class SessionList extends VBox {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    /** What makes a launch unique. */
    record Key(String serial, Instant startedAt) {
        static Key of(HistoryEntry h) {
            return new Key(h.serial(), h.startedAt());
        }
    }

    private final Map<Key, Row> rows = new HashMap<>();
    private Consumer<HistoryEntry> onCopy; // null = no copy button

    public SessionList() {
        setAccessibleRole(AccessibleRole.LIST_VIEW);
    }

    /** Adds a "Copy command" button to each row. Call before the first {@link #show}. */
    void setOnCopy(Consumer<HistoryEntry> action) {
        onCopy = action;
    }

    void show(List<HistoryEntry> sessions) {
        Instant now = Instant.now();
        List<Node> shown = new ArrayList<>();
        for (HistoryEntry h : sessions) {
            Row row = rows.computeIfAbsent(Key.of(h), k -> new Row(h));
            row.update(h, now);
            shown.add(row);
        }
        rows.keySet().retainAll(sessions.stream().map(Key::of).toList());
        if (!getChildren().equals(shown)) {
            getChildren().setAll(shown);
        }
    }

    /** Also used by the Sessions page's cards. */
    static void showStatus(StatusText status, HistoryEntry h) {
        Key key = Key.of(h);
        switch (h.status().state()) {
            case IDLE, STARTING -> status.show(key, Tone.BUSY, "Starting");
            case RUNNING -> status.show(key, Tone.RUNNING, "Mirroring");
            case STOPPED -> status.show(key, Tone.READY, "Stopped");
            case ERROR -> status.show(key, Tone.ERROR, "Error");
        }
    }

    private final class Row extends HBox {
        private final Label time = new Label();
        private final StatusText status = new StatusText();

        Row(HistoryEntry h) {
            getStyleClass().add("session-row");
            setAlignment(Pos.CENTER_LEFT);
            Label name = new Label(h.deviceName());
            name.getStyleClass().add("row-title");
            time.getStyleClass().add("row-subtitle");
            VBox text = new VBox(name, time);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            status.setMinWidth(USE_PREF_SIZE);
            getChildren().setAll(text, status);
            if (onCopy != null) {
                Button copy = new Button(null, new FontIcon("fth-copy"));
                copy.getStyleClass().add("btn-plain-icon");
                copy.setTooltip(new Tooltip("Copy command"));
                copy.setAccessibleText("Copy the command of this " + h.deviceName() + " session");
                copy.setOnAction(e -> onCopy.accept(h));
                getChildren().add(copy);
            }
        }

        void update(HistoryEntry h, Instant now) {
            time.setText(TIME.format(h.startedAt()) + " · " + SessionPanelController.elapsed(h.duration(now)));
            showStatus(status, h);
        }
    }
}
