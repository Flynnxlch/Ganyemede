package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher.HistoryEntry;
import java.util.List;
import java.util.OptionalInt;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** The dashboard card with the selected device's live performance, or the recent sessions. */
public class PerformanceCardController {

    /** Below this height a suggestion takes the place of the smaller numbers; they are on the details page too. */
    private static final double ROOM_FOR_ALL = 190;

    @FXML private SegmentedControl perfTabs;
    @FXML private Hyperlink perfDetails;
    @FXML private Hyperlink historyLogs;
    @FXML private VBox perfLive;
    @FXML private Label perfFps;
    @FXML private StatusText perfStatus;
    @FXML private FpsChart perfChart;
    @FXML private Label perfMirror;
    @FXML private Node perfMetrics;
    @FXML private Label perfCpu;
    @FXML private Label perfMemory;
    @FXML private Label perfNetwork;
    @FXML private Label perfBattery;
    @FXML private SuggestionBox perfSuggestion;
    @FXML private VBox perfIdle;
    @FXML private Label perfIdleText;
    @FXML private Label perfIdleBattery;
    @FXML private Node history;
    @FXML private SessionList historyList;
    @FXML private VBox historyEmpty;
    private boolean live;
    private boolean hasDevice;

    void init(Runnable onDetails, Runnable onLogs, Runnable onApply, Runnable onDismiss) {
        perfDetails.setOnAction(e -> onDetails.run());
        historyLogs.setOnAction(e -> onLogs.run());
        perfSuggestion.init(onApply, onDismiss);
        perfTabs.selectedIndexProperty().addListener((o, a, b) -> arrange());
        arrange();
    }

    private void arrange() {
        boolean performance = perfTabs.selectedIndexProperty().get() == 0;
        show(perfLive, performance && live);
        show(perfIdle, performance && !live);
        show(perfDetails, performance && hasDevice);
        show(history, !performance);
        show(historyLogs, !performance);
    }

    private static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    void showHistory(List<HistoryEntry> entries) {
        historyList.show(entries);
        historyEmpty.setVisible(entries.isEmpty());
    }

    /** @param known the last values of the selected device, if any; {@code d} is null without a selection */
    void showIdle(Device d, String message, PerfSnapshot known) {
        live = false;
        hasDevice = d != null;
        perfIdleText.setText(message);
        String battery = known == null ? "" : known.battery().map(b -> "Battery " + b.level() + "%").orElse("");
        perfIdleBattery.setText(battery);
        show(perfIdleBattery, !battery.isEmpty());
        arrange();
    }

    /** @param suggestion null for none */
    void show(Device d, PerfSnapshot s, SuggestionBox.Shown suggestion) {
        live = true;
        hasDevice = true;
        var frames = s.frames();
        perfFps.setText(frames.map(f -> String.valueOf(f.fps())).orElse(PerfText.UNKNOWN));
        PerfText.showStatus(perfStatus, d.serial(), s);
        perfChart.show(frames.map(f -> f.perSecond()).orElse(List.of()),
                frames.map(f -> f.target()).orElse(OptionalInt.empty()));
        perfMirror.setText("Mirror " + PerfText.fps(s.mirrorFps()) + " · Jank "
                + frames.map(f -> PerfText.jank(f.jank())).orElse(PerfText.UNKNOWN));
        set(perfCpu, s, Metric.CPU, "CPU", s.cpu().map(c -> PerfText.percent(c.total())).orElse(null));
        set(perfMemory, s, Metric.MEMORY, "Memory",
                s.memory().map(m -> PerfText.percent(100 - m.available())).orElse(null));
        set(perfNetwork, s, Metric.NETWORK, s.connection().map(c -> "Network, " + c).orElse("Network"), s.network().map(PerfText::total).orElse(null));
        set(perfBattery, s, Metric.BATTERY, "Battery", s.battery().map(b -> b.level() + "%").orElse(null));
        perfSuggestion.show(suggestion);
        boolean room = suggestion == null || ((Region) perfLive.getParent()).getHeight() >= ROOM_FOR_ALL;
        show(perfMirror, room);
        show(perfMetrics, room);
        arrange();
    }

    /** The label is small, so its tooltip and accessible text say in full what it is or why it's missing. */
    private static void set(Label l, PerfSnapshot s, Metric m, String name, String value) {
        l.setText(value == null ? PerfText.UNKNOWN : value);
        String full = name + ": " + (value == null ? PerfText.missing(s, m) : value);
        l.setAccessibleText(full);
        if (l.getTooltip() == null) {
            l.setTooltip(new Tooltip());
        }
        l.getTooltip().setText(full);
    }
}
