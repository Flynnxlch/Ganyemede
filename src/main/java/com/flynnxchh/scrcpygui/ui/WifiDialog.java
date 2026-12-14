package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbException;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.LogSink;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import javafx.application.Platform;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Wi-Fi adb (§9), in two parts: connect a phone (USB setup, IP address or pairing code, one shown at a time), and
 * act on a phone that is already connected. adb runs on virtual threads.
 */
final class WifiDialog {

    private enum Method {
        USB("USB cable (first-time setup)"),
        IP("IP address (already set up)"),
        PAIRING("Pairing code (Android 11+, no cable)");

        private final String label;

        Method(String label) {
            this.label = label;
        }

        @Override public String toString() {
            return label;
        }
    }

    private final AdbService adb;
    private final AppConfig config;
    private final LogSink log;
    private final Runnable onChanged;

    private final ComboBox<Method> method = new ComboBox<>();
    private final ComboBox<Device> usbDevices = deviceBox("USB phone");
    private final Button setUp = new Button("Set up and connect", new FontIcon("mdmz-wifi_tethering"));
    private final TextField address = new TextField();
    private final Button connect = new Button("Connect", new FontIcon("mdal-link"));
    private final TextField pairAddress = new TextField();
    private final TextField pairCode = new TextField();
    private final Button pair = new Button("Pair", new FontIcon("mdal-lock_open"));
    private final Label methodHint = hint();

    private final ComboBox<Device> connected = deviceBox("Phone connected over Wi-Fi");
    private final Button disconnect = new Button("Disconnect", new FontIcon("mdal-link_off"));
    private final Button turnOff =
            new Button("Disconnect and turn off Wi-Fi access", new FontIcon("mdmz-portable_wifi_off"));
    private final Label connectedHint = hint();

    private final CheckBox autoReconnect = new CheckBox("Reconnect to my Wi-Fi phones when the app starts");
    private final Label status = new Label();
    private final Dialog<ButtonType> dialog = new Dialog<>();
    private boolean busy;

    /** @param onChanged runs after a successful adb change (the app refreshes the device list) */
    WifiDialog(AdbService adb, AppConfig config, LogSink log, Runnable onChanged) {
        this.adb = adb;
        this.config = config;
        this.log = log;
        this.onChanged = onChanged;
    }

    /** @param devices the app's live list, so both phone dropdowns follow phones coming and going */
    void show(Window owner, ObservableList<Device> devices) {
        method.getItems().setAll(Method.values());
        method.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(method, Priority.ALWAYS);
        Label methodLabel = new Label("How to connect");
        methodLabel.setLabelFor(method);
        HBox methodRow = row(methodLabel, method);

        address.setPromptText("192.168.1.25:5555");
        address.setAccessibleText("Phone IP address");
        pairAddress.setPromptText("192.168.1.25:37099");
        pairAddress.setAccessibleText("Pairing IP address and port");
        pairCode.setPromptText("6-digit code");
        pairCode.setAccessibleText("6-digit pairing code");
        pairCode.setPrefColumnCount(8);
        HBox.setHgrow(address, Priority.ALWAYS);
        HBox.setHgrow(pairAddress, Priority.ALWAYS);
        for (Button b : List.of(setUp, connect, pair)) {
            b.getStyleClass().add(Styles.ACCENT);
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        setUp.setOnAction(e -> setUpAndConnect());
        connect.setOnAction(e -> AdbService.normalizeHostPort(address.getText()).ifPresentOrElse(
                hp -> runAdb("Connecting to " + hp + "…", () -> connectTo(hp, () -> adb.connectWifi(hp)),
                        this::connected),
                () -> setStatus(Styles.DANGER,
                        "Type the phone's IP address, for example 192.168.1.25 or 192.168.1.25:5555.")));
        pair.setOnAction(e -> pair());

        HBox usbRow = row(usbDevices, setUp);
        HBox ipRow = row(address, connect);
        HBox pairRow = row(pairAddress, pairCode, pair);
        method.valueProperty().addListener((o, was, now) -> {
            show(usbRow, now == Method.USB);
            show(ipRow, now == Method.IP);
            show(pairRow, now == Method.PAIRING);
            update();
        });

        for (Button b : List.of(disconnect, turnOff)) {
            b.getStyleClass().add(Styles.BUTTON_OUTLINED);
        }
        disconnect.setOnAction(e -> {
            String serial = connected.getValue().serial();
            runAdb("Disconnecting " + serial + "…", () -> adb.disconnectWifi(serial), msg -> forget(serial, msg));
        });
        turnOff.setOnAction(e -> turnOffWifiAccess(connected.getValue().serial()));
        connected.valueProperty().addListener((o, was, now) -> update());

        autoReconnect.setSelected(config.wifiAutoReconnect());
        autoReconnect.setWrapText(true);
        autoReconnect.setOnAction(e -> {
            config.wifiAutoReconnect(autoReconnect.isSelected());
            saveConfig();
        });
        status.setWrapText(true);

        Label publicWifi = new Label("On shared or public Wi-Fi, anyone on the network can try to connect to a phone "
                + "set up by USB cable. Prefer a pairing code there, or turn off Wi-Fi access when you're done.");
        publicWifi.setWrapText(true);
        publicWifi.getStyleClass().addAll(Styles.WARNING, Styles.TEXT_SMALL);

        Label connectTitle = new Label("Connect a phone");
        Label connectedTitle = new Label("Connected over Wi-Fi");
        connectTitle.getStyleClass().add("section-title");
        connectedTitle.getStyleClass().add("section-title");

        ListChangeListener<Device> onDevices = c -> showDevices(devices);
        devices.addListener(onDevices);
        dialog.setOnHidden(e -> devices.removeListener(onDevices));

        dialog.initOwner(owner);
        dialog.setTitle("Connect over Wi-Fi");
        dialog.setHeaderText("The phone and this PC must be on the same Wi-Fi network.");
        dialog.getDialogPane().setContent(new VBox(10,
                connectTitle, methodRow, usbRow, ipRow, pairRow, methodHint, publicWifi,
                connectedTitle, connected, new HBox(8, disconnect, turnOff), connectedHint,
                autoReconnect, status));
        dialog.getDialogPane().setPrefWidth(640);
        dialog.getDialogPane().getButtonTypes().setAll(ButtonType.CLOSE);
        method.setValue(Method.USB);
        showDevices(devices);
        dialog.show();
    }

    private void showDevices(List<Device> devices) {
        refill(usbDevices, devices.stream().filter(d -> !d.wifi() && d.state() == DeviceState.DEVICE).toList());
        refill(connected, devices.stream().filter(Device::wifi).toList());
        update();
    }

    /** Replaces the items; the same phone stays selected while it is listed. */
    private static void refill(ComboBox<Device> box, List<Device> items) {
        Device before = box.getValue();
        box.getItems().setAll(items);
        box.setValue(items.stream().filter(d -> before != null && d.serial().equals(before.serial())).findFirst()
                .orElse(items.isEmpty() ? null : items.get(0)));
    }

    /** Reads the IP first: {@code tcpip} restarts adbd on the phone, so a shell call right after it often fails. */
    private void setUpAndConnect() {
        Device d = usbDevices.getValue();
        runAdb("Setting up " + d.displayName() + " for Wi-Fi…", () -> {
            Optional<String> ip = adb.detectWifiIp(d.serial());
            adb.enableTcpIp(d.serial(), AdbService.DEFAULT_PORT);
            String hp = ip.map(i -> i + ":" + AdbService.DEFAULT_PORT).orElse("");
            // Setup is done either way, so a retry only needs the IP address method.
            Platform.runLater(() -> {
                address.setText(hp);
                method.setValue(Method.IP);
            });
            if (hp.isEmpty()) {
                throw new AdbException("The phone is set up, but its Wi-Fi IP wasn't found. Is it on Wi-Fi? Type its "
                        + "IP (Settings → About phone → Status) above and press Connect.");
            }
            return connectTo(hp, () -> {
                adb.connectAfterRestart(hp);
                return d.displayName() + " is connected at " + hp + ". You can unplug the USB cable.";
            });
        }, this::connected);
    }

    private record Connection(String hostPort, String message, String phoneSerial) {
    }

    private Connection connectTo(String hostPort, Supplier<String> connectCall) {
        String msg = connectCall.get();
        String serial = "";
        try {
            serial = adb.phoneSerial(hostPort).orElse("");
        } catch (AdbException ex) {
            // still waiting for "Allow debugging?": the serial is learned at the next startup reconnect
        }
        return new Connection(hostPort, msg, serial);
    }

    private void connected(Connection c) {
        config.rememberWifiAddress(c.hostPort(), c.phoneSerial());
        saveConfig();
        done(c.message());
    }

    private void turnOffWifiAccess(String hp) {
        runAdb("Turning off Wi-Fi access on " + hp + "…", () -> {
            adb.disableTcpIp(hp);
            try {
                adb.disconnectWifi(hp); // drop adb's stale "offline" entry
            } catch (AdbException ignored) {
                // already gone
            }
            return "Wi-Fi access is off on " + hp + ". To use Wi-Fi again, set the phone up with a USB cable.";
        }, msg -> forget(hp, msg));
    }

    private void forget(String hostPort, String message) {
        config.forgetWifiAddress(hostPort);
        saveConfig();
        done(message);
    }

    /** The pairing port differs from the connect port and changes every time, so it must be typed. */
    private void pair() {
        String hp = pairAddress.getText().strip();
        String code = pairCode.getText().strip();
        if (!hp.contains(":") || AdbService.normalizeHostPort(hp).isEmpty()) {
            setStatus(Styles.DANGER, "Type the IP address and port shown on the phone, for example 192.168.1.25:37099.");
            return;
        }
        if (!code.matches("\\d{6}")) {
            setStatus(Styles.DANGER, "Type the 6-digit pairing code shown on the phone.");
            return;
        }
        runAdb("Pairing with " + hp + "…", () -> adb.pair(hp, code), msg -> {
            pairCode.clear(); // single-use
            done(msg + ". The phone should appear in the list within a few seconds. If it doesn't, "
                    + "choose IP address above and type the IP:port from the Wireless debugging screen (not the "
                    + "pairing port).");
        });
    }

    private void saveConfig() {
        try {
            config.save();
        } catch (UncheckedIOException e) {
            log.warn("Wi-Fi setting changed but could not be saved: " + e.getMessage());
        }
    }

    private void done(String adbMessage) {
        succeed(adbMessage);
        onChanged.run();
    }

    /** Runs {@code work} off the FX thread with the buttons disabled, then reports on the FX thread. */
    private <T> void runAdb(String busyText, Supplier<T> work, Consumer<T> onOk) {
        setBusy(true);
        status.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        status.setText(busyText);
        log.info(busyText);
        Thread.ofVirtual().start(() -> {
            try {
                T result = work.get();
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
        this.busy = busy;
        update();
    }

    /** Enables the controls that make sense now and explains the ones that don't. */
    private void update() {
        for (Control c : List.of(method, usbDevices, address, connect, pairAddress, pairCode, pair, connected,
                autoReconnect)) {
            c.setDisable(busy);
        }
        setUp.setDisable(busy || usbDevices.getValue() == null);
        methodHint.setText(method.getValue() == null ? "" : switch (method.getValue()) {
            case USB -> usbDevices.getValue() == null
                    ? "No USB phone found. Plug it in and allow USB debugging on the phone."
                    : "Turns on Wi-Fi access on the phone and connects to it. Needed again after the phone restarts.";
            case IP -> "For a phone you already set up by USB cable, or the IP address and port shown on its "
                    + "Wireless debugging screen.";
            case PAIRING -> "On the phone: Developer options → Wireless debugging → Pair device with pairing code. "
                    + "Type the IP:port and code shown there.";
        });

        Device d = connected.getValue();
        // Port 5555 is what USB setup opens; any other port is the phone's own Wireless debugging.
        boolean setUpByUsb = d != null && d.serial().endsWith(":" + AdbService.DEFAULT_PORT);
        disconnect.setDisable(busy || d == null);
        turnOff.setDisable(busy || !setUpByUsb || d.state() != DeviceState.DEVICE);
        if (d == null) {
            connectedHint.setText("No phone is connected over Wi-Fi.");
        } else if (!setUpByUsb) {
            connectedHint.setText("This phone uses Wireless debugging and can reconnect by itself. To turn off its "
                    + "Wi-Fi access, switch off Wireless debugging on the phone.");
        } else if (d.state() != DeviceState.DEVICE) {
            connectedHint.setText("This phone isn't responding (" + d.state().label() + "), so its Wi-Fi access "
                    + "can't be turned off from here.");
        } else {
            connectedHint.setText("Disconnect keeps Wi-Fi access on, so you can connect again by IP address. Turning "
                    + "it off means you need the USB cable to set it up again.");
        }
        fitWindow();
    }

    /** The content height changes with the method and the messages; sizeToScene alone measures labels unwrapped. */
    private void fitWindow() {
        if (dialog.isShowing()) {
            DialogPane pane = dialog.getDialogPane();
            pane.applyCss();
            pane.setPrefHeight(Region.USE_COMPUTED_SIZE);
            pane.setPrefHeight(pane.prefHeight(pane.getWidth()));
            pane.getScene().getWindow().sizeToScene();
        }
    }

    private static void show(Node node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private static HBox row(Node... children) {
        HBox row = new HBox(8, children);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    private static Label hint() {
        Label l = new Label();
        l.setWrapText(true);
        l.getStyleClass().addAll(Styles.TEXT_MUTED, Styles.TEXT_SMALL);
        return l;
    }

    private static ComboBox<Device> deviceBox(String accessibleText) {
        ComboBox<Device> box = new ComboBox<>();
        box.setAccessibleText(accessibleText);
        box.setPromptText("No phone");
        box.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setConverter(new StringConverter<>() {
            @Override public String toString(Device d) {
                return d == null ? "" : d.displayName() + " (" + d.serial() + ")";
            }
            @Override public Device fromString(String s) { return null; }
        });
        box.setButtonCell(new ListCell<>() { // promptText disappears once a phone has been shown and removed
            @Override protected void updateItem(Device d, boolean empty) {
                super.updateItem(d, empty);
                setText(d == null ? "No phone" : box.getConverter().toString(d));
            }
        });
        return box;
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
        fitWindow();
    }
}
