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
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.SettingsStore;
import com.flynnxchh.scrcpygui.settings.Theme;
import com.flynnxchh.scrcpygui.ui.DeviceStatus.Pending;
import com.flynnxchh.scrcpygui.util.MediaFileNames;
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
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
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
import javafx.scene.control.TextField;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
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
    private static final Pattern ADB_VERSION = Pattern.compile("(?m)^Version ([\\d.]+)");

    @FXML private StackPane root;
    @FXML private Button navDevices;
    @FXML private Button navLogs;
    @FXML private Button navSettings;
    @FXML private Label pageTitle;
    @FXML private HBox searchBox;
    @FXML private TextField search;
    @FXML private Button adbChip;
    @FXML private Button themeButton;
    @FXML private FontIcon themeIcon;
    @FXML private Node devicesPage;
    @FXML private Node settings;
    @FXML private LogPanel logPanel;
    @FXML private ToastHost toasts;
    // One per <fx:include>: the include's fx:id + "Controller".
    @FXML private DevicePanelController devicesController;
    @FXML private SessionPanelController selectedController;
    @FXML private QuickActionsController quickController;
    @FXML private StreamCardController streamController;
    @FXML private RecentSessionsController recentController;
    @FXML private SettingsPanelController settingsController;

    private ScrcpyLauncher launcher; // null while the tools aren't valid
    private AdbService adb; // same
    private CapabilitiesService capabilities; // same
    private Runnable refreshDevices; // same
    private SettingsStore store; // set by init()
    private AppConfig config; // set by init()
    /** Actions the user started that haven't finished, per serial: shown instead of the real status. */
    private final Map<String, Pending> pending = new HashMap<>();
    /** Failures still shown as "Error", per serial; the timer ends it. */
    private final Map<String, PauseTransition> failed = new HashMap<>();
    /** Serials whose next start records (the Record toggle); not saved, a recording is a per-session choice. */
    private final Set<String> recordArmed = new HashSet<>();
    private boolean shooting; // one screenshot at a time; a PNG can take a few seconds
    /** Durations and the recording time; ticks only while a session is active. */
    private final Timeline clock = new Timeline(new KeyFrame(javafx.util.Duration.seconds(1), e -> showTimes()));
    private String loadedSerial; // whose settings the panel shows; Apply saves to this serial only
    private SettingsStore.Saved applied = SettingsStore.Saved.DEFAULTS; // what's saved for loadedSerial
    /** Edits not applied yet, per serial, so switching to another phone and back doesn't lose them. */
    private final Map<String, SettingsStore.Saved> unapplied = new HashMap<>();
    private boolean syncing; // re-entrancy guard for syncSettings()
    private final Set<String> fetching = ConcurrentHashMap.newKeySet(); // capability queries in flight

    /** Called by FXMLLoader once the @FXML fields are injected. */
    @FXML
    private void initialize() {
        clock.setCycleCount(Animation.INDEFINITE);
        root.heightProperty().addListener((o, a, h) ->
                root.pseudoClassStateChanged(COMPACT, h.doubleValue() < COMPACT_HEIGHT));
        navDevices.setOnAction(e -> showPage(navDevices, devicesPage));
        navLogs.setOnAction(e -> showPage(navLogs, logPanel));
        navSettings.setOnAction(e -> showPage(navSettings, settings));
        logPanel.unseenProblemsProperty().addListener((o, a, unseen) -> alert(navLogs, unseen));
        search.textProperty().addListener((o, a, text) -> devicesController.setQuery(text));

        devicesController.init(new DeviceRow.Actions(selecting(this::startOrStop), selecting(d -> navSettings.fire()),
                this::moreActions), this::statusOf, this::canStart);
        devicesController.selected().addListener((o, old, now) -> refresh());
        selectedController.init(onSelected(this::startOrStop));
        quickController.init(key -> onSelected(d -> sendKey(d, key)).run(), onSelected(this::takeScreenshot),
                armed -> onSelected(d -> arm(d, armed)).run(), onSelected(this::copyCommand));
        streamController.init(settingsController, navSettings::fire);
        recentController.init(navLogs::fire);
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

    public void init(Runnable onToolPaths, Runnable onSaveFolders, Runnable onToggleTheme,
                     SettingsStore settingsStore, AppConfig appConfig) {
        store = settingsStore;
        config = appConfig;
        settingsController.setAppActions(onToolPaths, onSaveFolders);
        adbChip.setOnAction(e -> onToolPaths.run());
        themeButton.setOnAction(e -> {
            onToggleTheme.run();
            showThemeIcon();
        });
        showThemeIcon();
    }

    /** Enables Refresh and "Pair device" once the tools are valid. Call on the FX thread. */
    public void attachAdb(AdbService adb, DeviceWatcher watcher, AppConfig config) {
        this.adb = adb;
        refreshDevices = watcher::refreshNow;
        devicesController.setAdbActions(() -> {
            toasts.show("Refreshing devices");
            watcher.refreshNow();
        }, () -> new WifiDialog(adb, config, logPanel, watcher::refreshNow)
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
                case ERROR -> fail(serial, st.exit().filter(x -> x == ScrcpyExitCode.DEVICE_DISCONNECTED).isPresent()
                        ? name + " disconnected" : "scrcpy failed on " + name); // the card shows the reason
                default -> { }
            }
        }
        refresh();
    }

    private String deviceName(String serial) {
        return devicesController.liveDevices().stream().filter(d -> d.serial().equals(serial)).findFirst()
                .map(Device::displayName).orElse(serial);
    }

    private void showPage(Button nav, Node page) {
        for (Node p : List.of(devicesPage, settings, logPanel)) {
            p.setVisible(p == page);
        }
        for (Button b : List.of(navDevices, navLogs, navSettings)) {
            b.pseudoClassStateChanged(ACTIVE, b == nav);
            b.setAccessibleText(b.getTooltip().getText() + (b == nav ? ", current page" : ""));
        }
        pageTitle.setText(nav.getTooltip().getText());
        searchBox.setVisible(page == devicesPage); // it only filters the device list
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
        settingsController.setRecordArmed(armed);
        if (d == null) {
            selectedController.showNone();
            quickController.update(false, false, false, false, "");
            settingsController.setBehaviourLock(false, false);
        } else {
            DeviceStatus s = statusOf(d);
            ScrcpyOptions shown = settingsController.optionsProperty().get();
            selectedController.show(d, s, status(d.serial()), canStart(d), DeviceCapabilities.gate(shown, d),
                    settingsController.preset(), hasUnappliedChanges());
            quickController.update(canAdb(d), shooting, armed, !busy(d), command(d));
            settingsController.setBehaviourLock(s.waiting(), busy(d) && armed);
        }
        showTimes();
    }

    private String command(Device d) {
        return launcher == null ? "" : ScrcpyCommandBuilder.preview(launcher.command(d,
                options(d, settingsController.optionsProperty().get())));
    }

    /** Recent sessions and the recording time; the clock only ticks while there is something to count. */
    private void showTimes() {
        List<HistoryEntry> history = launcher == null ? List.of() : launcher.history();
        recentController.show(history);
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
        ScrcpyOptions o = DeviceCapabilities.gate(wanted, d);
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
    private void run(Device d, Pending p, Runnable work) {
        PauseTransition rollback = failed.remove(d.serial());
        if (rollback != null) {
            rollback.stop();
        }
        pending.put(d.serial(), p);
        refresh();
        Thread.ofVirtual().start(() -> {
            try {
                work.run();
            } finally {
                Platform.runLater(() -> {
                    pending.remove(d.serial());
                    refresh();
                });
            }
        });
    }

    /** Shows "Error" on the device for a moment, with a toast saying why. FX thread. */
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
        toasts.show(message, "Open logs", navLogs::fire);
        refresh();
    }

    private void startOrStop(Device d) {
        ScrcpyLauncher l = launcher;
        DeviceStatus s = statusOf(d);
        if (l == null || s.waiting()) {
            return;
        }
        if (s.showStop()) {
            run(d, Pending.STOPPING, () -> {
                l.stop(d.serial());
                if (l.isRunning(d.serial())) {
                    Platform.runLater(() -> fail(d.serial(), "scrcpy didn't stop. Try again."));
                }
            });
            return;
        }
        if (!canStart(d)) {
            return;
        }
        if (hasUnappliedChanges()) {
            saveSettings(); // Start uses what the panel shows, so keep it (a failed save is only a warning)
        }
        ScrcpyOptions o = options(d, settingsController.optionsProperty().get());
        run(d, Pending.STARTING, () -> l.start(d, o));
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
        run(d, Pending.DISCONNECTING, () -> {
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
                        : caps.cached(serial).orElse(DeviceCapabilities.EMPTY), d.sdkInt());
            }
            if (switching) {
                loadedSerial = serial;
                applied = serial == null ? SettingsStore.Saved.DEFAULTS : store.load(serial);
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
                        settingsController.setCapabilities(c, now.sdkInt());
                    }
                });
            } catch (RuntimeException e) {
                logPanel.warn("Could not read capabilities of " + d.serial() + ": " + e);
            } finally {
                fetching.remove(d.serial());
            }
        });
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
        run(d, Pending.STARTING, () -> l.start(d, o));
    }

    public LogPanel log() {
        return logPanel;
    }

    public void showToolStatus(ToolValidator.Result r) {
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
