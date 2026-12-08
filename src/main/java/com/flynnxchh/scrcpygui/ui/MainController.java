package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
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
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.VBox;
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
    @FXML private Button applyButton;
    @FXML private TextField commandPreview;
    @FXML private Button copyCommandButton;
    @FXML private LogPanel logPanel;
    @FXML private Button settingsToggle;
    @FXML private FontIcon settingsToggleIcon;
    @FXML private Tooltip settingsToggleTip;
    @FXML private ScrollPane settingsPane;
    @FXML private SettingsPanelController settingsController; // from <fx:include fx:id="settings">

    private DevicePanelController devicePanel;
    private SessionPanelController session;
    private ScrcpyLauncher launcher; // null while the tools aren't valid
    private Runnable addDevice; // Wi-Fi dialog; null while the tools aren't valid
    private final DeviceMenu deviceMenu = new DeviceMenu();
    private SettingsStore store; // set by init()
    private CapabilitiesService capabilities; // null while the tools aren't valid
    private String loadedSerial; // whose settings the panel shows; edits are saved to this serial only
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
        applyButton.setOnAction(e -> apply());
        settingsController.setOnEdited(this::saveSettings);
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
        settingsToggle.setOnAction(e -> {
            boolean show = !settingsPane.isVisible();
            settingsPane.setVisible(show);
            settingsPane.setManaged(show); // unmanaged = takes no width, so the center gets the space
            settingsToggleIcon.setIconLiteral(show ? "mdal-chevron_right" : "mdal-chevron_left");
            String text = show ? "Hide settings" : "Show settings";
            settingsToggleTip.setText(text);
            settingsToggle.setAccessibleText(text);
        });
        refreshSession();
    }

    public void init(Runnable onToolPaths, Runnable onToggleTheme, SettingsStore settingsStore) {
        store = settingsStore;
        toolPathsButton.setOnAction(e -> onToolPaths.run());
        themeButton.setOnAction(e -> onToggleTheme.run());
    }

    /** Enables Refresh and "Add device" once the tools are valid. Call on the FX thread. */
    public void attachAdb(AdbService adb, DeviceWatcher watcher, AppConfig config) {
        refreshButton.setOnAction(e -> {
            logPanel.info("Refreshing devices…");
            watcher.refreshNow();
        });
        addDevice = () -> new WifiDialog(adb, config, logPanel, watcher::refreshNow)
                .show(devicesButton.getScene().getWindow(), devicePanel.devices());
        refreshButton.setDisable(false);
    }

    /** Tools are not usable: disable adb and scrcpy actions and empty the list. Call on the FX thread. */
    public void detachAdb() {
        refreshButton.setDisable(true);
        addDevice = null;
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
        applyButton.setDisable(!ready || st.state() != ScrcpySession.State.RUNNING);
        settingsController.setRefreshCapabilitiesEnabled(ready && capabilities != null);
        boolean preview = launcher != null && d != null;
        commandPreview.setText(preview ? ScrcpyCommandBuilder.preview(launcher.command(d, options(d))) : "");
        copyCommandButton.setDisable(!preview);
    }

    /** The panel's options, minus what the device's Android version can't do (§10). */
    private ScrcpyOptions options(Device d) {
        return DeviceCapabilities.gate(settingsController.optionsProperty().get(), d.sdkInt());
    }

    /**
     * Loads the selected device's saved settings when the selection changes, and keeps its capabilities and
     * Android version in the panel. No device: the panel keeps working in memory, nothing is saved.
     */
    private void syncSettings(Device d) {
        String serial = d == null ? null : d.serial();
        CapabilitiesService caps = capabilities;
        if (d != null) {
            // Before load(): the encoder/display lists must already belong to this device.
            settingsController.setCapabilities(caps == null ? DeviceCapabilities.EMPTY
                    : caps.cached(serial).orElse(DeviceCapabilities.EMPTY), d.sdkInt());
        }
        if (!Objects.equals(serial, loadedSerial)) {
            loadedSerial = serial;
            SettingsStore.Saved saved = serial == null ? SettingsStore.Saved.DEFAULTS : store.load(serial);
            settingsController.load(saved.options(), saved.preset()); // fires refreshSession via the listener
        }
        if (d != null && caps != null && d.state() == DeviceState.DEVICE && caps.cached(serial).isEmpty()) {
            fetchCapabilities(d, false);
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

    private void saveSettings() {
        if (loadedSerial == null) {
            return;
        }
        try {
            store.save(loadedSerial, settingsController.optionsProperty().get(), settingsController.preset());
        } catch (UncheckedIOException e) {
            logPanel.warn("Settings changed but could not be saved: " + e.getMessage());
        }
    }

    /** Restart with the new flags (§8). No confirmation: the user asked for exactly this. */
    private void apply() {
        Device d = devicePanel.selected().get();
        ScrcpyLauncher l = launcher;
        if (d == null || l == null) {
            return;
        }
        saveSettings();
        ScrcpyOptions o = options(d);
        applyButton.setDisable(true);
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
        toolStatus.setText(r.ok()
                ? "Tools ready: scrcpy " + r.versionLine().orElse("?") + ", bundled adb OK."
                : "Tools not ready. Open Tool paths (gear icon) to fix.");
    }
}
