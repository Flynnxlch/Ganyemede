package com.flynnxchh.scrcpygui.ui;

import static com.flynnxchh.scrcpygui.util.FakeProcessRunner.ok;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.adb.AdbService;
import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.adb.WifiCandidate;
import com.flynnxchh.scrcpygui.adb.WifiCandidate.Kind;
import com.flynnxchh.scrcpygui.settings.AppConfig;
import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.NetworkInfoService;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The real dialog with fake netsh, PowerShell, adb and TCP probe; no phone, no network. */
class WifiDialogTest {

    private static final Device USB = phone("SERIAL_A");
    private static final Device SET_UP = phone("10.203.18.30:5555");
    private static final Device TLS = phone("10.203.18.31:41999");

    @TempDir Path dir;
    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final ObservableList<Device> devices = FXCollections.observableArrayList();
    private AppConfig config;
    private WifiDialog dialog;
    private volatile boolean gatewayOpen;

    private static Device phone(String serial) {
        return Device.listed(serial, DeviceState.DEVICE, Optional.of("Pixel_7"), Optional.empty(), Optional.empty());
    }

    private static String sample(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/samples", name));
    }

    @BeforeAll
    static void startToolkit() {
        try {
            Platform.startup(() -> { });
        } catch (IllegalStateException alreadyRunning) {
            // another test class started it
        }
        Platform.setImplicitExit(false);
    }

    private static <T> T fx(Callable<T> body) throws Exception {
        CompletableFuture<T> done = new CompletableFuture<>();
        Platform.runLater(() -> {
            try {
                done.complete(body.call());
            } catch (Throwable t) {
                done.completeExceptionally(t);
            }
        });
        return done.get(10, TimeUnit.SECONDS);
    }

    private static void await(String what, Callable<Boolean> condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!fx(condition)) {
            assertTrue(System.nanoTime() < end, "timed out waiting for: " + what);
            Thread.sleep(20);
        }
    }

    /** On the hotspot sample network, marked Public, with no phone announced. */
    @BeforeEach
    void network() throws IOException {
        config = new AppConfig(dir);
        fake.whenArgs(List.of("wlan", "show", "interfaces"), ok(sample("netsh-wlan-connected.txt")))
                .when(a -> a.contains("config"), ok(sample("netsh-ip-config.txt")))
                .on("powershell.exe", ok("Public\r\n"))
                .whenArgs(List.of("mdns", "services"), ok(sample("adb-mdns-services-empty.txt")));
    }

    private void announced() throws IOException {
        fake.whenArgs(List.of("mdns", "services"), ok(sample("adb-mdns-services.txt")));
    }

    private Os os = Os.WINDOWS;

    /** Opens the dialog and waits for its first scan. */
    private void open() throws Exception {
        fx(() -> {
            NetworkInfoService net = new NetworkInfoService(os, fake, (host, port, timeout) -> gatewayOpen);
            dialog = new WifiDialog(new AdbService(fake, dir.resolve("adb.exe"), dir), net, config, new LogPanel(),
                    () -> { });
            dialog.show(null, devices);
            return null;
        });
        scanned();
    }

    private void scanned() throws Exception {
        await("scan", () -> !dialog.scanAgain.isDisabled());
    }

    @AfterEach
    void close() throws Exception {
        fx(() -> {
            dialog.dialog.close();
            return null;
        });
    }

    @Test
    void linux_hidesTheNetworkPill_insteadOfClaimingNoWifi() throws Exception {
        os = Os.LINUX;
        open();
        assertFalse(dialog.pill.isVisible());
        assertTrue(fake.calls.stream().noneMatch(c -> c.command().get(0).contains("netsh")));
    }

    private void select(Kind kind) {
        dialog.phones.setValue(dialog.phones.getItems().stream().filter(c -> c.kind() == kind).findFirst()
                .orElseThrow());
    }

    private List<String> adbCalls(String command) {
        synchronized (fake) {
            return fake.calls.stream().map(FakeProcessRunner.Call::command).filter(c -> c.contains(command))
                    .map(c -> String.join(" ", c.subList(1, c.size()))).toList();
        }
    }

    @Test
    void opensOnSameWifi_evenWithAUsbPhone() throws Exception {
        devices.add(USB);
        open();
        fx(() -> {
            assertEquals(WifiDialog.Method.SAME_WIFI, dialog.method.getValue());
            assertEquals(WifiDialog.Method.SAME_WIFI, dialog.method.getItems().get(0));
            assertTrue(dialog.found.isVisible());
            assertEquals("No other phones found.", dialog.found.getText());
            assertTrue(dialog.connectFound.isDisabled());
            return null;
        });
    }

    @Test
    void pill_publicHotspot_showsPortAndWarning() throws Exception {
        gatewayOpen = true;
        open();
        fx(() -> {
            assertEquals("E027392", dialog.pillName.getText());
            assertEquals("·  10.203.18.48 : 5555  ·", dialog.pillAddress.getText());
            assertEquals("Public", dialog.pillProfile.getText());
            assertTrue(dialog.pillProfile.getStyleClass().contains("wifi-profile-public"));
            assertTrue(dialog.networkWarning.isVisible());
            assertTrue(dialog.networkWarning.getText().contains("Public"));
            assertEquals("""
                    Wi-Fi: E027392
                    PC IP: 10.203.18.48
                    Gateway: 10.203.18.11 (Hotspot ADB:5555 open)
                    Network profile: Public""", dialog.pillTip.getText());
            return null;
        });
    }

    @Test
    void pill_privateNetwork_noPortNoWarning() throws Exception {
        fake.on("powershell.exe", ok("Private\r\n"));
        open();
        fx(() -> {
            assertEquals("·  10.203.18.48  ·", dialog.pillAddress.getText());
            assertEquals("Private", dialog.pillProfile.getText());
            assertTrue(dialog.pillProfile.getStyleClass().contains("wifi-profile-private"));
            assertFalse(dialog.pillProfile.getStyleClass().contains("wifi-profile-public"));
            assertFalse(dialog.networkWarning.isVisible());
            assertTrue(dialog.pillTip.getText().contains("5555 closed"));
            return null;
        });
    }

    @Test
    void pill_followsTheSelectedPhonesPort() throws Exception {
        announced();
        gatewayOpen = true;
        open();
        fx(() -> {
            select(Kind.MDNS_CONNECT);
            assertEquals("·  10.203.18.48 : 41235  ·", dialog.pillAddress.getText());
            select(Kind.HOTSPOT_GATEWAY);
            assertEquals("·  10.203.18.48 : 5555  ·", dialog.pillAddress.getText());
            return null;
        });
    }

    @Test
    void pill_notOnWifi() throws Exception {
        fake.whenArgs(List.of("wlan", "show", "interfaces"), ok(sample("netsh-wlan-disconnected.txt")));
        open();
        fx(() -> {
            assertEquals("Not connected to Wi-Fi", dialog.pillName.getText());
            assertEquals("Not connected to Wi-Fi", dialog.pillTip.getText());
            assertFalse(dialog.pillAddress.isVisible());
            assertFalse(dialog.pillProfile.isVisible());
            return null;
        });
    }

    @Test
    void hotspotPhone_connectsToTheGateway_neverToThePc() throws Exception {
        announced();
        gatewayOpen = true;
        devices.add(SET_UP);
        config.rememberWifiAddress("10.203.18.40:5555", "");
        config.rememberWifiAddress("192.168.1.25:5555", "");
        fake.whenArgs(List.of("connect", "10.203.18.11:5555"), ok("connected to 10.203.18.11:5555\r\n"));
        open();
        fx(() -> {
            assertEquals(List.of(Kind.CONNECTED, Kind.MDNS_CONNECT, Kind.MDNS_CONNECT, Kind.MDNS_PAIRING,
                    Kind.HOTSPOT_GATEWAY, Kind.SAVED_SAME_SUBNET),
                    dialog.phones.getItems().stream().map(WifiCandidate::kind).toList());
            assertEquals("Phones found. Choose one below.", dialog.found.getText());
            select(Kind.HOTSPOT_GATEWAY);
            assertTrue(dialog.connectFound.isVisible());
            assertFalse(dialog.connectFound.isDisabled());
            dialog.connectFound.fire();
            return null;
        });
        await("remembered", () -> config.wifiAddresses().contains("10.203.18.11:5555"));
        assertEquals(List.of("connect 10.203.18.11:5555"), adbCalls("connect"));
        assertTrue(new AppConfig(dir).load().wifiAddresses().contains("10.203.18.11:5555"), "saved to disk");
        scanned(); // connecting scans again
    }

    @Test
    void announcedPhone_connectsToItsOwnPort_andStaysSelected() throws Exception {
        announced();
        fake.whenArgs(List.of("connect", "10.203.18.11:41235"), ok("connected to 10.203.18.11:41235\r\n"));
        open();
        fx(() -> {
            select(Kind.MDNS_CONNECT);
            dialog.connectFound.fire();
            return null;
        });
        await("remembered", () -> config.wifiAddresses().contains("10.203.18.11:41235"));
        assertEquals(List.of("connect 10.203.18.11:41235"), adbCalls("connect"));
        scanned();
        fx(() -> {
            devices.setAll(SET_UP, phone("10.203.18.11:41235"));
            assertEquals(Kind.CONNECTED, dialog.phones.getValue().kind());
            assertEquals("10.203.18.11:41235", dialog.phones.getValue().id());
            return null;
        });
    }

    @Test
    void failedConnect_isNotRemembered_andCanBeRetried() throws Exception {
        announced();
        fake.when(a -> a.get(0).equals("connect"), new ProcessResult(0, "cannot connect: refused (10061)", "", false));
        open();
        fx(() -> {
            select(Kind.MDNS_CONNECT);
            dialog.connectFound.fire();
            assertTrue(dialog.connectFound.isDisabled(), "busy");
            return null;
        });
        await("failed", () -> !dialog.connectFound.isDisabled());
        assertTrue(config.wifiAddresses().isEmpty());
    }

    @Test
    void pairingPhone_fillsThePairingForm() throws Exception {
        announced();
        open();
        fx(() -> {
            select(Kind.MDNS_PAIRING);
            assertEquals("Pair…", dialog.connectFound.getText());
            dialog.connectFound.fire();
            assertEquals(WifiDialog.Method.PAIRING, dialog.method.getValue());
            assertEquals("10.203.18.11:37099", dialog.pairAddress.getText());
            assertTrue(dialog.pairAddress.getParent().isVisible());
            assertTrue(dialog.pairCode.isFocused() || dialog.pairCode.getScene().getFocusOwner() == dialog.pairCode);
            select(Kind.MDNS_CONNECT);
            assertEquals("Connect", dialog.connectFound.getText());
            return null;
        });
        assertEquals(List.of(), adbCalls("connect"), "the pairing port isn't for connecting");
    }

    @Test
    void connectedPhone_turnOffOnlyForPort5555() throws Exception {
        devices.addAll(SET_UP, TLS);
        open();
        fx(() -> {
            assertEquals(SET_UP.serial(), dialog.phones.getValue().id());
            assertFalse(dialog.connectFound.isVisible());
            assertFalse(dialog.disconnect.isDisabled());
            assertFalse(dialog.turnOff.isDisabled());
            dialog.phones.setValue(dialog.phones.getItems().get(1));
            assertFalse(dialog.disconnect.isDisabled());
            assertTrue(dialog.turnOff.isDisabled());
            return null;
        });
    }

    @Test
    void disconnect_usesTheSerial_andForgetsIt() throws Exception {
        devices.add(SET_UP);
        config.rememberWifiAddress(SET_UP.serial(), "");
        fake.whenArgs(List.of("disconnect", SET_UP.serial()), ok("disconnected " + SET_UP.serial()));
        open();
        fx(() -> {
            dialog.disconnect.fire();
            return null;
        });
        await("forgotten", () -> config.wifiAddresses().isEmpty());
        assertEquals(List.of("disconnect " + SET_UP.serial()), adbCalls("disconnect"));
        scanned();
    }

    @Test
    void liveDeviceList_keepsTheSelectedPhone() throws Exception {
        devices.addAll(SET_UP, TLS);
        open();
        fx(() -> {
            dialog.phones.setValue(dialog.phones.getItems().get(1));
            devices.setAll(phone("10.203.18.32:5555"), SET_UP, TLS);
            assertEquals(3, dialog.phones.getItems().size());
            assertEquals(TLS.serial(), dialog.phones.getValue().id());
            devices.setAll(SET_UP);
            assertEquals(SET_UP.serial(), dialog.phones.getValue().id());
            devices.clear();
            assertEquals(null, dialog.phones.getValue());
            return null;
        });
    }

    @Test
    void window_shrinksWithItsContent() throws Exception {
        open();
        double tall = fx(() -> dialog.dialog.getHeight());
        fake.on("powershell.exe", ok("Private\r\n"));
        fx(() -> {
            dialog.scanAgain.fire();
            return null;
        });
        await("shorter without the warning", () -> dialog.dialog.getHeight() < tall);
        assertEquals(640, fx(() -> dialog.dialog.getWidth()), 1);
    }

    @Test
    void unpairedPhone_leadsToPairing_thenConnects() throws Exception {
        String ready = "adb-R58N-x7\t_adb-tls-connect._tcp\t10.203.18.11:41235\n";
        fake.whenArgs(List.of("mdns", "services"), ok(ready))
                .whenArgs(List.of("connect", "10.203.18.11:41235"), ok(sample("adb-connect-not-paired.txt")))
                .whenArgs(List.of("pair", "10.203.18.11:37099", "123456"), ok("Successfully paired to 10.203.18.11:37099"))
                .whenArgs(List.of("devices", "-l"), ok("adb-R58N-x7._adb-tls-connect._tcp device\n"));
        open();
        fx(() -> {
            dialog.connectFound.fire();
            return null;
        });
        await("pairing form", () -> dialog.method.getValue() == WifiDialog.Method.PAIRING);
        fx(() -> {
            assertEquals("", dialog.pairAddress.getText(), "the connect port is not the pairing port");
            assertTrue(dialog.status.getText().contains("Pair it once"));
            return null;
        });

        // the phone now shows its code; another phone does too
        fake.whenArgs(List.of("mdns", "services"), ok("adb-OTHER\t_adb-tls-pairing._tcp\t10.203.18.99:40000\n" + ready
                + "adb-R58N-x7\t_adb-tls-pairing._tcp\t10.203.18.11:37099\n"));
        await("address filled", () -> dialog.pairAddress.getText().equals("10.203.18.11:37099"));
        fx(() -> {
            dialog.pairCode.setText("123456");
            dialog.pair.fire();
            return null;
        });
        await("connected", () -> dialog.status.getText().startsWith("Paired and connected"));
        assertEquals(List.of("pair 10.203.18.11:37099 123456"), adbCalls("pair"));
        scanned();
    }

    @Test
    void typedPairingAddress_isNotOverwritten() throws Exception {
        open();
        fx(() -> {
            dialog.method.setValue(WifiDialog.Method.PAIRING);
            dialog.pairAddress.setText("10.203.18.50:1234");
            return null;
        });
        announced();
        await("phone found", () -> !dialog.phones.getItems().isEmpty());
        assertEquals("10.203.18.50:1234", fx(() -> dialog.pairAddress.getText()));
    }
}
