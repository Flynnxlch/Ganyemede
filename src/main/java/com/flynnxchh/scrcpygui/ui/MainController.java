package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbException;
import com.flynnxchh.scrcpygui.adb.AdbKeyEvent;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.scrcpy.CapabilitiesService;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyCommandBuilder;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.SettingsStore;
import com.flynnxchh.scrcpygui.util.MediaFileNames;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.awt.Desktop;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.function.Consumer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.geometry.Bounds;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.DirectoryChooser;
import javafx.stage.Popup;
import org.kordamp.ikonli.javafx.FontIcon;

/** Wiring for main.fxml only; logic lives in services (CLAUDE.md §12). */
public class MainController {

    @FXML private Button refreshButton;
    @FXML private Button devicesButton;
    @FXML private Button hideDevicesButton;
    @FXML private VBox devicePane;
    @FXML private Button toolPathsButton;
    @FXML private Button themeButton;
    @FXML private ListView<Device> deviceList;
    @FXML private Label sessionTitle;
    @FXML private Label sessionBadge;
    @FXML private Label modelValue;
    @FXML private Label serialValue;
    @FXML private Label androidValue;
    @FXML private Label sessionHint;
    @FXML private Label toolStatus;
    @FXML private Button startButton;
    @FXML private Button stopButton;
    @FXML private TextArea commandPreview;
    @FXML private Button copyCommandButton;
    @FXML private LogPanel logPanel;
    @FXML private Button settingsToggle;
    @FXML private FontIcon settingsToggleIcon;
    @FXML private Tooltip settingsToggleTip;
    @FXML private ScrollPane settingsPane;
    @FXML private SettingsPanelController settingsController; // from <fx:include fx:id="settings">
    @FXML private Button infoButton;
    @FXML private VBox infoBox;
    @FXML private Button logsButton;
    @FXML private FontIcon logsIcon;
    @FXML private Tooltip logsTip;
    @FXML private ScrollPane mainPage;
    @FXML private VBox mainContent;
    @FXML private HBox rightPane;
    @FXML private Label recordingBadge;
    @FXML private ToggleButton recordToggle;
    @FXML private Tooltip recordTip;
    @FXML private HBox quickActions;
    @FXML private Button keyBack;
    @FXML private Button keyHome;
    @FXML private Button keyRecents;
    @FXML private Button keyVolumeDown;
    @FXML private Button keyVolumeUp;
    @FXML private Button keyWake;
    @FXML private Button keyPower;
    @FXML private Button screenshotButton;
    @FXML private HBox shotRow;
    @FXML private Label shotLabel;
    @FXML private Hyperlink openShotFolder;
    @FXML private VBox foldersBox;
    @FXML private Label recordDirLabel;
    @FXML private Button changeRecordDir;
    @FXML private Button openRecordDir;
    @FXML private Label screenshotDirLabel;
    @FXML private Button changeScreenshotDir;
    @FXML private Button openScreenshotDir;

    private DevicePanelController devicePanel;
    private SessionPanelController session;
    private ScrcpyLauncher launcher; // null while the tools aren't valid
    private Runnable addDevice; // Wi-Fi dialog; null while the tools aren't valid
    private final DeviceMenu deviceMenu = new DeviceMenu();
    private SettingsStore store; // set by init()
    private AppConfig config; // set by init()
    private AdbService adb; // null while the tools aren't valid
    /** Serials whose next Start records (the Record toggle); not saved, a recording is a per-session choice. */
    private final Set<String> recordArmed = new HashSet<>();
    private final Timeline recordingClock = new Timeline(
            new KeyFrame(javafx.util.Duration.seconds(1), e -> showRecordingTime()));
    private CapabilitiesService capabilities; // null while the tools aren't valid
    private String loadedSerial; // whose settings the panel shows; Apply saves to this serial only
    private SettingsStore.Saved applied = SettingsStore.Saved.DEFAULTS; // what's saved for loadedSerial
    /** Edits not applied yet, per serial, so switching to another phone and back doesn't lose them. */
    private final Map<String, SettingsStore.Saved> unapplied = new HashMap<>();
    private final Popup infoMenu = new Popup();
    private boolean devicePaneWasShown; // restored when leaving the Logs page
    private boolean syncing; // re-entrancy guard for syncSettings()
    private final Set<String> fetching = ConcurrentHashMap.newKeySet(); // capability queries in flight

    /** Called by FXMLLoader once the @FXML fields are injected. */
    @FXML
    private void initialize() {
        devicePanel = new DevicePanelController(deviceList, s -> status(s).state());
        session = new SessionPanelController(sessionTitle, sessionBadge, modelValue,
                serialValue, androidValue, sessionHint);
        devicePanel.selected().addListener((obs, old, now) -> refreshSession());
        startButton.setOnAction(e -> start());
        stopButton.setOnAction(e -> stop());
        recordingClock.setCycleCount(Animation.INDEFINITE);
        recordToggle.setOnAction(e -> {
            Device d = devicePanel.selected().get();
            if (d != null) {
                if (recordToggle.isSelected()) {
                    recordArmed.add(d.serial());
                } else {
                    recordArmed.remove(d.serial());
                }
            }
            refreshSession();
        });
        Map.of(keyBack, AdbKeyEvent.BACK, keyHome, AdbKeyEvent.HOME, keyRecents, AdbKeyEvent.RECENTS,
                keyVolumeDown, AdbKeyEvent.VOLUME_DOWN, keyVolumeUp, AdbKeyEvent.VOLUME_UP,
                keyWake, AdbKeyEvent.WAKE, keyPower, AdbKeyEvent.POWER)
                .forEach((button, key) -> button.setOnAction(e -> sendKey(key)));
        screenshotButton.setOnAction(e -> takeScreenshot());
        openShotFolder.setOnAction(e -> openFolder(config.effectiveScreenshotDir()));
        changeRecordDir.setOnAction(e -> chooseFolder("Recordings folder", config.effectiveRecordDir(),
                config::recordDir));
        changeScreenshotDir.setOnAction(e -> chooseFolder("Screenshots folder", config.effectiveScreenshotDir(),
                config::screenshotDir));
        openRecordDir.setOnAction(e -> openFolder(config.effectiveRecordDir()));
        openScreenshotDir.setOnAction(e -> openFolder(config.effectiveScreenshotDir()));
        mainContent.getChildren().add(settingsController.streamPane());
        settingsPane.setContent(settingsController.windowPane());
        settingsController.windowPane().getChildren().add(foldersBox);
        settingsController.setOnApply(this::apply);
        settingsController.setOnEdited(this::refreshSession); // a preset-only change must update Apply too
        settingsController.optionsProperty().addListener((o, a, b) -> refreshSession());
        settingsController.setOnRefreshCapabilities(() -> {
            Device d = devicePanel.selected().get();
            if (d != null && capabilities != null) {
                fetchCapabilities(d, true);
            }
        });
        copyCommandButton.setOnAction(e -> {
            ClipboardContent c = new ClipboardContent();
            c.putString(commandPreview.getText());
            Clipboard.getSystemClipboard().setContent(c);
            logPanel.ok("Command copied.");
        });
        devicesButton.setOnAction(e -> deviceMenu.show(devicesButton, devicePanel.devices(),
                devicePanel.selected().get(), s -> status(s).state(), devicePane.isVisible(),
                new DeviceMenu.Actions(devicePanel::select, addDevice,
                        () -> showDeviceList(!devicePane.isVisible()))));
        hideDevicesButton.setOnAction(e -> showDeviceList(false));
        infoMenu.setAutoHide(true);
        infoMenu.setHideOnEscape(true);
        // A popup has its own scene, so it doesn't inherit the main window's stylesheet.
        infoBox.getStylesheets().add(MainController.class.getResource("/com/flynnxchh/scrcpygui/styles.css")
                .toExternalForm());
        infoMenu.getContent().add(infoBox);
        infoButton.setOnAction(e -> {
            Bounds b = infoButton.localToScreen(infoButton.getBoundsInLocal());
            infoMenu.show(infoButton, b.getMinX(), b.getMaxY() + 4);
        });
        logsButton.setOnAction(e -> showLogs(!logPanel.isVisible()));
        logPanel.unseenProblemsProperty().addListener((o, a, unseen) -> alert(logsButton, unseen));
        settingsToggle.setOnAction(e -> {
            boolean show = !settingsPane.isVisible();
            settingsPane.setVisible(show);
            settingsPane.setManaged(show); // unmanaged = takes no width, so the center gets the space
            settingsToggleIcon.setIconLiteral(show ? "mdal-chevron_right" : "mdal-chevron_left");
            String text = show ? "Hide window settings" : "Show window settings";
            settingsToggleTip.setText(text);
            settingsToggle.setAccessibleText(text);
        });
        refreshSession();
    }

    public void init(Runnable onToolPaths, Runnable onToggleTheme, SettingsStore settingsStore, AppConfig appConfig) {
        store = settingsStore;
        config = appConfig;
        showFolders();
        toolPathsButton.setOnAction(e -> onToolPaths.run());
        themeButton.setOnAction(e -> onToggleTheme.run());
    }

    /** Enables Refresh and "Add device" once the tools are valid. Call on the FX thread. */
    public void attachAdb(AdbService adb, DeviceWatcher watcher, AppConfig config) {
        this.adb = adb;
        refreshButton.setOnAction(e -> {
            logPanel.info("Refreshing devices…");
            watcher.refreshNow();
        });
        addDevice = () -> new WifiDialog(adb, config, logPanel, watcher::refreshNow)
                .show(devicesButton.getScene().getWindow(), devicePanel.devices());
        refreshButton.setDisable(false);
        refreshSession();
    }

    /** Tools are not usable: disable adb and scrcpy actions and empty the list. Call on the FX thread. */
    public void detachAdb() {
        refreshButton.setDisable(true);
        addDevice = null;
        adb = null;
        launcher = null;
        capabilities = null;
        devicePanel.setDevices(List.of());
        refreshSession();
    }

    /**
     * Enables Start/Stop with a launcher for the validated scrcpy folder. A new capabilities service (empty cache)
     * comes with every validation. Call on the FX thread.
     */
    public void attachLauncher(ScrcpyLauncher l, CapabilitiesService caps) {
        launcher = l;
        capabilities = caps;
        refreshSession();
    }

    /** Receives each changed list from {@link DeviceWatcher}. Call on the FX thread. */
    public void showDevices(List<Device> devices) {
        devicePanel.setDevices(devices);
        refreshSession(); // the selected device's state may have changed without the selection changing
    }

    /** A session changed state ({@link ScrcpyLauncher} listener). Call on the FX thread. */
    public void onSessionStatus(String serial, ScrcpySession.Status st) {
        devicePanel.refreshCells();
        refreshSession();
    }

    /** Logs replace the whole page (main page, side panels); the Logs button becomes "Back". */
    private void showLogs(boolean show) {
        if (show) {
            devicePaneWasShown = devicePane.isVisible();
            showDeviceList(false);
        } else {
            showDeviceList(devicePaneWasShown);
        }
        logPanel.setVisible(show);
        mainPage.setVisible(!show);
        rightPane.setVisible(!show);
        rightPane.setManaged(!show);
        logsIcon.setIconLiteral(show ? "mdal-arrow_back" : "mdal-article");
        String text = show ? "Back to main page" : "Logs";
        logsTip.setText(text);
        logsButton.setAccessibleText(text);
    }

    /** Colors a toolbar icon to say "look here" (new warnings, tools not ready). */
    private static void alert(Button b, boolean on) {
        b.getStyleClass().remove("has-alert");
        if (on) {
            b.getStyleClass().add("has-alert");
        }
    }

    /** The full device list on the left; hidden by default, the toolbar menu shows a compact view. */
    private void showDeviceList(boolean show) {
        devicePane.setVisible(show);
        devicePane.setManaged(show);
    }

    private ScrcpySession.Status status(String serial) {
        return launcher == null ? ScrcpySession.Status.IDLE : launcher.status(serial);
    }

    /** Card, buttons, settings panel and preview for the selected device. */
    private void refreshSession() {
        Device d = devicePanel.selected().get();
        syncSettings(d);
        ScrcpySession.Status st = d == null ? ScrcpySession.Status.IDLE : status(d.serial());
        session.show(d, st);
        boolean ready = launcher != null && d != null && d.state() == DeviceState.DEVICE;
        startButton.setDisable(!ready || st.state() == ScrcpySession.State.STARTING);
        stopButton.setDisable(launcher == null || d == null || !st.state().active());
        settingsController.setApplyState(hasUnappliedChanges(), loadedSerial != null);
        settingsController.setRefreshCapabilitiesEnabled(ready && capabilities != null);
        boolean canAdb = adb != null && d != null && d.state() == DeviceState.DEVICE;
        quickActions.setDisable(!canAdb);
        // Option A: recording is chosen per launch, so it can't change while scrcpy runs.
        boolean active = st.state().active();
        recordToggle.setDisable(d == null || active);
        recordToggle.setSelected(d != null && recordArmed.contains(d.serial()));
        recordTip.setText(active ? "Stop mirroring to turn recording on or off"
                : "Record to a file when you press Start");
        settingsController.setRecordArmed(recordToggle.isSelected());
        if (d != null && shotRow.getUserData() != null && !d.serial().equals(shotRow.getUserData())) {
            showShotRow(null, null); // the last screenshot belongs to another device
        }
        showRecordingTime();
        boolean preview = launcher != null && d != null;
        commandPreview.setText(preview ? ScrcpyCommandBuilder.preview(launcher.command(d, options(d))) : "");
        copyCommandButton.setDisable(!preview);
    }

    /** The panel's options, minus what the device's Android version can't do (§10). */
    private ScrcpyOptions options(Device d) {
        ScrcpyOptions o = DeviceCapabilities.gate(settingsController.optionsProperty().get(), d.sdkInt());
        if (!recordArmed.contains(d.serial())) {
            return o;
        }
        // A fresh timestamp each time: called when Start/Apply is pressed, so recordings never overwrite.
        Path file = config.effectiveRecordDir().resolve(MediaFileNames.name(d.model(), d.serial(),
                LocalDateTime.now(), o.recordFormat().flag()));
        return o.toBuilder().record(file, o.recordFormat(), o.recordWithoutWindow()).build();
    }

    /** The recording badge for the selected device; the clock only ticks while there is something to show. */
    private void showRecordingTime() {
        Device d = devicePanel.selected().get();
        ScrcpyLauncher l = launcher;
        var rec = d == null || l == null ? java.util.Optional.<ScrcpySession.Recording>empty()
                : l.recording(d.serial());
        recordingBadge.setVisible(rec.isPresent());
        recordingBadge.setManaged(rec.isPresent());
        if (rec.isEmpty()) {
            recordingClock.stop();
            return;
        }
        String time = SessionPanelController.elapsed(java.time.Duration.between(rec.get().since(), Instant.now()));
        recordingBadge.setText("Recording " + time);
        recordingBadge.setAccessibleText("Recording, " + time + " elapsed, to " + rec.get().file());
        if (recordingClock.getStatus() != Animation.Status.RUNNING) {
            recordingClock.play();
        }
    }

    /** Stops the recording clock; called when the window closes. */
    public void stopTimers() {
        recordingClock.stop();
    }

    private void sendKey(AdbKeyEvent key) {
        Device d = devicePanel.selected().get();
        AdbService a = adb;
        if (d == null || a == null) {
            return;
        }
        Thread.ofVirtual().start(() -> {
            try {
                a.sendKeyEvent(d.serial(), key);
            } catch (AdbException e) {
                logPanel.error("[" + d.serial() + "] " + e.getMessage());
            }
        });
    }

    private void takeScreenshot() {
        Device d = devicePanel.selected().get();
        AdbService a = adb;
        if (d == null || a == null) {
            return;
        }
        Path dir = config.effectiveScreenshotDir();
        screenshotButton.setDisable(true); // one at a time; a PNG can take a few seconds
        Thread.ofVirtual().start(() -> {
            try {
                Path file = a.captureScreenshot(d, dir);
                logPanel.ok("[" + d.serial() + "] Screenshot saved: " + file);
                Platform.runLater(() -> showShotRow(d.serial(), "Saved " + file.getFileName()));
            } catch (AdbException e) {
                logPanel.error("[" + d.serial() + "] " + e.getMessage());
            } finally {
                Platform.runLater(() -> screenshotButton.setDisable(false));
            }
        });
    }

    /** @param serial whose screenshot it is, or null to hide the row */
    private void showShotRow(String serial, String text) {
        shotRow.setUserData(serial);
        shotRow.setVisible(serial != null);
        shotRow.setManaged(serial != null);
        shotLabel.setText(text == null ? "" : text);
    }

    private void chooseFolder(String title, Path current, Consumer<Path> set) {
        DirectoryChooser chooser = new DirectoryChooser();
        chooser.setTitle(title);
        if (Files.isDirectory(current)) {
            chooser.setInitialDirectory(current.toFile());
        }
        var chosen = chooser.showDialog(foldersBox.getScene().getWindow());
        if (chosen == null) {
            return;
        }
        set.accept(chosen.toPath());
        try {
            config.save();
            logPanel.ok(title + " set to " + chosen + ".");
        } catch (UncheckedIOException e) {
            logPanel.warn(title + " changed but could not be saved: " + e.getMessage());
        }
        showFolders();
        refreshSession(); // the record path in the preview
    }

    private void showFolders() {
        recordDirLabel.setText(config.effectiveRecordDir().toString());
        screenshotDirLabel.setText(config.effectiveScreenshotDir().toString());
    }

    /** Creates the folder if needed and opens it in Explorer, off the FX thread (Desktop calls can block). */
    private void openFolder(Path dir) {
        Thread.ofVirtual().start(() -> {
            try {
                Files.createDirectories(dir);
                if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
                    logPanel.warn("Opening folders isn't supported here. The folder is " + dir);
                    return;
                }
                Desktop.getDesktop().open(dir.toFile());
            } catch (IOException | RuntimeException e) {
                logPanel.error("Could not open " + dir + ": " + e.getMessage());
            }
        });
    }

    /**
     * Loads the selected device's saved settings when the selection changes, and keeps its capabilities and
     * Android version in the panel. No device: the panel keeps working in memory, nothing is saved.
     */
    private void syncSettings(Device d) {
        if (syncing) {
            return; // load()/setCapabilities() below fire refreshSession(), which would come back here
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
                    Device now = devicePanel.selected().get();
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
        SettingsStore.Saved now = shown();
        try {
            store.save(loadedSerial, now.options(), now.preset());
            applied = now;
            return true;
        } catch (UncheckedIOException e) {
            logPanel.warn("Settings could not be saved: " + e.getMessage());
            return false;
        } finally {
            refreshSession();
        }
    }

    /** Saves the changes; a running mirror restarts with the new flags (§8), without asking: that's the point. */
    private void apply() {
        Device d = devicePanel.selected().get();
        if (d == null || !saveSettings()) {
            return;
        }
        ScrcpyLauncher l = launcher;
        if (l == null || d.state() != DeviceState.DEVICE || !l.isRunning(d.serial())) {
            logPanel.ok("Settings saved for " + d.displayName() + ".");
            return;
        }
        ScrcpyOptions o = options(d);
        startButton.setDisable(true);
        logPanel.info("Applying settings to " + d.displayName() + ": restarting scrcpy.");
        Thread.ofVirtual().start(() -> l.start(d, o));
    }

    private void start() {
        Device d = devicePanel.selected().get();
        ScrcpyLauncher l = launcher;
        if (d == null || l == null) {
            return;
        }
        if (l.isRunning(d.serial())) {
            Alert confirm = new Alert(Alert.AlertType.CONFIRMATION,
                    "scrcpy is already mirroring this device. Stop it and start again?", ButtonType.OK,
                    ButtonType.CANCEL);
            confirm.initOwner(startButton.getScene().getWindow());
            confirm.setTitle("Restart mirroring");
            confirm.setHeaderText("Restart mirroring on " + d.displayName() + "?");
            if (confirm.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) {
                return;
            }
        }
        if (hasUnappliedChanges()) {
            saveSettings(); // Start uses what the panel shows, so keep it (a failed save is only a warning)
        }
        ScrcpyOptions o = options(d);
        startButton.setDisable(true); // until the STARTING status arrives, so a double click can't start twice
        Thread.ofVirtual().start(() -> l.start(d, o));
    }

    private void stop() {
        Device d = devicePanel.selected().get();
        ScrcpyLauncher l = launcher;
        if (d == null || l == null) {
            return;
        }
        stopButton.setDisable(true);
        Thread.ofVirtual().start(() -> l.stop(d.serial()));
    }

    public LogPanel log() {
        return logPanel;
    }

    public void showToolStatus(ToolValidator.Result r) {
        toolStatus.getStyleClass().removeAll(Styles.TEXT_MUTED, Styles.SUCCESS, Styles.DANGER);
        toolStatus.getStyleClass().add(r.ok() ? Styles.SUCCESS : Styles.DANGER);
        alert(infoButton, !r.ok());
        toolStatus.setText(r.ok()
                ? "Tools ready: scrcpy " + r.versionLine().orElse("?") + ", bundled adb OK."
                : "Tools not ready. Open Tool paths (gear icon) to fix.");
    }
}
