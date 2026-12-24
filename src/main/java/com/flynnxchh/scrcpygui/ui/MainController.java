package com.flynnxchh.scrcpygui.ui;

import com.flynnxchh.scrcpygui.adb.AdbException;
import com.flynnxchh.scrcpygui.adb.AdbKeyEvent;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.scrcpy.CapabilitiesService;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyCommandBuilder;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyExitCode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher.HistoryEntry;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import com.flynnxchh.scrcpygui.perf.PerfAdvisor;
import com.flynnxchh.scrcpygui.perf.PerfSnapshot;
import com.flynnxchh.scrcpygui.perf.PerformanceMonitor;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.Preset;
import com.flynnxchh.scrcpygui.settings.SettingsStore;
import com.flynnxchh.scrcpygui.settings.Theme;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Pending;
import com.flynnxchh.scrcpygui.util.ErrorDiagnostics;
import com.flynnxchh.scrcpygui.util.MediaFileNames;
import com.flynnxchh.scrcpygui.util.NetworkInfoService;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.css.PseudoClass;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Spinner;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputControl;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyCombination;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * The app shell: navigation, plus the state and device actions the cards share. Every action shows its result at
 * once and runs on a virtual thread (DESIGN-GUI.md §3.6). Each card has its own controller.
 */
public class MainController {

    /** How long a failed action shows "Error" before the device's real status returns. */
    private static final javafx.util.Duration ROLLBACK = javafx.util.Duration.millis(1400);
    /** Below this window height the cards use the tighter paddings in layout.css. */
    private static final double COMPACT_HEIGHT = 720;
    private static final PseudoClass COMPACT = PseudoClass.getPseudoClass("compact");
    private static final PseudoClass ACTIVE = PseudoClass.getPseudoClass("active");
    private static final String CURRENT_PAGE = ", current page"; // for screen readers
    private static final Pattern ADB_VERSION = Pattern.compile("(?m)^Version ([\\d.]+)");

    @FXML private StackPane root;
    @FXML private Button navDevices;
    @FXML private Button navLibrary;
    @FXML private Button navLogs;
    @FXML private Button navSettings;
    @FXML private Button navAbout;
    @FXML private Label pageTitle;
    @FXML private HBox searchBox;
    @FXML private TextField search;
    @FXML private Button adbChip;
    @FXML private Button themeButton;
    @FXML private FontIcon themeIcon;
    @FXML private Node shell;
    @FXML private Node setup;
    @FXML private SetupController setupController;
    @FXML private Node devicesPage;
    @FXML private Node details;
    @FXML private Node library;
    @FXML private Node settings;
    @FXML private LogPanel logPanel;
    @FXML private ToastHost toasts;
    // One per <fx:include>: the include's fx:id + "Controller".
    @FXML private DevicePanelController devicesController;
    @FXML private SessionPanelController selectedController;
    @FXML private QuickActionsController quickController;
    @FXML private StreamCardController streamController;
    @FXML private PerformanceCardController performanceController;
    @FXML private DeviceDetailsController detailsController;
    @FXML private LibraryController libraryController;
    @FXML private SettingsPanelController settingsController;

    private ScrcpyLauncher launcher; // null while the tools aren't valid
    private AdbService adb; // same
    private CapabilitiesService capabilities; // same
    private Runnable refreshDevices; // same
    private SettingsStore store; // set by init()
    private AppConfig config; // set by init()
    private boolean toolsReady;
    private Dialogs dialogs; // set by init()
    private final ErrorDiagnostics diagnostics = new ErrorDiagnostics();
    /** Actions the user started that haven't finished, per serial: shown instead of the real status. */
    private final Map<String, Pending> pending = new HashMap<>();
    /** Failures still shown as "Error", per serial; the timer ends it. */
    private final Map<String, PauseTransition> failed = new HashMap<>();
    /** Serials whose next start records (the Record toggle); not saved, a recording is a per-session choice. */
    private final Set<String> recordArmed = new HashSet<>();
    /** The same actions as the buttons, whose disabled state also blocks them. Also shown in the tooltips. */
    private final Map<KeyCombination, Runnable> shortcuts = Map.of(
            KeyCombination.valueOf("Ctrl+Enter"), onSelected(this::startOrStop),
            KeyCombination.valueOf("Ctrl+Shift+S"), () -> quickController.fireScreenshot(),
            KeyCombination.valueOf("Ctrl+R"), () -> quickController.fireRecord(),
            KeyCombination.valueOf("Ctrl+S"), () -> settingsController.fireApply(),
            KeyCombination.valueOf("F5"), () -> devicesController.fireRefresh(),
            KeyCombination.valueOf("Ctrl+L"), () -> navLogs.fire());
    private KeyCode held; // Windows repeats a held key; a held Ctrl+Enter must not start and then stop
    private boolean shooting; // one screenshot at a time; a PNG can take a few seconds
    /** Durations and the recording time; ticks only while a session is active. */
    private final Timeline clock = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> showTimes()));
    private String loadedSerial; // whose settings the panel shows; Apply saves to this serial only
    private SettingsStore.Saved applied = SettingsStore.Saved.DEFAULTS; // what's saved for loadedSerial
    /** Edits not applied yet, per serial, so switching to another phone and back doesn't lose them. */
    private final Map<String, SettingsStore.Saved> unapplied = new HashMap<>();
    private boolean syncing; // re-entrancy guard for syncSettings()
    /** One per mirroring device, by serial; also read by the shutdown thread. */
    private final Map<String, Watched> watched = new ConcurrentHashMap<>();
    /** The newest values per serial; kept after mirroring ends, for the battery level. */
    private final Map<String, PerfSnapshot> snapshots = new HashMap<>();
    private volatile boolean closing; // no new monitors once the app is going down
    private final Set<String> fetching = ConcurrentHashMap.newKeySet(); // capability queries in flight

    private record Watched(PerformanceMonitor monitor, PerfAdvisor advisor) {
    }

    /** Called by FXMLLoader once the @FXML fields are injected. */
    @FXML
    private void initialize() {
        clock.setCycleCount(Animation.INDEFINITE);
        root.heightProperty().addListener((o, a, h) ->
                root.pseudoClassStateChanged(COMPACT, h.doubleValue() < COMPACT_HEIGHT));
        root.sceneProperty().addListener((o, a, scene) -> {
            if (scene != null) {
                // A filter, so no focused control can swallow a shortcut.
                scene.addEventFilter(KeyEvent.KEY_PRESSED, this::onShortcut);
                scene.addEventFilter(KeyEvent.KEY_RELEASED, e -> held = null);
                // A dialog may have received the release.
                scene.windowProperty().flatMap(Window::focusedProperty).addListener((w, x, focused) -> held = null);
            }
        });
        navDevices.setOnAction(e -> showPage(navDevices, devicesPage));
        navLibrary.setOnAction(e -> {
            showPage(navLibrary, library);
            libraryController.reload();
        });
        navLogs.setOnAction(e -> showPage(navLogs, logPanel));
        navSettings.setOnAction(e -> {
            settingsController.open(false);
            showPage(navSettings, settings);
        });
        logPanel.unseenProblemsProperty().addListener((o, a, unseen) -> alert(navLogs, unseen));
        search.textProperty().addListener((o, a, text) -> devicesController.setQuery(text));

        devicesController.init(new DeviceRow.Actions(selecting(this::startOrStop), selecting(d -> openDeviceSettings()),
                this::moreActions), this::statusOf, this::canStart, this::openDetails);
        devicesController.selected().addListener((o, old, now) -> refresh());
        selectedController.init(onSelected(this::startOrStop));
        quickController.init(key -> onSelected(d -> sendKey(d, key)).run(), onSelected(this::takeScreenshot),
                armed -> onSelected(d -> arm(d, armed)).run(), settingsController);
        settingsController.setOnCopyCommand(onSelected(this::copyCommand));
        streamController.init(settingsController, this::openDeviceSettings);
        settingsController.setOnBack(navDevices::fire);
        settingsController.setOnShared(this::saveShared);
        performanceController.init(this::openDetails, navLogs::fire, this::applySuggestion, this::dismissSuggestion);
        detailsController.init(navDevices::fire, onSelected(d -> copy(d.serial(), "Serial copied")),
                this::applySuggestion, this::dismissSuggestion);
        settingsController.setOnApply(onSelected(d -> {
            if (saveSettings()) {
                restartIfRunning(d);
            }
        }));
        settingsController.setOnBehaviour(onSelected(this::applyBehaviour));
        settingsController.setOnEdited(this::refresh); // a preset-only change must update Apply too
        settingsController.optionsProperty().addListener((o, a, b) -> refresh());
        settingsController.setOnRefreshCapabilities(onSelected(d -> fetchCapabilities(d, true)));
        navDevices.fire();
        refresh();
    }

    public void init(Dialogs appDialogs, Runnable onToggleTheme, SettingsStore settingsStore, AppConfig appConfig) {
        dialogs = appDialogs;
        store = settingsStore;
        config = appConfig;
        libraryController.init(config, logPanel);
        settingsController.loadShared(config.shared());
        applied = withShared(applied);
        settingsController.setAppActions(dialogs::showToolPaths,
                () -> dialogs.showSaveFolders(this::mediaFoldersChanged), dark -> {
                    if (dark != (config.theme() == Theme.DARK)) {
                        themeButton.fire();
                    }
                }, this::reduceMotion, this::monitorPerformance);
        navAbout.setOnAction(e -> dialogs.showAbout());
        adbChip.setOnAction(e -> {
            if (toolsReady) {
                dialogs.showToolPaths();
            } else {
                showSetup(true);
            }
        });
        themeButton.setOnAction(e -> {
            onToggleTheme.run();
            showThemeIcon();
        });
        showThemeIcon();
    }

    /** Enables Refresh and "Pair device" once the tools are valid. Call on the FX thread. */
    public void attachAdb(AdbService adb, DeviceWatcher watcher, NetworkInfoService network, AppConfig config) {
        this.adb = adb;
        refreshDevices = watcher::refreshNow;
        diagnostics.adbRecovered();
        devicesController.setAdbActions(() -> {
            diagnostics.adbRecovered();
            toasts.show("Refreshing devices");
            watcher.refreshNow();
        }, () -> new WifiDialog(adb, network, config, logPanel, watcher::refreshNow)
                .show(root.getScene().getWindow(), devicesController.liveDevices()));
        refresh();
    }

    /** Tools are not usable: disable adb and scrcpy actions and empty the list. Call on the FX thread. */
    public void detachAdb() {
        adb = null;
        launcher = null;
        capabilities = null;
        refreshDevices = null;
        devicesController.setAdbActions(null, null);
        showDevices(List.of());
    }

    /**
     * Enables Start/Stop with a launcher for the validated scrcpy folder. A new capabilities service (empty cache)
     * comes with every validation. Call on the FX thread.
     */
    public void attachLauncher(ScrcpyLauncher l, CapabilitiesService caps) {
        launcher = l;
        capabilities = caps;
        refresh();
    }

    /** Receives each changed list from {@link DeviceWatcher}. Call on the FX thread. */
    public void showDevices(List<Device> devices) {
        devicesController.setDevices(devices);
        logPanel.addDevices(devices);
        refresh(); // a device's state may have changed without the selection changing
    }

    /** A session changed state ({@link ScrcpyLauncher} listener). Call on the FX thread. */
    public void onSessionStatus(String serial, ScrcpySession.Status st) {
        // A restart also reports the old session's end; only the serial's current session counts.
        if (st == status(serial)) {
            String name = deviceName(serial);
            switch (st.state()) {
                case RUNNING -> toasts.show("Mirroring " + name);
                case STOPPED -> toasts.show("Stopped mirroring " + name);
                case ERROR -> {
                    // A toast is enough when there's nothing to fix or a dialog is already open; the card has the reason.
                    boolean explained = diagnostics.session(st).filter(x -> dialogs.showDiagnosis(x, navLogs::fire))
                            .isPresent();
                    fail(serial, explained ? null
                            : st.exit().filter(x -> x == ScrcpyExitCode.DEVICE_DISCONNECTED).isPresent()
                            ? name + " disconnected" : "scrcpy failed on " + name);
                }
                default -> { }
            }
        }
        if (library.isVisible() && !st.state().active()) {
            libraryController.reload(); // it may have saved a recording
        }
        refresh();
    }

    /** A new adb polling error ({@link DeviceWatcher}); only a version conflict gets a dialog. FX thread. */
    public void onAdbError(String message) {
        diagnostics.adb(message).ifPresent(d -> {
            if (!dialogs.showDiagnosis(d, navLogs::fire)) {
                toasts.show(d.title(), "Open logs", navLogs::fire);
            }
        });
    }

    private void monitorPerformance(boolean on) {
        if (on == config.perfMonitorEnabled()) {
            return;
        }
        config.perfMonitorEnabled(on);
        try {
            config.save();
        } catch (UncheckedIOException e) {
            logPanel.warn("The performance monitor setting could not be saved: " + e.getMessage());
        }
        refresh();
    }

    private void reduceMotion(boolean on) {
        if (on == config.reducedMotion()) {
            return;
        }
        config.reducedMotion(on);
        Motion.setReduced(on);
        try {
            config.save();
        } catch (UncheckedIOException e) {
            logPanel.warn("Reduced motion could not be saved: " + e.getMessage());
        }
    }

    private String deviceName(String serial) {
        return devicesController.liveDevices().stream().filter(d -> d.serial().equals(serial)).findFirst()
                .map(Device::displayName).orElse(serial);
    }

    private void onShortcut(KeyEvent e) {
        if (setup.isVisible()) {
            return; // the pages behind it aren't in use yet
        }
        if (e.getCode() == KeyCode.ESCAPE && (details.isVisible()
                || settings.isVisible() && settingsController.forDevice())) {
            e.consume();
            navDevices.fire();
            return;
        }
        shortcuts.forEach((keys, action) -> {
            if (!keys.match(e) || typing(root.getScene().getFocusOwner())
                    && e.getCode() != KeyCode.F5 && e.getCode() != KeyCode.L) {
                return;
            }
            e.consume();
            if (held != e.getCode()) {
                held = e.getCode();
                action.run();
            }
        });
    }

    private static boolean typing(Node focus) {
        return focus instanceof TextInputControl t && t.isEditable() || focus instanceof Spinner<?> s && s.isEditable();
    }

    private void showPage(Button nav, Node page) {
        for (Node p : List.of(devicesPage, details, library, settings, logPanel)) {
            p.setVisible(p == page);
        }
        for (Button b : List.of(navDevices, navLibrary, navLogs, navSettings)) {
            b.pseudoClassStateChanged(ACTIVE, b == nav);
            b.setAccessibleText(pageName(b) + (b == nav ? CURRENT_PAGE : ""));
        }
        pageTitle.setText(pageName(nav));
        searchBox.setVisible(page == devicesPage); // it only filters the device list
    }

    /** The FXML's accessible text; the tooltip may also name a shortcut. */
    private static String pageName(Button nav) {
        return nav.getAccessibleText().replace(CURRENT_PAGE, "");
    }

    /** Colors an icon to say "look here" (new warnings in the log). */
    private static void alert(Button b, boolean on) {
        b.getStyleClass().remove("has-alert");
        if (on) {
            b.getStyleClass().add("has-alert");
        }
    }

    private void showThemeIcon() {
        themeIcon.setIconLiteral(config.theme() == Theme.DARK ? "fth-sun" : "fth-moon");
        settingsController.showAppSettings(config.theme() == Theme.DARK, config.reducedMotion(),
                config.perfMonitorEnabled());
    }

    /** Runs {@code action} with the selected device, if there is one. */
    private Runnable onSelected(Consumer<Device> action) {
        return () -> {
            Device d = devicesController.selected().get();
            if (d != null) {
                action.accept(d);
            }
        };
    }

    /** A row's action selects its device first, so the settings in use are always that device's. */
    private Consumer<Device> selecting(Consumer<Device> action) {
        return d -> {
            devicesController.select(d);
            action.accept(d);
        };
    }

    private ScrcpySession.Status status(String serial) {
        return launcher == null ? ScrcpySession.Status.IDLE : launcher.status(serial);
    }

    private DeviceStatus statusOf(Device d) {
        return DeviceStatus.of(d, status(d.serial()).state(), pending.get(d.serial()), failed.containsKey(d.serial()));
    }

    private boolean canStart(Device d) {
        return launcher != null && d.state() == DeviceState.DEVICE;
    }

    private boolean canAdb(Device d) {
        return adb != null && d.state() == DeviceState.DEVICE;
    }

    /** scrcpy is up, or an action on the device is under way. */
    private boolean busy(Device d) {
        return pending.containsKey(d.serial()) || status(d.serial()).state().active();
    }

    /** Brings every card up to date. Only changed nodes are touched, so it's cheap to call for any change. */
    private void refresh() {
        Device d = devicesController.selected().get();
        syncSettings(d);
        devicesController.refresh();
        settingsController.setApplyState(hasUnappliedChanges(), loadedSerial != null);
        settingsController.setDeviceName(d == null ? null : d.displayName());
        settingsController.setRefreshCapabilitiesEnabled(d != null && canStart(d) && capabilities != null);
        boolean armed = d != null && recordArmed.contains(d.serial());
        if (d == null) {
            selectedController.showNone();
            quickController.update(false, false, false, false);
            quickController.setBehaviourLock(false, false);
            settingsController.showCommand("");
        } else {
            DeviceStatus s = statusOf(d);
            ScrcpyOptions shown = settingsController.optionsProperty().get();
            selectedController.show(d, s, status(d.serial()), canStart(d), DeviceCapabilities.gate(shown, d),
                    settingsController.preset(), hasUnappliedChanges());
            quickController.update(canAdb(d), shooting, armed, !busy(d));
            quickController.setBehaviourLock(s.waiting(), busy(d) && armed);
            settingsController.showCommand(command(d));
            detailsController.showDevice(d);
        }
        if (d == null && details.isVisible()) {
            navDevices.fire(); // the phone whose details were open is gone
        }
        syncMonitors();
        showPerformance();
        showTimes();
    }

    /** Video, Audio and Window of the selected device; the sidebar's Settings has what all devices share. */
    private void openDeviceSettings() {
        settingsController.open(true);
        showPage(navDevices, settings);
    }

    /** The details page of the selected device, reached from the dashboard. */
    private void openDetails() {
        if (devicesController.selected().get() != null) {
            showPage(navDevices, details);
            showPerformance(); // it isn't kept up to date while hidden
            detailsController.opened();
        }
    }

    /** Exactly the listed devices that are mirroring have a monitor; a restarting mirror keeps the one it has. */
    private void syncMonitors() {
        Map<String, ScrcpySession.State> mirroring = new HashMap<>();
        if (adb != null && config != null && config.perfMonitorEnabled() && !closing) {
            devicesController.liveDevices().stream().filter(d -> d.state() == DeviceState.DEVICE)
                    .forEach(d -> mirroring.put(d.serial(), status(d.serial()).state()));
            mirroring.values().removeIf(state -> !state.active());
        }
        watched.keySet().stream().filter(serial -> !mirroring.containsKey(serial)).toList().forEach(serial -> {
            PerformanceMonitor m = watched.remove(serial).monitor();
            Thread.ofVirtual().start(m::close);
        });
        mirroring.forEach((serial, state) -> {
            if (state == ScrcpySession.State.RUNNING && !watched.containsKey(serial)) {
                snapshots.remove(serial);
                startMonitor(serial);
            }
        });
    }

    private void startMonitor(String serial) {
        AdbService a = adb;
        ScrcpyLauncher l = launcher;
        AtomicReference<PerformanceMonitor> self = new AtomicReference<>();
        PerformanceMonitor m = new PerformanceMonitor(() -> a.openShell(serial), () -> l.mirrorFps(serial),
                s -> Platform.runLater(() -> {
                    Watched w = watched.get(serial);
                    if (w == null || w.monitor() != self.get()) {
                        return; // sent just before the monitor was closed
                    }
                    snapshots.put(serial, s);
                    Device d = devicesController.selected().get();
                    if (d != null && d.serial().equals(serial)) {
                        showPerformance();
                    }
                }), message -> logPanel.info("[" + serial + "] " + message));
        self.set(m);
        watched.put(serial, new Watched(m, new PerfAdvisor()));
        m.start();
    }

    /** The performance card and the details page, for the selected device. */
    private void showPerformance() {
        Device d = devicesController.selected().get();
        PerfSnapshot s = d == null ? null : snapshots.get(d.serial());
        if (d == null || !watched.containsKey(d.serial()) || s == null) {
            String message = config != null && !config.perfMonitorEnabled()
                    ? "The performance monitor is off (Settings → App)"
                    : d != null && watched.containsKey(d.serial()) ? "Measuring…"
                    : "Start mirroring to see performance";
            performanceController.showIdle(d, message, s);
            detailsController.showIdle(message);
            selectedController.showApp(PerfText.UNKNOWN);
            return;
        }
        SuggestionBox.Shown suggestion = suggestion(d).map(x -> new SuggestionBox.Shown(x,
                !x.applyTo(applied.options()).equals(applied.options()),
                launcher.recording(d.serial()).isPresent())).orElse(null);
        performanceController.show(d, s, suggestion);
        selectedController.showApp(PerfText.app(s));
        if (details.isVisible()) {
            detailsController.showLive(d, s, suggestion);
        }
    }

    /** What to suggest for the selected device right now. */
    private Optional<PerfAdvisor.Suggestion> suggestion(Device d) {
        Watched w = watched.get(d.serial());
        PerfSnapshot s = snapshots.get(d.serial());
        return w == null || s == null ? Optional.empty()
                : w.advisor().advise(s, applied.options(), d.wifi(), System.nanoTime() / 1_000_000);
    }

    /** Saves and applies only what the suggestion changes; other edits keep waiting for Apply. */
    private void applySuggestion() {
        Device d = devicesController.selected().get();
        PerfAdvisor.Suggestion x = d == null ? null : suggestion(d).orElse(null);
        if (x == null || busyRecording(d) || statusOf(d).waiting()) {
            return;
        }
        ScrcpyOptions before = applied.options();
        ScrcpyOptions after = x.applyTo(before);
        boolean waiting = hasUnappliedChanges();
        Preset preset = x == PerfAdvisor.Suggestion.BATTERY ? Preset.LOW_BANDWIDTH : Preset.CUSTOM;
        ScrcpyOptions edited = settingsController.optionsProperty().get();
        ScrcpyOptions panel = edited.toBuilder()
                .maxSize(after.maxSize() == before.maxSize() ? edited.maxSize() : after.maxSize())
                .maxFps(after.maxFps() == before.maxFps() ? edited.maxFps() : after.maxFps())
                .videoBitRateM(after.videoBitRateM() == before.videoBitRateM() ? edited.videoBitRateM()
                        : after.videoBitRateM())
                .turnScreenOff(after.turnScreenOff()).build();
        if (!save(new SettingsStore.Saved(after, preset))) {
            toasts.show("The suggestion could not be saved", "Open logs", navLogs::fire);
            return;
        }
        settingsController.load(panel, waiting ? Preset.CUSTOM : preset);
        watched.get(d.serial()).advisor().restart();
        restartIfRunning(d);
    }

    private void dismissSuggestion() {
        Device d = devicesController.selected().get();
        if (d != null) {
            suggestion(d).ifPresent(watched.get(d.serial()).advisor()::dismiss);
            showPerformance();
        }
    }

    private boolean busyRecording(Device d) {
        return launcher == null || launcher.recording(d.serial()).isPresent();
    }

    /** Ends every monitor and its adb shells for good. Blocking; called once, when the app closes. */
    public void closeMonitors() {
        closing = true;
        List<Thread> closers = watched.values().stream()
                .map(w -> Thread.ofVirtual().start(w.monitor()::close)).toList();
        for (Thread t : closers) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private String command(Device d) {
        return launcher == null ? "" : ScrcpyCommandBuilder.preview(launcher.command(d,
                options(d, settingsController.optionsProperty().get())));
    }

    /** Recent sessions and the recording time; the clock only ticks while there is something to count. */
    private void showTimes() {
        List<HistoryEntry> history = launcher == null ? List.of() : launcher.history();
        performanceController.showHistory(history);
        Device d = devicesController.selected().get();
        selectedController.showRecording(d == null || launcher == null ? null : launcher.recording(d.serial())
                .map(r -> SessionPanelController.elapsed(Duration.between(r.since(), Instant.now()))).orElse(null));
        if (history.stream().noneMatch(h -> h.endedAt().isEmpty())) {
            clock.stop();
        } else if (clock.getStatus() != Animation.Status.RUNNING) {
            clock.play();
        }
    }

    /** Stops the clock; called when the window closes. */
    public void stopTimers() {
        clock.stop();
    }

    /** {@code wanted}, minus what the device can't do (§10: Android version, USB-only input), plus the record file if armed. */
    private ScrcpyOptions options(Device d, ScrcpyOptions wanted) {
        ScrcpyOptions o = DeviceCapabilities.gate(wanted, d).toBuilder().printFps(config.perfMonitorEnabled()).build();
        if (!recordArmed.contains(d.serial())) {
            return o;
        }
        // A fresh timestamp each time: called when Start/Apply is pressed, so recordings never overwrite.
        Path file = MediaFileNames.unique(config.effectiveRecordDir(), MediaFileNames.name(d.model(), d.serial(),
                LocalDateTime.now(), o.recordFormat().flag()));
        return o.toBuilder().record(file, o.recordFormat(), o.recordWithoutWindow()).build();
    }

    /**
     * Shows {@code p} for the device now and runs {@code work} on a virtual thread. The real status returns once the
     * work is done; a failed one has reported itself by then.
     */
    private void run(String serial, Pending p, Runnable work) {
        PauseTransition rollback = failed.remove(serial);
        if (rollback != null) {
            rollback.stop();
        }
        pending.put(serial, p);
        refresh();
        Thread.ofVirtual().start(() -> {
            try {
                work.run();
            } finally {
                Platform.runLater(() -> {
                    pending.remove(serial);
                    refresh();
                });
            }
        });
    }

    /** Shows "Error" on the device for a moment, with a toast saying why (null = a dialog did). FX thread. */
    private void fail(String serial, String message) {
        PauseTransition rollback = new PauseTransition(ROLLBACK);
        rollback.setOnFinished(e -> {
            failed.remove(serial, rollback);
            refresh();
        });
        PauseTransition before = failed.put(serial, rollback);
        if (before != null) {
            before.stop();
        }
        pending.remove(serial);
        rollback.play();
        if (message != null) {
            toasts.show(message, "Open logs", navLogs::fire);
        }
        refresh();
    }

    private void startOrStop(Device d) {
        ScrcpyLauncher l = launcher;
        DeviceStatus s = statusOf(d);
        if (l == null || s.waiting()) {
            return;
        }
        if (s.showStop()) {
            stop(d.serial());
            return;
        }
        if (!canStart(d)) {
            return;
        }
        if (hasUnappliedChanges()) {
            saveSettings(); // Start uses what the panel shows, so keep it (a failed save is only a warning)
        }
        ScrcpyOptions o = options(d, settingsController.optionsProperty().get());
        run(d.serial(), Pending.STARTING, () -> l.start(d, o));
    }

    /** By serial: the device may have been removed from the list in the meantime. */
    private void stop(String serial) {
        ScrcpyLauncher l = launcher;
        if (l == null || pending.containsKey(serial)) {
            return;
        }
        run(serial, Pending.STOPPING, () -> {
            l.stop(serial);
            if (l.isRunning(serial)) {
                Platform.runLater(() -> fail(serial, "scrcpy didn't stop. Try again."));
            }
        });
    }

    private List<MenuItem> moreActions(Device d) {
        devicesController.select(d);
        boolean armed = recordArmed.contains(d.serial());
        List<MenuItem> items = new ArrayList<>(List.of(
                item("Take screenshot", !canAdb(d) || shooting, () -> takeScreenshot(d)),
                item(armed ? "Don't record the next start" : "Record the next start", busy(d), () -> arm(d, !armed)),
                item("Copy serial", false, () -> copy(d.serial(), "Serial copied")),
                item("Copy command", launcher == null, () -> copyCommand(d)),
                item("Refresh capabilities", capabilities == null || !canStart(d), () -> fetchCapabilities(d, true))));
        if (d.wifi()) {
            items.add(item("Disconnect", adb == null || busy(d), () -> disconnect(d)));
        }
        return items;
    }

    private static MenuItem item(String text, boolean disabled, Runnable action) {
        MenuItem i = new MenuItem(text);
        i.setDisable(disabled);
        i.setOnAction(e -> action.run());
        return i;
    }

    private void arm(Device d, boolean armed) {
        if (armed) {
            recordArmed.add(d.serial());
        } else {
            recordArmed.remove(d.serial());
        }
        toasts.show(armed ? "The next start will be recorded" : "The next start won't be recorded");
        refresh();
    }

    private void copyCommand(Device d) {
        copy(command(d), "Command copied");
    }

    private void copy(String text, String toast) {
        ClipboardContent c = new ClipboardContent();
        c.putString(text);
        Clipboard.getSystemClipboard().setContent(c);
        toasts.show(toast);
    }

    /** Like the Wi-Fi dialog's Disconnect: the address is forgotten too, so the app doesn't reconnect to it. */
    private void disconnect(Device d) {
        AdbService a = adb;
        Runnable refreshNow = refreshDevices;
        if (a == null) {
            return;
        }
        run(d.serial(), Pending.DISCONNECTING, () -> {
            try {
                a.disconnectWifi(d.serial());
                refreshNow.run();
                Platform.runLater(() -> {
                    config.forgetWifiAddress(d.serial());
                    try {
                        config.save();
                    } catch (UncheckedIOException e) {
                        logPanel.warn("Could not forget " + d.serial() + ": " + e.getMessage());
                    }
                    logPanel.ok("Disconnected " + d.serial());
                    toasts.show("Disconnected " + d.displayName());
                });
                Thread.sleep(1000); // keeps "Disconnecting" up until the next poll drops the row
            } catch (AdbException e) {
                logPanel.error("[" + d.serial() + "] " + e.getMessage());
                Platform.runLater(() -> fail(d.serial(), "Could not disconnect " + d.displayName()));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
    }

    private void sendKey(Device d, AdbKeyEvent key) {
        AdbService a = adb;
        if (a == null) {
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                a.sendKeyEvent(d.serial(), key);
            } catch (AdbException e) {
                reportFailure(d, "The phone didn't get that key", e);
            }
        });
    }

    private void takeScreenshot(Device d) {
        AdbService a = adb;
        if (a == null || shooting) {
            return;
        }
        Path dir = config.effectiveScreenshotDir();
        shooting = true;
        toasts.show("Taking a screenshot");
        refresh();
        Thread.ofVirtual().start(() -> {
            try {
                Path file = a.captureScreenshot(d, dir);
                logPanel.ok("[" + d.serial() + "] Screenshot saved: " + file);
                toasts.show("Saved " + file.getFileName(), "Open folder", () -> Dialogs.openFolder(dir, logPanel));
            } catch (AdbException e) {
                reportFailure(d, "Could not take a screenshot", e);
            } finally {
                Platform.runLater(() -> {
                    shooting = false;
                    refresh();
                    if (library.isVisible()) {
                        libraryController.reload();
                    }
                });
            }
        });
    }

    private void reportFailure(Device d, String what, AdbException e) {
        logPanel.error("[" + d.serial() + "] " + e.getMessage());
        toasts.show(what, "Open logs", navLogs::fire);
    }

    /** The Save folders dialog changed a folder: the record path in the preview follows it. */
    public void mediaFoldersChanged() {
        refresh();
    }

    /**
     * Loads the selected device's saved settings when the selection changes, and keeps its capabilities and
     * Android version in the panel. No device: the panel keeps working in memory, nothing is saved.
     */
    private void syncSettings(Device d) {
        if (syncing) {
            return; // load()/setCapabilities() below fire refresh(), which would come back here
        }
        syncing = true;
        try {
            String serial = d == null ? null : d.serial();
            boolean switching = !Objects.equals(serial, loadedSerial);
            // Keep the old device's edits before anything below changes the panel.
            if (switching && loadedSerial != null && hasUnappliedChanges()) {
                unapplied.put(loadedSerial, shown());
            }
            CapabilitiesService caps = capabilities;
            if (d != null) {
                // Before load(): the encoder/display lists must already belong to this device.
                settingsController.setCapabilities(caps == null ? DeviceCapabilities.EMPTY
                        : caps.cached(serial).orElse(DeviceCapabilities.EMPTY), d);
            }
            if (switching) {
                loadedSerial = serial;
                applied = withShared(serial == null ? SettingsStore.Saved.DEFAULTS : store.load(serial));
                SettingsStore.Saved show = serial == null ? applied
                        : Objects.requireNonNullElse(unapplied.remove(serial), applied);
                settingsController.load(show.options(), show.preset());
            }
            if (d != null && caps != null && d.state() == DeviceState.DEVICE && caps.cached(serial).isEmpty()) {
                fetchCapabilities(d, false);
            }
        } finally {
            syncing = false;
        }
    }

    /** Asks scrcpy for the device's encoders, displays and cameras on a virtual thread (takes a few seconds). */
    private void fetchCapabilities(Device d, boolean refresh) {
        CapabilitiesService caps = capabilities;
        if (caps == null || !fetching.add(d.serial())) {
            return;
        }
        if (refresh) {
            logPanel.info("Refreshing capabilities of " + d.displayName() + "…");
        }
        Thread.ofVirtual().start(() -> {
            try {
                DeviceCapabilities c = refresh ? caps.refresh(d) : caps.get(d);
                Platform.runLater(() -> {
                    Device now = devicesController.selected().get();
                    if (now != null && now.serial().equals(d.serial())) { // the user may have moved on
                        settingsController.setCapabilities(c, now);
                    }
                });
            } catch (RuntimeException e) {
                logPanel.warn("Could not read capabilities of " + d.serial() + ": " + e);
            } finally {
                fetching.remove(d.serial());
            }
        });
    }

    /** Device settings as loaded, plus the Input and Recording settings in use for every device. */
    private SettingsStore.Saved withShared(SettingsStore.Saved s) {
        return new SettingsStore.Saved(s.options().withSharedOf(settingsController.optionsProperty().get()), s.preset());
    }

    /** An Input or Recording setting changed: kept for all devices at once. A running mirror isn't restarted. */
    private void saveShared() {
        config.shared(settingsController.optionsProperty().get());
        applied = withShared(applied); // not an edit that waits for Apply
        try {
            config.save();
        } catch (UncheckedIOException e) {
            logPanel.warn("Settings could not be saved: " + e.getMessage());
        }
        refresh();
    }

    /** What the panel shows right now. */
    private SettingsStore.Saved shown() {
        return new SettingsStore.Saved(settingsController.optionsProperty().get(), settingsController.preset());
    }

    private boolean hasUnappliedChanges() {
        return !shown().equals(applied);
    }

    /** Saves the panel for {@link #loadedSerial}. False (and a warning) if the file can't be written. */
    private boolean saveSettings() {
        if (loadedSerial == null) {
            return false;
        }
        return save(shown());
    }

    private boolean save(SettingsStore.Saved now) {
        try {
            store.save(loadedSerial, now.options(), now.preset());
            applied = now;
            return true;
        } catch (UncheckedIOException e) {
            logPanel.warn("Settings could not be saved: " + e.getMessage());
            return false;
        } finally {
            refresh();
        }
    }

    /** A Behaviour button: saves and applies only those settings; other edits keep waiting for Apply. */
    private void applyBehaviour(Device d) {
        if (save(new SettingsStore.Saved(applied.options().withBehaviourOf(shown().options()), applied.preset()))) {
            restartIfRunning(d);
        }
    }

    /** Puts the saved settings into effect: a running mirror restarts (§8) without asking, that's the point. */
    private void restartIfRunning(Device d) {
        ScrcpyLauncher l = launcher;
        if (l == null || d.state() != DeviceState.DEVICE || !l.isRunning(d.serial())) {
            logPanel.ok("Settings saved for " + d.displayName() + ".");
            toasts.show("Settings saved for " + d.displayName());
            return;
        }
        ScrcpyOptions o = options(d, applied.options());
        logPanel.info("Applying settings to " + d.displayName() + ": restarting scrcpy.");
        run(d.serial(), Pending.STARTING, () -> l.start(d, o));
    }

    public LogPanel log() {
        return logPanel;
    }

    /** The Setup page's own actions; call once, before the first tool check. */
    public void initSetup(ToolValidator validator, Runnable checkAgain, Consumer<String> openUrl) {
        setupController.init(validator, config, checkAgain, openUrl, () -> showSetup(false));
    }

    /** Setup covers the whole app, so nothing can be used before the tools are ready or the user skipped it. */
    private void showSetup(boolean on) {
        setup.setVisible(on);
        shell.setVisible(!on);
        if (on) {
            setupController.focus();
        } else {
            navDevices.requestFocus();
        }
    }

    /** The result of a tool check. Anything missing opens the Setup page; it stays open until the user closes it. */
    public void showToolStatus(ToolValidator.Result r) {
        toolsReady = r.ok();
        setupController.show(r);
        if (!r.ok() || setup.isVisible()) {
            showSetup(true);
        }
        adbChip.getStyleClass().remove("not-ready");
        if (!r.ok()) {
            adbChip.getStyleClass().add("not-ready");
        }
        adbChip.setText(r.ok() ? "adb " + adbVersion(r.adbVersionOutput()) : "Tools not ready");
    }

    /** The platform-tools version ({@code 37.0.1}) from {@code adb version}. */
    static String adbVersion(String output) {
        Matcher m = ADB_VERSION.matcher(output);
        return m.find() ? m.group(1) : "ready";
    }
}
