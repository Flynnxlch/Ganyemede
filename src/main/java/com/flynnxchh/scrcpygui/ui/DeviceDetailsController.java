package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.perf.FrameJudge.Verdict;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Battery;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Cpu;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Memory;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Metric;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot.Network;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Everything about the selected device, laid out like the Settings page: sections on the left, one at a time. */
public class DeviceDetailsController {

    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private static final String APP = "App on screen";

    @FXML private Button detailsBack;
    @FXML private Label detailsTitle;
    @FXML private Label detailsSubtitle;
    @FXML private StatusText detailsStatus;
    @FXML private Button navOverview;
    @FXML private Button navFrames;
    @FXML private Button navCpu;
    @FXML private Button navMemory;
    @FXML private Button navNetwork;
    @FXML private Button navPower;
    @FXML private StackPane detailsSections;
    @FXML private VBox overviewCard;
    @FXML private FactGrid overviewFacts;
    @FXML private Button detailsCopy;
    @FXML private SuggestionBox detailsSuggestion;
    @FXML private VBox framesCard;
    @FXML private Label detailsFps;
    @FXML private FpsChart detailsChart;
    @FXML private Label detailsCompare;
    @FXML private FactGrid framesFacts;
    @FXML private VBox cpuCard;
    @FXML private FactGrid cpuFacts;
    @FXML private VBox memoryCard;
    @FXML private GridPane memoryBar;
    @FXML private FactGrid memoryFacts;
    @FXML private VBox networkCard;
    @FXML private FactGrid networkFacts;
    @FXML private Label networkNote;
    @FXML private VBox powerCard;
    @FXML private FactGrid powerFacts;
    @FXML private VBox detailsIdle;
    @FXML private Label detailsIdleText;
    private final Map<Button, VBox> sections = new LinkedHashMap<>();
    private Button current;
    private boolean live;

    @FXML
    private void initialize() {
        sections.put(navOverview, overviewCard);
        sections.put(navFrames, framesCard);
        sections.put(navCpu, cpuCard);
        sections.put(navMemory, memoryCard);
        sections.put(navNetwork, networkCard);
        sections.put(navPower, powerCard);
        sections.keySet().forEach(b -> b.setOnAction(e -> open(b)));
        // Fixes the order of the rows, whichever is filled first.
        for (String fact : List.of("Model", "Manufacturer", "Product", "Android", "Connection", "Serial", "Performance",
                APP, "Battery")) {
            overviewFacts.show(fact, PerfText.UNKNOWN);
        }
        open(navOverview);
    }

    void init(Runnable onBack, Runnable onCopySerial, Runnable onApply, Runnable onDismiss) {
        detailsBack.setOnAction(e -> onBack.run());
        detailsCopy.setOnAction(e -> onCopySerial.run());
        detailsSuggestion.init(onApply, onDismiss);
    }

    /** Always starts at the overview, with the focus where Back is one key away. */
    void opened() {
        open(navOverview);
        detailsBack.requestFocus();
    }

    private void open(Button nav) {
        current = nav;
        sections.keySet().forEach(b -> b.pseudoClassStateChanged(ACTIVE, b == nav));
        arrange();
    }

    /** Only the overview has something to say while the device isn't mirrored. */
    private void arrange() {
        sections.forEach((b, card) -> show(card, b == current && (live || b == navOverview)));
        show(detailsIdle, !live && current != navOverview);
    }

    private static void show(Node n, boolean visible) {
        n.setVisible(visible);
        n.setManaged(visible);
    }

    void showDevice(Device d, DeviceStatus status) {
        detailsTitle.setText(d.displayName());
        detailsSubtitle.setText(String.join(" · ", d.androidRelease().map(v -> "Android " + v).orElse("Android —"),
                d.wifi() ? "Wi-Fi" : "USB", status.text()));
        overviewFacts.show("Manufacturer", d.manufacturer().orElse(PerfText.UNKNOWN));
        overviewFacts.show("Model", d.model().map(m -> m.replace('_', ' ')).orElse(PerfText.UNKNOWN));
        overviewFacts.show("Product", d.product().orElse(PerfText.UNKNOWN));
        overviewFacts.show("Android", d.androidRelease().orElse(PerfText.UNKNOWN)
                + (d.sdkInt().isPresent() ? " · API " + d.sdkInt().getAsInt() : ""));
        overviewFacts.show("Connection", d.wifi() ? "Wi-Fi" : "USB");
        overviewFacts.show("Serial", d.serial());
    }

    void showIdle(String message, PerfSnapshot known) {
        live = false;
        detailsIdleText.setText(message);
        detailsStatus.setVisible(false);
        detailsSuggestion.show(null);
        overviewFacts.show("Performance", message);
        overviewFacts.show("Battery", known == null ? PerfText.UNKNOWN
                : known.battery().map(b -> b.level() + "%").orElse(PerfText.UNKNOWN));
        overviewFacts.show(APP, PerfText.UNKNOWN);
        arrange();
    }

    /** @param suggestion null for none */
    void showLive(Device d, PerfSnapshot s, SuggestionBox.Shown suggestion) {
        live = true;
        detailsStatus.setVisible(true);
        PerfText.showStatus(detailsStatus, d.serial(), s);
        detailsSuggestion.show(suggestion);
        overviewFacts.show("Performance", s.frames().map(f -> f.fps() + " fps").orElse(PerfText.missing(s, Metric.FRAMES))
                + s.cpu().map(c -> " · CPU " + PerfText.percent(c.total())).orElse("")
                + s.memory().map(m -> " · Memory " + PerfText.percent(100 - m.available())).orElse(""));
        overviewFacts.show("Battery", s.battery().map(b -> b.level() + "% · " + PerfText.timeLeft(b))
                .orElse(PerfText.missing(s, Metric.BATTERY)));
        overviewFacts.show(APP, s.app().isEmpty() ? PerfText.UNKNOWN : s.app());
        showFrames(s);
        showCpu(s);
        showMemory(s);
        showNetwork(d, s);
        showPower(s);
        arrange();
    }

    private void showFrames(PerfSnapshot s) {
        Optional<Verdict> f = s.frames();
        detailsFps.setText(f.map(v -> v.fps() + " fps").orElse(PerfText.missing(s, Metric.FRAMES)));
        detailsChart.show(f.map(Verdict::perSecond).orElse(List.of()), f.map(Verdict::target).orElse(OptionalInt.empty()));
        framesFacts.show(APP, s.app().isEmpty() ? PerfText.UNKNOWN : s.app());
        framesFacts.show("Target", PerfText.fps(f.map(Verdict::target).orElse(OptionalInt.empty())));
        framesFacts.show("Average", PerfText.fps(f.map(Verdict::average).orElse(OptionalInt.empty())));
        framesFacts.show("Lowest", PerfText.fps(f.map(Verdict::lowest).orElse(OptionalInt.empty())));
        framesFacts.show("Jank", f.map(v -> PerfText.jank(v.jank())).orElse(PerfText.UNKNOWN));
        framesFacts.show("Mirror", PerfText.fps(s.mirrorFps()));
        detailsCompare.setText("Phone fps is what the phone displays. Mirror fps is what this PC displays: if only the "
                + "mirror is low, the game is fine and the connection or mirror settings are the limit.");
    }

    private void showCpu(PerfSnapshot s) {
        Optional<Cpu> c = s.cpu();
        String missing = PerfText.missing(s, Metric.CPU);
        boolean appKnown = c.isPresent() && c.get().app().isPresent();
        cpuFacts.show("Whole CPU", c.map(v -> PerfText.percent(v.total())).orElse(missing));
        cpuFacts.show(APP, appKnown ? PerfText.percent(c.get().app().getAsDouble())
                : c.isEmpty() ? missing : PerfText.missing(s, Metric.APP_CPU));
        cpuFacts.show("System and other apps", appKnown
                ? PerfText.percent(c.get().total() - c.get().app().getAsDouble()) : PerfText.UNKNOWN);
    }

    private void showMemory(PerfSnapshot s) {
        Optional<Memory> m = s.memory();
        show(memoryBar, m.isPresent());
        String missing = PerfText.missing(s, Metric.MEMORY);
        m.ifPresent(v -> {
            double[] parts = {v.app().orElse(0), v.other(), v.available()};
            for (int i = 0; i < parts.length; i++) {
                memoryBar.getColumnConstraints().get(i).setPercentWidth(parts[i]);
            }
        });
        memoryFacts.show("App", m.map(v -> v.app().isPresent() ? PerfText.percent(v.app().getAsDouble())
                : "Unknown, included below").orElse(missing));
        memoryFacts.show("System & other", m.map(v -> PerfText.percent(v.other())).orElse(missing));
        memoryFacts.show("Available", m.map(v -> PerfText.percent(v.available())).orElse(missing));
    }

    private void showNetwork(Device d, PerfSnapshot s) {
        Optional<Network> n = s.network();
        networkFacts.show("Connection", s.connection().orElse(PerfText.UNKNOWN));
        networkFacts.show("Download", n.map(v -> PerfText.rate(v.down())).orElse(PerfText.missing(s, Metric.NETWORK)));
        networkFacts.show("Upload", n.map(v -> PerfText.rate(v.up())).orElse(PerfText.missing(s, Metric.NETWORK)));
        show(networkNote, d.wifi());
    }

    private void showPower(PerfSnapshot s) {
        Optional<Battery> b = s.battery();
        String missing = PerfText.missing(s, Metric.BATTERY);
        powerFacts.show("Battery", b.map(v -> v.level() + "%").orElse(missing));
        powerFacts.show("Time left", b.map(PerfText::timeLeft).orElse(missing));
        powerFacts.show("Temperature", b.map(v -> v.celsius().isPresent()
                ? String.format(Locale.ROOT, "%.1f °C", v.celsius().getAsDouble()) : PerfText.NOT_AVAILABLE)
                .orElse(missing));
    }
}
