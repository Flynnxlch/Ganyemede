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
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

/** The recent sessions card, newest first. Rows are reused, so a status change animates in place. */
public class RecentSessionsController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    @FXML private VBox rowBox;
    @FXML private VBox empty;
    @FXML private Hyperlink logs;

    private record Key(String serial, Instant startedAt) {
    }

    private final Map<Key, Row> rows = new HashMap<>();

    void init(Runnable onLogs) {
        logs.setOnAction(e -> onLogs.run());
    }

    void show(List<HistoryEntry> history) {
        Instant now = Instant.now();
        List<Node> shown = new ArrayList<>();
        List<Key> keys = new ArrayList<>();
        for (HistoryEntry h : history) {
            Key key = new Key(h.serial(), h.startedAt());
            keys.add(key);
            Row row = rows.computeIfAbsent(key, k -> new Row());
            row.update(key, h, now);
            shown.add(row);
        }
        rows.keySet().retainAll(keys);
        if (!rowBox.getChildren().equals(shown)) {
            rowBox.getChildren().setAll(shown);
        }
        empty.setVisible(history.isEmpty());
    }

    private static final class Row extends HBox {
        private final Label name = new Label();
        private final Label time = new Label();
        private final StatusText status = new StatusText();

        Row() {
            getStyleClass().add("session-row");
            setAlignment(Pos.CENTER_LEFT);
            name.getStyleClass().add("row-title");
            time.getStyleClass().add("row-subtitle");
            VBox text = new VBox(name, time);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            status.setMinWidth(USE_PREF_SIZE);
            getChildren().setAll(text, status);
        }

        void update(Key key, HistoryEntry h, Instant now) {
            name.setText(h.deviceName());
            time.setText(TIME.format(h.startedAt()) + " · " + SessionPanelController.elapsed(h.duration(now)));
            switch (h.status().state()) {
                case IDLE, STARTING -> status.show(key, Tone.BUSY, "Starting");
                case RUNNING -> status.show(key, Tone.RUNNING, "Mirroring");
                case STOPPED -> status.show(key, Tone.READY, "Stopped");
                case ERROR -> status.show(key, Tone.ERROR, "Error");
            }
        }
    }
}
