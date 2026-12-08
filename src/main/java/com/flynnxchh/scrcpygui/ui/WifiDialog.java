package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.util.LogSink;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

/** Wi-Fi adb (§9): enable TCP/IP on a USB phone, then connect or disconnect by IP. adb runs on virtual threads. */
final class WifiDialog {

    private final AdbService adb;
    private final LogSink log;
    private final Runnable onChanged;

    private final ComboBox<Device> usbDevices = new ComboBox<>();
    private final TextField address = new TextField();
    private final Label status = new Label("Plug the phone in by USB first, or type the address of a phone "
            + "that already has TCP/IP enabled.");
    private final Button enable = new Button("Enable TCP/IP & detect IP", new FontIcon("mdmz-wifi_tethering"));
    private final Button connect = new Button("Connect", new FontIcon("mdal-link"));
    private final Button disconnect = new Button("Disconnect", new FontIcon("mdal-link_off"));

    /** @param onChanged runs after a successful adb change (the app refreshes the device list) */
    WifiDialog(AdbService adb, LogSink log, Runnable onChanged) {
        this.adb = adb;
        this.log = log;
        this.onChanged = onChanged;
    }

    void show(Window owner, List<Device> devices) {
        usbDevices.getItems().setAll(devices.stream()
                .filter(d -> !d.wifi() && d.state() == DeviceState.DEVICE).toList());
        usbDevices.getSelectionModel().selectFirst();
        usbDevices.setPromptText("No USB device connected");
        usbDevices.setMaxWidth(Double.MAX_VALUE);
        usbDevices.setConverter(new StringConverter<>() {
            @Override public String toString(Device d) { return d == null ? "" : d.displayName() + " (" + d.serial() + ")"; }
            @Override public Device fromString(String s) { return null; }
        });
        enable.setDisable(usbDevices.getValue() == null);

        address.setPromptText("192.168.1.25:5555");
        HBox.setHgrow(address, Priority.ALWAYS);
        connect.getStyleClass().add(Styles.ACCENT);
        disconnect.getStyleClass().add(Styles.BUTTON_OUTLINED);
        status.setWrapText(true);

        enable.setOnAction(e -> enableTcpIp());
        connect.setOnAction(e -> withAddress(hp -> runAdb("Connecting to " + hp + "…",
                () -> adb.connectWifi(hp), this::done)));
        disconnect.setOnAction(e -> withAddress(hp -> runAdb("Disconnecting " + hp + "…",
                () -> adb.disconnectWifi(hp), this::done)));

        Label step1 = new Label("1. Enable Wi-Fi debugging on a USB phone");
        Label step2 = new Label("2. Connect to the phone's IP");
        step1.getStyleClass().add("section-title");
        step2.getStyleClass().add("section-title");

        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.initOwner(owner);
        dialog.setTitle("Connect over Wi-Fi");
        dialog.setHeaderText("The phone and this PC must be on the same Wi-Fi network.");
        dialog.getDialogPane().setContent(new VBox(10, step1, usbDevices, enable, step2,
                new HBox(8, address, connect, disconnect), status));
        dialog.getDialogPane().setPrefWidth(560);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        dialog.show();
    }

    /** Reads the IP first: {@code tcpip} restarts adbd on the phone, so a shell call right after it often fails. */
    private void enableTcpIp() {
        Device d = usbDevices.getValue();
        runAdb("Enabling TCP/IP on " + d.displayName() + "…", () -> {
            Optional<String> ip = adb.detectWifiIp(d.serial());
            adb.enableTcpIp(d.serial(), AdbService.DEFAULT_PORT);
            return ip.orElse("");
        }, ip -> {
            if (ip.isEmpty()) {
                fail("TCP/IP is enabled, but no Wi-Fi IP was found. Is the phone on Wi-Fi? Type its IP "
                        + "(Settings → About phone → Status) and press Connect.");
            } else {
                address.setText(ip + ":" + AdbService.DEFAULT_PORT);
                succeed("TCP/IP enabled on " + d.displayName() + " (IP " + ip + "). Press Connect; "
                        + "you can unplug the USB cable afterwards.");
            }
        });
    }

    private void withAddress(Consumer<String> action) {
        AdbService.normalizeHostPort(address.getText()).ifPresentOrElse(action,
                () -> setStatus(Styles.DANGER, "Type the phone's IP address, for example 192.168.1.25 or 192.168.1.25:5555."));
    }

    private void done(String adbMessage) {
        succeed(adbMessage);
        onChanged.run();
    }

    /** Runs {@code work} off the FX thread with the buttons disabled, then reports on the FX thread. */
    private void runAdb(String busyText, Supplier<String> work, Consumer<String> onOk) {
        setBusy(true);
        status.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        status.setText(busyText);
        log.info(busyText);
        Thread.ofVirtual().start(() -> {
            try {
                String result = work.get();
                Platform.runLater(() -> {
                    setBusy(false);
                    onOk.accept(result);
                });
            } catch (RuntimeException ex) { // AdbException carries a user message; others are bugs, still shown
                Platform.runLater(() -> {
                    setBusy(false);
                    fail(ex.getMessage());
                    onChanged.run(); // a failed connect can still leave an "offline" entry worth showing
                });
            }
        });
    }

    private void setBusy(boolean busy) {
        usbDevices.setDisable(busy);
        address.setDisable(busy);
        connect.setDisable(busy);
        disconnect.setDisable(busy);
        enable.setDisable(busy || usbDevices.getValue() == null);
    }

    private void succeed(String text) {
        setStatus(Styles.SUCCESS, text);
        log.ok(text);
    }

    private void fail(String text) {
        setStatus(Styles.DANGER, text);
        log.error(text);
    }

    private void setStatus(String style, String text) {
        status.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        status.getStyleClass().add(style);
        status.setText(text);
    }
}
