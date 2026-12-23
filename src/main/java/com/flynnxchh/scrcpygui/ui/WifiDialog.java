package com.flynnxchh.scrcpygui.ui;

import atlantafx.base.theme.Styles;
import com.flynnxchh.scrcpygui.adb.AdbException;
import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.WifiCandidate;
import com.flynnxchh.scrcpygui.adb.WifiCandidate.Kind;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.NetworkInfoService;
import com.flynnxchh.scrcpygui.util.WifiNetworkInfo;
import com.flynnxchh.scrcpygui.util.WifiNetworkInfo.NetworkProfile;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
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
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.Duration;
import javafx.util.StringConverter;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * Wi-Fi adb (§9), in two parts: how to connect a phone (one method shown at a time), and the phones on this PC's
 * Wi-Fi, connected or found by a scan, with the network they are on. adb and the scan run on virtual threads.
 */
final class WifiDialog {

    enum Method {
        SAME_WIFI("Same Wi-Fi / Hotspot (auto-discover)"),
        PAIRING("Pairing code (Android 11+, no cable)"),
        IP("IP address (already set up)"),
        USB("USB cable (first-time setup)");

        private final String label;

        Method(String label) {
            this.label = label;
        }

        @Override public String toString() {
            return label;
        }
    }

    private final AdbService adb;
    private final NetworkInfoService network;
    private final AppConfig config;
    private final LogSink log;
    private final Runnable onChanged;

    // Package-visible controls are read by WifiDialogTest.
    final ComboBox<Method> method = new ComboBox<>();
    final Label found = new Label();
    final Button scanAgain = new Button("Scan again", new FontIcon("fth-refresh-cw"));
    private final ComboBox<Device> usbDevices =
            phoneBox("USB phone", d -> d.displayName() + " (" + d.serial() + ")");
    private final Button setUp = new Button("Set up and connect", new FontIcon("fth-wifi"));
    private final TextField address = new TextField();
    private final Button connect = new Button("Connect", new FontIcon("fth-link"));
    final TextField pairAddress = new TextField();
    final TextField pairCode = new TextField();
    final Button pair = new Button("Pair", new FontIcon("fth-key"));
    private final Label methodHint = hint();

    private final FontIcon pillIcon = new FontIcon("fth-wifi");
    final Label pillName = new Label();
    final Label pillAddress = new Label();
    final Label pillProfile = new Label();
    final HBox pill = new HBox(pillIcon, pillName, pillAddress, pillProfile);
    final Tooltip pillTip = new Tooltip();
    private final Button scanIcon = new Button(null, new FontIcon("fth-refresh-cw"));
    final ComboBox<WifiCandidate> phones = phoneBox("Phone on this Wi-Fi", WifiCandidate::displayLabel);
    final Button connectFound = new Button("Connect", new FontIcon("fth-link"));
    final Button disconnect = new Button("Disconnect", new FontIcon("fth-x-circle"));
    final Button turnOff = new Button("Disconnect and turn off Wi-Fi access", new FontIcon("fth-wifi-off"));
    private final Label phoneHint = hint();
    final Label networkWarning = new Label();

    private final CheckBox autoReconnect = new CheckBox("Reconnect to my Wi-Fi phones when the app starts");
    final Label status = new Label();
    final Dialog<ButtonType> dialog = new Dialog<>();
    private boolean busy;

    private ObservableList<Device> devices;
    private boolean scanning;
    private WifiNetworkInfo info; // null until the first scan ends
    private List<AdbService.MdnsService> mdns = List.of();

    // The phone announces its pairing address only while its code is on screen, so the pairing form keeps looking.
    private final Timeline pairingSearch = new Timeline(new KeyFrame(Duration.seconds(2), e -> findPairing()));
    private boolean searching;
    private String filledAddress = ""; // what the search typed; anything else is the user's and is left alone
    private String pairWith = "";      // the phone that refused to connect, preferred over other phones

    /** @param onChanged runs after a successful adb change (the app refreshes the device list) */
    WifiDialog(AdbService adb, NetworkInfoService network, AppConfig config, LogSink log, Runnable onChanged) {
        this.adb = adb;
        this.network = network;
        this.config = config;
        this.log = log;
        this.onChanged = onChanged;
    }

    /** @param devices the app's live list, so both phone dropdowns follow phones coming and going */
    void show(Window owner, ObservableList<Device> devices) {
        this.devices = devices;
        method.getItems().setAll(Method.values());
        method.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(method, Priority.ALWAYS);
        Label methodLabel = new Label("How to connect");
        methodLabel.setLabelFor(method);
        methodLabel.setMinWidth(Region.USE_PREF_SIZE);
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
        for (Button b : List.of(setUp, connect, pair, connectFound)) {
            b.getStyleClass().add("btn-primary");
            b.setMinWidth(Region.USE_PREF_SIZE);
        }
        setUp.setOnAction(e -> setUpAndConnect());
        connect.setOnAction(e -> AdbService.normalizeHostPort(address.getText()).ifPresentOrElse(
                this::connectWifi,
                () -> setStatus(Styles.DANGER,
                        "Type the phone's IP address, for example 192.168.1.25 or 192.168.1.25:5555.")));
        pair.setOnAction(e -> pair());

        found.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(found, Priority.ALWAYS);
        scanAgain.getStyleClass().add("btn-outline");
        scanAgain.setMinWidth(Region.USE_PREF_SIZE);
        scanAgain.setOnAction(e -> scan());
        HBox foundRow = row(found, scanAgain);
        HBox usbRow = row(usbDevices, setUp);
        HBox ipRow = row(address, connect);
        HBox pairRow = row(pairAddress, pairCode, pair);
        method.valueProperty().addListener((o, was, now) -> {
            show(foundRow, now == Method.SAME_WIFI);
            show(usbRow, now == Method.USB);
            show(ipRow, now == Method.IP);
            show(pairRow, now == Method.PAIRING);
            if (now == Method.PAIRING) {
                pairingSearch.play();
            } else {
                pairingSearch.stop();
            }
            update();
        });

        for (Button b : List.of(disconnect, turnOff)) {
            b.getStyleClass().add("btn-outline");
        }
        // Always the phone's own address: the PC address in the pill is only information.
        connectFound.setOnAction(e -> {
            WifiCandidate c = phones.getValue();
            if (c.kind() == Kind.MDNS_PAIRING) {
                pairPhone(c.hostPort());
            } else {
                connectWifi(c.hostPort());
            }
        });
        disconnect.setOnAction(e -> {
            String serial = phones.getValue().id();
            runAdb("Disconnecting " + serial + "…", () -> adb.disconnectWifi(serial), msg -> forget(serial, msg));
        });
        turnOff.setOnAction(e -> turnOffWifiAccess(phones.getValue().id()));
        phones.valueProperty().addListener((o, was, now) -> update());

        pill.getStyleClass().add("wifi-status-pill");
        pillAddress.setMinWidth(Region.USE_PREF_SIZE);
        pillProfile.setMinWidth(Region.USE_PREF_SIZE);
        HBox.setHgrow(pill, Priority.ALWAYS);
        Tooltip.install(pill, pillTip);
        show(pill, network.supported());
        scanIcon.getStyleClass().add("btn-icon");
        scanIcon.setTooltip(new Tooltip("Scan this Wi-Fi again"));
        scanIcon.setAccessibleText("Scan this Wi-Fi again");
        scanIcon.setOnAction(e -> scan());

        autoReconnect.setSelected(config.wifiAutoReconnect());
        autoReconnect.setWrapText(true);
        autoReconnect.setOnAction(e -> {
            config.wifiAutoReconnect(autoReconnect.isSelected());
            saveConfig();
        });
        status.setWrapText(true);

        networkWarning.setWrapText(true);
        networkWarning.getStyleClass().addAll(Styles.WARNING, Styles.TEXT_SMALL);

        Label connectTitle = new Label("Connect a phone");
        Label connectedTitle = new Label("Connected over Wi-Fi");
        connectTitle.getStyleClass().add("section-title");
        connectedTitle.getStyleClass().add("section-title");

        ListChangeListener<Device> onDevices = c -> showDevices();
        devices.addListener(onDevices);
        pairingSearch.setCycleCount(Animation.INDEFINITE);
        dialog.setOnHidden(e -> {
            pairingSearch.stop();
            devices.removeListener(onDevices);
        });

        Dialogs.frame(dialog, owner, "Connect over Wi-Fi", "The phone and this PC must be on the same Wi-Fi network.");
        dialog.getDialogPane().setContent(new VBox(10,
                connectTitle, methodRow, foundRow, pairRow, ipRow, usbRow, methodHint,
                connectedTitle, row(pill, scanIcon), phones, new HBox(8, connectFound, disconnect, turnOff),
                phoneHint, networkWarning, autoReconnect, status));
        dialog.getDialogPane().setPrefWidth(640);
        Dialogs.buttons(dialog, ButtonType.CLOSE);
        method.setValue(Method.SAME_WIFI);
        showDevices();
        dialog.show();
        scan();
    }

    /** Reads the network and looks for phones again; the list then follows {@link #devices} until the next scan. */
    private void scan() {
        if (scanning) {
            return;
        }
        scanning = true;
        update();
        Thread.ofVirtual().start(() -> {
            WifiNetworkInfo nowInfo = network.inspect();
            List<AdbService.MdnsService> nowMdns = adb.discoverMdnsServices();
            Platform.runLater(() -> {
                scanning = false;
                info = nowInfo;
                mdns = nowMdns;
                showDevices();
            });
        });
    }

    private void findPairing() {
        if (busy || searching) {
            return;
        }
        searching = true;
        Thread.ofVirtual().start(() -> {
            List<AdbService.MdnsService> now = adb.discoverMdnsServices();
            Platform.runLater(() -> {
                searching = false;
                if (!now.equals(mdns)) {
                    mdns = now;
                    showDevices();
                }
                fillPairAddress();
            });
        });
    }

    private void fillPairAddress() {
        String typed = pairAddress.getText();
        if (!typed.isEmpty() && !typed.equals(filledAddress)) {
            return;
        }
        List<AdbService.MdnsService> pairing = mdns.stream().filter(AdbService.MdnsService::isPairing).toList();
        pairing.stream().filter(s -> s.sameHost(pairWith)).findFirst()
                .or(() -> pairWith.isEmpty() ? pairing.stream().findFirst() : Optional.empty())
                .filter(s -> !s.hostPort().equals(typed))
                .ifPresent(s -> {
                    filledAddress = s.hostPort();
                    pairAddress.setText(filledAddress);
                    pairCode.requestFocus();
                });
    }

    /** Opens the pairing form for one phone; its address fills in once the phone shows a code. */
    private void pairPhone(String hostPort) {
        pairWith = hostPort;
        pairAddress.clear();
        method.setValue(Method.PAIRING);
        pairCode.requestFocus();
        fillPairAddress();
    }

    private void showDevices() {
        refill(usbDevices, devices.stream().filter(d -> !d.wifi() && d.state() == DeviceState.DEVICE).toList(),
                Device::serial);
        WifiNetworkInfo net = info == null ? WifiNetworkInfo.DISCONNECTED : info;
        WifiCandidate before = phones.getValue();
        List<WifiCandidate> items = WifiCandidate.merge(devices.stream().filter(Device::wifi).toList(), mdns,
                config.wifiAddresses(), net, net.detectedPort().isPresent());
        // A phone picked from the scan has a new id once adb lists it, but the same address.
        boolean sameId = before != null && items.stream().anyMatch(c -> c.id().equals(before.id()));
        refill(phones, items, sameId ? WifiCandidate::id : WifiCandidate::hostPort);
        update();
    }

    /** Replaces the items; the same phone stays selected while it is listed. */
    private static <T> void refill(ComboBox<T> box, List<T> items, Function<T, String> key) {
        T before = box.getValue();
        box.getItems().setAll(items);
        box.setValue(items.stream().filter(i -> before != null && key.apply(i).equals(key.apply(before))).findFirst()
                .orElse(items.isEmpty() ? null : items.get(0)));
    }

    private void connectWifi(String hostPort) {
        runAdb("Connecting to " + hostPort + "…", () -> connectTo(hostPort, () -> adb.connectWifi(hostPort)),
                this::connected);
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
        runAdb("Pairing with " + hp + "…", () -> {
            adb.pair(hp, code);
            Platform.runLater(() -> { // the code and port are single-use, even if connecting fails
                pairCode.clear();
                pairAddress.clear();
                pairWith = "";
                method.setValue(Method.SAME_WIFI);
                scan();
            });
            return "Paired and connected as " + adb.connectPaired(hp) + ".";
        }, this::done);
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
        scan(); // what is ready to connect changed too
    }

    /** Runs {@code work} off the FX thread with the buttons disabled, then reports on the FX thread. */
    private <T> void runAdb(String busyText, Supplier<T> work, Consumer<T> onOk) {
        setBusy(true);
        status.getStyleClass().removeAll(Styles.SUCCESS, Styles.DANGER);
        status.setText(busyText);
        fitWindow();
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
                    if (ex instanceof AdbService.NotPairedException notPaired) {
                        pairPhone(notPaired.hostPort());
                        fail("This phone doesn't know this PC yet. Pair it once with the steps above.");
                    } else {
                        fail(ex.getMessage());
                    }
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
        for (Control c : List.of(method, usbDevices, address, connect, pairAddress, pairCode, pair, phones,
                autoReconnect)) {
            c.setDisable(busy);
        }
        scanAgain.setDisable(busy || scanning);
        scanIcon.setDisable(busy || scanning);
        setUp.setDisable(busy || usbDevices.getValue() == null);
        boolean ready = phones.getItems().stream().anyMatch(c -> c.kind() != Kind.CONNECTED);
        // No count: one phone can be listed several times (ready, pairing, hotspot).
        found.setText(scanning ? "Looking for phones…" : ready ? "Phones found. Choose one below."
                : "No other phones found.");
        methodHint.setText(method.getValue() == null ? "" : switch (method.getValue()) {
            case SAME_WIFI -> "Android 11+: turn on Wireless debugging in Developer options. The first time, also open "
                    + "Pair device with pairing code there, then scan again.";
            case USB -> usbDevices.getValue() == null
                    ? "No USB phone found. Plug it in and allow USB debugging on the phone."
                    : "Turns on Wi-Fi access on the phone and connects to it. Needed again after the phone restarts.";
            case IP -> "For a phone you already set up by USB cable, or the IP address and port shown on its "
                    + "Wireless debugging screen.";
            case PAIRING -> "On the phone: Developer options → Wireless debugging → Pair device with pairing code. "
                    + "Keep it open: the address fills in by itself, or type it. Then type the 6-digit code.";
        });

        show(methodHint, method.getValue() != Method.SAME_WIFI || !ready);

        WifiCandidate selected = phones.getValue();
        Device d = selected == null ? null : selected.device().orElse(null);
        // Port 5555 is what USB setup opens; any other port is the phone's own Wireless debugging.
        boolean setUpByUsb = d != null && d.serial().endsWith(":" + AdbService.DEFAULT_PORT);
        boolean pairing = selected != null && selected.kind() == Kind.MDNS_PAIRING;
        connectFound.setText(pairing ? "Pair…" : "Connect");
        ((FontIcon) connectFound.getGraphic()).setIconLiteral(pairing ? "fth-key" : "fth-link");
        show(connectFound, d == null);
        show(disconnect, d != null);
        show(turnOff, d != null);
        connectFound.setDisable(busy || selected == null || d != null);
        disconnect.setDisable(busy || d == null);
        turnOff.setDisable(busy || !setUpByUsb || d.state() != DeviceState.DEVICE);
        if (d == null) {
            phoneHint.setText(selected == null ? "No phone is connected over Wi-Fi." : switch (selected.kind()) {
                case MDNS_PAIRING -> "This phone is showing a pairing code. Press Pair and type it.";
                case MDNS_CONNECT -> "This phone has Wireless debugging on. The first time, it needs a pairing code; "
                        + "it doesn't ask \"Allow debugging?\" like USB does.";
                case HOTSPOT_GATEWAY -> "The device sharing this network accepts connections on port 5555, like a "
                        + "phone set up by USB cable. Connect only if it's your phone.";
                default -> "You connected to this address before. It may not be switched on now.";
            });
        } else if (!setUpByUsb) {
            phoneHint.setText("This phone uses Wireless debugging and can reconnect by itself. To turn off its "
                    + "Wi-Fi access, switch off Wireless debugging on the phone.");
        } else if (d.state() != DeviceState.DEVICE) {
            phoneHint.setText("This phone isn't responding (" + d.state().label() + "), so its Wi-Fi access "
                    + "can't be turned off from here.");
        } else {
            phoneHint.setText("Disconnect keeps Wi-Fi access on, so you can connect again by IP address. Turning "
                    + "it off means you need the USB cable to set it up again.");
        }
        show(phoneHint, method.getValue() != Method.PAIRING || d != null); // the form has its own steps
        updateNetwork(selected);
        fitWindow();
    }

    private void updateNetwork(WifiCandidate selected) {
        boolean on = info != null && info.connected();
        pillIcon.setIconLiteral(on || info == null ? "fth-wifi" : "fth-wifi-off");
        pillName.setText(info == null ? "Checking Wi-Fi…"
                : on ? info.ssid().or(info::interfaceName).orElse("Wi-Fi") : "Not connected to Wi-Fi");
        OptionalInt port = selected == null ? OptionalInt.empty() : selected.port();
        if (port.isEmpty() && on) {
            port = info.detectedPort();
        }
        if (port.isEmpty()) {
            port = phones.getItems().stream().filter(c -> c.kind() != Kind.SAVED_SAME_SUBNET)
                    .flatMapToInt(c -> c.port().stream()).findFirst();
        }
        String ip = on ? info.ipAddress().orElse("") : "";
        pillAddress.setText("·  " + ip + (port.isPresent() ? " : " + port.getAsInt() : "") + "  ·");
        show(pillAddress, !ip.isEmpty());

        NetworkProfile profile = on ? info.profile() : NetworkProfile.UNKNOWN;
        pillProfile.getStyleClass().removeIf(c -> c.startsWith("wifi-profile-"));
        String name = switch (profile) {
            case PRIVATE -> "Private";
            case PUBLIC -> "Public";
            case DOMAIN -> "Domain";
            case UNKNOWN -> "Unknown";
        };
        pillProfile.setText(name);
        pillProfile.setGraphic(switch (profile) {
            case PRIVATE -> new FontIcon("fth-lock");
            case PUBLIC -> new FontIcon("fth-globe");
            case DOMAIN -> new FontIcon("fth-shield");
            case UNKNOWN -> null;
        });
        pillProfile.getStyleClass().add("wifi-profile-" + name.toLowerCase(Locale.ROOT));
        show(pillProfile, on);

        pillTip.setText(!on ? pillName.getText() : "Wi-Fi: " + pillName.getText()
                + "\nPC IP: " + info.ipAddress().orElse("unknown")
                + "\nGateway: " + info.defaultGateway().map(g -> g + " (Hotspot ADB:" + AdbService.DEFAULT_PORT
                + (info.detectedPort().isPresent() ? " open)" : " closed)")).orElse("none")
                + "\nNetwork profile: " + name);
        pill.setAccessibleText(pillTip.getText());

        show(networkWarning, profile != NetworkProfile.PRIVATE);
        networkWarning.setText(profile == NetworkProfile.PUBLIC
                ? "Windows marks this network as Public, the default for hotspots too until you change it in Windows "
                + "Settings. On shared Wi-Fi, prefer a pairing code or turn off Wi-Fi access when done."
                : "On shared or public Wi-Fi, anyone on the network can try to connect to a phone set up by USB "
                + "cable. Prefer a pairing code there, or turn off Wi-Fi access when you're done.");
    }

    /** The content height changes with the method and the messages; sizeToScene never shrinks the window. */
    private void fitWindow() {
        show(status, !status.getText().isEmpty());
        if (dialog.isShowing()) {
            DialogPane pane = dialog.getDialogPane();
            pane.applyCss();
            pane.setPrefHeight(Region.USE_COMPUTED_SIZE);
            pane.setPrefHeight(pane.prefHeight(pane.getPrefWidth()));
            dialog.setWidth(pane.getPrefWidth());
            dialog.setHeight(pane.getPrefHeight()); // no title bar, so the window is exactly the pane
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

    private static <T> ComboBox<T> phoneBox(String accessibleText, Function<T, String> label) {
        ComboBox<T> box = new ComboBox<>();
        box.setAccessibleText(accessibleText);
        box.setPromptText("No phone");
        box.setMaxWidth(Double.MAX_VALUE);
        HBox.setHgrow(box, Priority.ALWAYS);
        box.setConverter(new StringConverter<>() {
            @Override public String toString(T phone) {
                return phone == null ? "" : label.apply(phone);
            }
            @Override public T fromString(String s) { return null; }
        });
        box.setButtonCell(new ListCell<>() { // promptText disappears once a phone has been shown and removed
            @Override protected void updateItem(T phone, boolean empty) {
                super.updateItem(phone, empty);
                setText(phone == null ? "No phone" : label.apply(phone));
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
