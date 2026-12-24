package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.perf.FrameJudge.Verdict;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Network;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

/** Everything about the selected device on one page: overview, then frames, CPU and memory, then power and network. */
public class DeviceDetailsController {

    private static final String APP = "App";
    private static final String OTHER = "System & other";

    @FXML private Button detailsBack;
    @FXML private Label detailsTitle;
    @FXML private StatusText detailsStatus;
    @FXML private Label detailsModel;
    @FXML private Label detailsManufacturer;
    @FXML private Label detailsProduct;
    @FXML private Label detailsAndroid;
    @FXML private Label detailsApp;
    @FXML private Label detailsConnection;
    @FXML private Label detailsSerial;
    @FXML private Button detailsCopy;
    @FXML private SuggestionBox detailsSuggestion;
    @FXML private Node detailsCharts;
    @FXML private Node detailsMore;
    @FXML private Label detailsFps;
    @FXML private FpsChart detailsChart;
    @FXML private FactGrid framesFacts;
    @FXML private Label detailsCpu;
    @FXML private SharePie cpuPie;
    @FXML private FactGrid cpuFacts;
    @FXML private Label detailsMemory;
    @FXML private SharePie memoryPie;
    @FXML private FactGrid memoryFacts;
    @FXML private Label powerBattery;
    @FXML private Label powerTime;
    @FXML private Label powerTemperature;
    @FXML private Label networkConnection;
    @FXML private Label networkDown;
    @FXML private Label networkUp;
    @FXML private Tooltip networkTip;
    @FXML private VBox detailsIdle;
    @FXML private Label detailsIdleText;

    @FXML
    private void initialize() {
        legend(cpuFacts, "Idle");
        legend(memoryFacts, "Available");
    }

    private static void legend(FactGrid facts, String free) {
        facts.mark(APP, "share-app");
        facts.mark(OTHER, "share-other");
        facts.mark(free, "share-free");
    }

    void init(Runnable onBack, Runnable onCopySerial, Runnable onApply, Runnable onDismiss) {
        detailsBack.setOnAction(e -> onBack.run());
        detailsCopy.setOnAction(e -> onCopySerial.run());
        detailsSuggestion.init(onApply, onDismiss);
    }

    /** Puts the focus where Back is one key away. */
    void opened() {
        detailsBack.requestFocus();
    }

    private static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    private void showLive(boolean live) {
        detailsStatus.setVisible(live);
        show(detailsCharts, live);
        show(detailsMore, live);
        show(detailsIdle, !live);
    }

    void showDevice(Device d) {
        detailsTitle.setText(d.displayName());
        detailsModel.setText(d.model().map(m -> m.replace('_', ' ')).orElse(PerfText.UNKNOWN));
        detailsManufacturer.setText(d.manufacturer().orElse(PerfText.UNKNOWN));
        detailsProduct.setText(d.product().orElse(PerfText.UNKNOWN));
        detailsAndroid.setText(SessionPanelController.androidText(d));
        detailsConnection.setText(d.wifi() ? "Wi-Fi" : "USB");
        detailsSerial.setText(d.serial());
    }

    void showIdle(String message) {
        detailsIdleText.setText(message);
        detailsSuggestion.show(null);
        detailsApp.setText(PerfText.UNKNOWN);
        showLive(false);
    }

    /** @param suggestion null for none */
    void showLive(Device d, PerfSnapshot s, SuggestionBox.Shown suggestion) {
        PerfText.showStatus(detailsStatus, d.serial(), s);
        detailsSuggestion.show(suggestion);
        detailsApp.setText(PerfText.app(s));
        showFrames(s);
        showCpu(s);
        showMemory(s);
        showPower(s);
        showNetwork(d, s);
        showLive(true);
    }

    private void showFrames(PerfSnapshot s) {
        Optional<Verdict> f = s.frames();
        detailsFps.setText(f.map(v -> v.fps() + " fps").orElse(PerfText.UNKNOWN));
        detailsChart.show(f.map(Verdict::perSecond).orElse(List.of()), f.map(Verdict::target).orElse(OptionalInt.empty()));
        framesFacts.show("Target", PerfText.fps(f.map(Verdict::target).orElse(OptionalInt.empty())));
        framesFacts.show("Average", PerfText.fps(f.map(Verdict::average).orElse(OptionalInt.empty())));
        framesFacts.show("Lowest", PerfText.fps(f.map(Verdict::lowest).orElse(OptionalInt.empty())));
        framesFacts.show("Jank", f.map(v -> PerfText.jank(v.jank())).orElse(PerfText.UNKNOWN));
        framesFacts.show("Mirror", PerfText.fps(s.mirrorFps()));
    }

    private void showCpu(PerfSnapshot s) {
        Optional<Cpu> c = s.cpu();
        detailsCpu.setText(c.map(v -> PerfText.percent(v.total())).orElse(PerfText.UNKNOWN));
        show(cpuFacts, c.isPresent());
        if (c.isEmpty()) {
            cpuPie.showMissing(PerfText.missing(s, Metric.CPU));
            return;
        }
        double total = c.get().total();
        // The two are measured separately, so the app can come out slightly above the total.
        double app = Math.min(total, c.get().app().orElse(0));
        cpuPie.show(app, total - app, 100 - total);
        cpuFacts.show(APP, c.get().app().isPresent() ? PerfText.percent(app) : PerfText.UNKNOWN);
        cpuFacts.show(OTHER, PerfText.percent(total - app));
        cpuFacts.show("Idle", PerfText.percent(100 - total));
    }

    private void showMemory(PerfSnapshot s) {
        Optional<Memory> m = s.memory();
        detailsMemory.setText(m.map(v -> PerfText.percent(100 - v.available())).orElse(PerfText.UNKNOWN));
        show(memoryFacts, m.isPresent());
        if (m.isEmpty()) {
            memoryPie.showMissing(PerfText.missing(s, Metric.MEMORY));
            return;
        }
        Memory v = m.get();
        memoryPie.show(v.app().orElse(0), v.other(), v.available());
        memoryFacts.show(APP, v.app().isPresent() ? PerfText.percent(v.app().getAsDouble()) : PerfText.UNKNOWN);
        memoryFacts.show(OTHER, PerfText.percent(v.other()));
        memoryFacts.show("Available", PerfText.percent(v.available()));
    }

    private void showPower(PerfSnapshot s) {
        Optional<Battery> b = s.battery();
        String missing = PerfText.missing(s, Metric.BATTERY);
        powerBattery.setText(b.map(v -> v.level() + "%").orElse(missing));
        powerTime.setText(b.map(PerfText::timeLeft).orElse(missing));
        powerTemperature.setText(b.map(v -> v.celsius().isPresent()
                ? String.format(Locale.ROOT, "%.1f °C", v.celsius().getAsDouble()) : PerfText.NOT_AVAILABLE)
                .orElse(missing));
    }

    private void showNetwork(Device d, PerfSnapshot s) {
        Optional<Network> n = s.network();
        networkConnection.setText(s.connection().orElse(PerfText.UNKNOWN));
        networkDown.setText(n.map(v -> PerfText.rate(v.down())).orElse(PerfText.missing(s, Metric.NETWORK)));
        networkUp.setText(n.map(v -> PerfText.rate(v.up())).orElse(PerfText.missing(s, Metric.NETWORK)));
        networkTip.setText("The whole phone, all apps together" + (d.wifi() ? ", including mirroring" : ""));
    }
}
