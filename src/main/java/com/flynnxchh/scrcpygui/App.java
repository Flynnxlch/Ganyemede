package com.flynnxchh.scrcpygui;

import com.flynnxchh.scrcpygui.adb.AdbException;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.DeviceWatcher;
import com.flynnxchh.scrcpygui.scrcpy.CapabilitiesService;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyLauncher;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.settings.SettingsStore;
import com.flynnxchh.scrcpygui.ui.Dialogs;
import com.flynnxchh.scrcpygui.ui.LogPanel;
import com.flynnxchh.scrcpygui.ui.MainController;
import com.flynnxchh.scrcpygui.ui.Motion;
import com.flynnxchh.scrcpygui.ui.ThemeManager;
import com.flynnxchh.scrcpygui.util.NetworkInfoService;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.SystemProcessRunner;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import com.flynnxchh.scrcpygui.util.ToolValidator;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.fxml.FXMLLoader;
import javafx.geometry.Rectangle2D;
import javafx.scene.control.Alert;
import javafx.scene.image.Image;
import javafx.stage.Screen;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

/** JavaFX entry point: theme, main window, startup tool check, shutdown cleanup. */
public class App extends Application {

    private final AtomicBoolean shutDown = new AtomicBoolean();
    private final SystemProcessRunner runner = new SystemProcessRunner();
    private final ToolValidator validator = new ToolValidator(runner);

    private AppConfig config;
    private MainController controller;
    private volatile DeviceWatcher watcher; // written on the FX thread, also read by the shutdown hook
    private volatile ScrcpyLauncher launcher; // same

    @Override
    public void start(Stage stage) throws Exception {
        if (Os.current() == Os.OTHER) {
            new Alert(Alert.AlertType.ERROR, "This system is not supported. scrcpy GUI runs on Windows and Linux.").showAndWait();
            Platform.exit();
            return;
        }
        config = AppConfig.forUser().load();
        ThemeManager theme = new ThemeManager(config);
        ThemeManager.loadFonts();
        theme.applySaved();
        Motion.setReduced(config.reducedMotion());

        FXMLLoader loader = new FXMLLoader(App.class.getResource("main.fxml"));
        Parent root = loader.load();
        controller = loader.getController();
        Dialogs dialogs = new Dialogs(stage, config, validator, controller.log(), this::runSelfCheck);
        controller.init(dialogs, () -> {
            try {
                theme.toggle();
                controller.log().ok("Theme switched to " + config.theme().name().toLowerCase() + " and saved.");
            } catch (UncheckedIOException e) {
                controller.log().warn("Theme changed but could not be saved: " + e.getMessage());
            }
        }, new SettingsStore(config.file().getParent()), config);

        controller.initSetup(validator, this::runSelfCheck, getHostServices()::showDocument);

        // Sized from the usable screen area (no taskbar), so small or high-DPI screens fit.
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        Scene scene = new Scene(root);
        stage.setWidth(Math.min(1280, screen.getWidth() * 0.92));
        stage.setHeight(Math.min(800, screen.getHeight() * 0.92));
        theme.attach(scene);
        for (int size : new int[] {32, 256}) {
            stage.getIcons().add(new Image(App.class.getResourceAsStream("icons/app-" + size + ".png")));
        }
        stage.setTitle("scrcpy GUI");
        stage.setMinWidth(Math.min(1024, screen.getWidth() * 0.78));
        stage.setMinHeight(Math.min(620, screen.getHeight() * 0.82));
        stage.setMaxWidth(screen.getWidth());
        stage.setMaxHeight(screen.getHeight());
        stage.setScene(scene);
        stage.setOnCloseRequest(e -> {
            controller.stopTimers();
            shutdown();
        });
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown));
        stage.show();
        System.out.println("scrcpy GUI is open."); // launcher/Launcher.java waits for exactly this line

        runSelfCheck();
    }

    /** Resolves and validates scrcpy + adb on a virtual thread, then reports on the FX thread. */
    private void runSelfCheck() {
        LogPanel log = controller.log();
        log.info("Checking tools…");
        Thread.ofVirtual().start(() -> {
            ToolValidator.Result result;
            Optional<ToolPaths.Resolved> resolved;
            try {
                resolved = ToolPaths.forThisPc().resolve(config.scrcpyDir());
                result = validator.validate(resolved, config);
            } catch (RuntimeException e) {
                log.error("Tool check failed: " + e);
                return;
            }
            result.summaryLines().forEach(log::info);
            result.warnings().forEach(log::warn);
            result.problems().forEach(log::error);
            if (result.ok()) {
                log.ok("Tools ready: scrcpy " + result.versionLine().orElseThrow() + " and adb work.");
            }
            Platform.runLater(() -> {
                controller.showToolStatus(result);
                if (result.ok()) {
                    startWatcher(resolved.orElseThrow());
                } else {
                    stopWatcher();
                    stopLauncher();
                    controller.detachAdb();
                }
            });
        });
    }

    /** (Re)starts device polling with the adb of a validated scrcpy folder. FX thread. */
    private void startWatcher(ToolPaths.Resolved resolved) {
        stopWatcher();
        AdbService adb = new AdbService(runner, config.effectiveAdb(resolved), resolved.scrcpyDir());
        watcher = new DeviceWatcher(adb, controller.log(), Platform::runLater, controller::showDevices,
                controller::onAdbError);
        controller.attachAdb(adb, watcher, new NetworkInfoService(runner), config);
        watcher.start();
        startLauncher(resolved);
        controller.log().info("Watching for devices with " + config.effectiveAdb(resolved));
        if (config.wifiAutoReconnect() && !config.wifiAddresses().isEmpty()) {
            reconnectWifi(adb, watcher);
        }
    }

    /**
     * Opt-in (Wi-Fi dialog): adb forgets {@code adb connect} targets when its server restarts, e.g. after a reboot.
     * Only the phone saved for each address is kept connected (see {@link AdbService#reconnectIfSame}).
     */
    private void reconnectWifi(AdbService adb, DeviceWatcher w) {
        LogPanel log = controller.log();
        Map<String, String> saved = new LinkedHashMap<>();
        config.wifiAddresses().forEach(hp -> saved.put(hp, config.wifiSerial(hp)));
        Thread.ofVirtual().start(() -> {
            for (var e : saved.entrySet()) {
                String hp = e.getKey();
                try {
                    String serial = adb.reconnectIfSame(hp, e.getValue());
                    log.ok("Reconnected " + hp + " (" + serial + ")");
                    if (e.getValue().isEmpty()) { // trust on first use: remember which phone this address is
                        Platform.runLater(() -> {
                            config.rememberWifiAddress(hp, serial);
                            try {
                                config.save();
                            } catch (UncheckedIOException ex) {
                                log.warn("Could not save the Wi-Fi phone's serial: " + ex.getMessage());
                            }
                        });
                    }
                } catch (AdbException ex) {
                    // info, not warn: a phone that's off or away is normal and shouldn't mark the log.
                    log.info("Could not reconnect " + hp + ": " + ex.getMessage());
                }
            }
            w.refreshNow();
        });
    }

    /** Re-validating the same folder keeps running mirrors; a different scrcpy or adb replaces the launcher. */
    private void startLauncher(ToolPaths.Resolved resolved) {
        Path adb = config.effectiveAdb(resolved);
        CapabilitiesService caps = new CapabilitiesService(runner, resolved, adb, controller.log());
        ScrcpyLauncher l = launcher;
        if (l != null && l.scrcpyDir().equals(resolved.scrcpyDir()) && l.adb().equals(adb.toAbsolutePath())) {
            controller.attachLauncher(l, caps);
            return;
        }
        stopLauncher();
        launcher = new ScrcpyLauncher(runner, resolved, adb, controller.log(), Platform::runLater,
                controller::onSessionStatus);
        controller.attachLauncher(launcher, caps);
    }

    /** Stops every mirror off the FX thread, since stopping can wait up to ~3 s per process. */
    private void stopLauncher() {
        ScrcpyLauncher l = launcher;
        launcher = null;
        if (l != null) {
            Thread.ofVirtual().start(l::stopAll);
        }
    }

    private void stopWatcher() {
        DeviceWatcher w = watcher;
        if (w != null) {
            w.stop();
            watcher = null;
        }
    }

    /** Called by the window close and the JVM shutdown hook; safe to run more than once. */
    private void shutdown() {
        if (!shutDown.compareAndSet(false, true)) {
            return;
        }
        stopWatcher(); // the adb server itself stays running (§8)
        Thread monitors = Thread.ofVirtual().start(controller::closeMonitors);
        ScrcpyLauncher l = launcher;
        if (l != null) {
            l.stopAll(); // blocking on purpose: no scrcpy window may outlive the app
        }
        try {
            monitors.join(5000); // nor any adb shell
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
