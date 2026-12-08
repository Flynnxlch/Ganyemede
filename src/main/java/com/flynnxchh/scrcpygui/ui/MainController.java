package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.util.List;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;

/** Wiring for main.fxml only; logic lives in services (CLAUDE.md §12). */
public class MainController {

    @FXML private Button refreshButton;
    @FXML private Button wifiButton;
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
    @FXML private LogPanel logPanel;

    private DevicePanelController devicePanel;

    /** Called by FXMLLoader once the @FXML fields are injected. */
    @FXML
    private void initialize() {
        devicePanel = new DevicePanelController(deviceList);
        SessionPanelController session = new SessionPanelController(sessionTitle, sessionBadge, modelValue,
                serialValue, androidValue, sessionHint);
        devicePanel.selected().addListener((obs, old, now) -> session.show(now));
    }

    public void init(Runnable onToolPaths, Runnable onToggleTheme) {
        toolPathsButton.setOnAction(e -> onToolPaths.run());
        themeButton.setOnAction(e -> onToggleTheme.run());
    }

    /** Enables Refresh and Wi-Fi once the tools are valid. Call on the FX thread. */
    public void attachAdb(AdbService adb, DeviceWatcher watcher, AppConfig config) {
        refreshButton.setOnAction(e -> {
            logPanel.info("Refreshing devices…");
            watcher.refreshNow();
        });
        wifiButton.setOnAction(e -> new WifiDialog(adb, config, logPanel, watcher::refreshNow)
                .show(wifiButton.getScene().getWindow(), devicePanel.devices()));
        refreshButton.setDisable(false);
        wifiButton.setDisable(false);
    }

    /** Tools are not usable: disable adb actions and empty the list. Call on the FX thread. */
    public void detachAdb() {
        refreshButton.setDisable(true);
        wifiButton.setDisable(true);
        devicePanel.setDevices(List.of());
    }

    /** Receives each changed list from {@link DeviceWatcher}. Call on the FX thread. */
    public void showDevices(List<Device> devices) {
        devicePanel.setDevices(devices);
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
