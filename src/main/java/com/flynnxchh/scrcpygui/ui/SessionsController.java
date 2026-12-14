package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher.HistoryEntry;
import com.flynnxchh.scrcpygui.ui.StatusText.Tone;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;
import javafx.fxml.FXML;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The Sessions page: one card per running scrcpy, then the ones that ended, newest first. */
public class SessionsController {

    @FXML private VBox activeBox;
    @FXML private VBox noActive;
    @FXML private SessionList past;
    @FXML private VBox noPast;

    private final Map<SessionList.Key, ActiveCard> cards = new HashMap<>();
    private Consumer<String> onStop;
    private Predicate<String> stopping;

    /**
     * @param onStop   stops the session of a serial; works after the phone is gone too
     * @param stopping whether a stop is under way for a serial
     */
    void init(Consumer<String> onStop, Predicate<String> stopping, Consumer<HistoryEntry> onCopy) {
        this.onStop = onStop;
        this.stopping = stopping;
        past.setOnCopy(onCopy);
    }

    void show(List<HistoryEntry> history) {
        List<HistoryEntry> active = history.stream().filter(h -> h.endedAt().isEmpty()).toList();
        List<HistoryEntry> ended = history.stream().filter(h -> h.endedAt().isPresent()).toList();
        Instant now = Instant.now();
        List<Node> shown = new ArrayList<>();
        for (HistoryEntry h : active) {
            ActiveCard card = cards.computeIfAbsent(SessionList.Key.of(h), k -> new ActiveCard(h));
            card.update(h, now);
            shown.add(card);
        }
        cards.keySet().retainAll(active.stream().map(SessionList.Key::of).toList());
        if (!activeBox.getChildren().equals(shown)) {
            activeBox.getChildren().setAll(shown);
        }
        past.show(ended);
        noActive.setVisible(active.isEmpty());
        noActive.setManaged(active.isEmpty());
        noPast.setVisible(ended.isEmpty());
        noPast.setManaged(ended.isEmpty());
    }

    private final class ActiveCard extends VBox {
        private final StatusText status = new StatusText();
        private final Label uptime = new Label();
        private final Button stop = new Button("Stop");

        ActiveCard(HistoryEntry h) {
            getStyleClass().addAll("card", "active-session");
            Label name = new Label(h.deviceName());
            name.getStyleClass().add("card-title");
            Label serial = new Label(h.serial());
            serial.getStyleClass().add("row-subtitle");
            VBox text = new VBox(name, serial);
            text.setMinWidth(0);
            HBox.setHgrow(text, Priority.ALWAYS);
            uptime.getStyleClass().add("kpi-number");
            uptime.setMinWidth(Region.USE_PREF_SIZE);
            stop.getStyleClass().add("btn-danger-outline");
            stop.setMinWidth(Region.USE_PREF_SIZE);
            stop.setAccessibleText("Stop mirroring " + h.deviceName());
            stop.setOnAction(e -> onStop.accept(h.serial()));
            HBox header = new HBox(16, text, status, uptime, stop);
            header.setAlignment(Pos.CENTER_LEFT);
            Label flags = new Label(flags(h.command()));
            flags.getStyleClass().addAll("mono", "tile");
            flags.setWrapText(true);
            flags.setMaxWidth(Double.MAX_VALUE);
            flags.setMinHeight(Region.USE_PREF_SIZE);
            getChildren().setAll(header, flags);
        }

        void update(HistoryEntry h, Instant now) {
            uptime.setText(SessionPanelController.elapsed(h.duration(now)));
            boolean waiting = stopping.test(h.serial());
            if (waiting) {
                status.show(SessionList.Key.of(h), Tone.BUSY, "Stopping");
            } else {
                SessionList.showStatus(status, h);
            }
            DeviceRow.setPending(stop, waiting);
        }
    }

    /** The command without the path to scrcpy.exe. */
    static String flags(String command) {
        return command.replaceFirst("^.*?scrcpy\\.exe\"?\\s*", "");
    }
}
