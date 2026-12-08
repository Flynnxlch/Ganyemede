package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyCommandBuilder;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpySession;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.util.List;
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

    private DevicePanelController devicePanel;
    private SessionPanelController session;
    private ScrcpyLauncher launcher; // null while the tools aren't valid
    private Runnable addDevice; // Wi-Fi dialog; null while the tools aren't valid
    private final DeviceMenu deviceMenu = new DeviceMenu();

    /** Called by FXMLLoader once the @FXML fields are injected. */
    @FXML
    private void initialize() {
        devicePanel = new DevicePanelController(deviceList, s -> status(s).state());
        session = new SessionPanelController(sessionTitle, sessionBadge, modelValue,
                serialValue, androidValue, sessionHint);
        devicePanel.selected().addListener((obs, old, now) -> refreshSession());
        startButton.setOnAction(e -> start());
        stopButton.setOnAction(e -> stop());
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

    public void init(Runnable onToolPaths, Runnable onToggleTheme) {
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
        devicePanel.setDevices(List.of());
        refreshSession();
    }

    /** Enables Start/Stop with a launcher for the validated scrcpy folder. Call on the FX thread. */
    public void attachLauncher(ScrcpyLauncher l) {
        launcher = l;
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

    /** Card, buttons and preview for the selected device. */
    private void refreshSession() {
        Device d = devicePanel.selected().get();
        ScrcpySession.Status st = d == null ? ScrcpySession.Status.IDLE : status(d.serial());
        session.show(d, st);
        startButton.setDisable(launcher == null || d == null || d.state() != DeviceState.DEVICE
                || st.state() == ScrcpySession.State.STARTING);
        stopButton.setDisable(launcher == null || d == null || !st.state().active());
        applyButton.setDisable(true); // Phase 4
        boolean preview = launcher != null && d != null;
        commandPreview.setText(preview
                ? ScrcpyCommandBuilder.preview(launcher.command(d, ScrcpyOptions.defaults())) : "");
        copyCommandButton.setDisable(!preview);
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
        startButton.setDisable(true); // until the STARTING status arrives, so a double click can't start twice
        Thread.ofVirtual().start(() -> l.start(d, ScrcpyOptions.defaults()));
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
