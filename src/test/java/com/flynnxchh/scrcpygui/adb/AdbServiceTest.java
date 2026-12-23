package com.flynnxchh.scrcpygui.adb;

import static com.flynnxchh.scrcpygui.util.FakeProcessRunner.ok;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.BinaryProcessResult;
import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class AdbServiceTest {

    static final Path DIR = Path.of("C:/project fork/Drop/scrcpy-win64-v5.0.1");
    static final Path ADB = DIR.resolve("adb.exe");
    static final String GETPROP = "getprop ro.product.manufacturer; getprop ro.product.model; "
            + "getprop ro.build.version.release; getprop ro.build.version.sdk";

    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final AdbService adb = new AdbService(fake, ADB, DIR);

    private static final Device USB = Device.listed("R58N12ABCDE", DeviceState.DEVICE, Optional.of("SM_A525F"),
            Optional.empty(), Optional.empty());

    @Test
    void listDevices_runsBundledAdbByAbsolutePathInScrcpyDir() throws Exception {
        fake.whenArgs(List.of("devices", "-l"), ok(AdbParserTest.sample("adb-devices-mixed.txt")));

        assertEquals(6, adb.listDevices().size());
        assertEquals(List.of(new FakeProcessRunner.Call(List.of(ADB.toString(), "devices", "-l"), DIR)), fake.calls);
    }

    @Test
    void fetchDetails_oneShellCall() {
        fake.whenArgs(List.of("-s", "R58N12ABCDE", "shell", GETPROP), ok("samsung\r\nGalaxy A52\r\n14\r\n34\r\n"));

        Device d = adb.fetchDetails(USB);

        assertEquals(Optional.of("samsung"), d.manufacturer());
        assertEquals("Galaxy A52", d.displayName());
        assertEquals(Optional.of("14"), d.androidRelease());
        assertEquals(OptionalInt.of(34), d.sdkInt());
    }

    @Test
    void fetchDetails_nonNumericSdkAndBlankModel() {
        fake.whenArgs(List.of("-s", "R58N12ABCDE", "shell", GETPROP), ok("Xiaomi\n\nUpsideDownCake\nS\n"));

        Device d = adb.fetchDetails(USB);

        assertEquals(OptionalInt.empty(), d.sdkInt());
        assertEquals(Optional.of("SM_A525F"), d.model(), "keeps the devices -l model");
        assertTrue(d.isXiaomiFamily(), "manufacturer Xiaomi");
    }

    @Test
    void fetchDetails_skipsUnauthorized() {
        Device u = Device.listed("X", DeviceState.UNAUTHORIZED, Optional.empty(), Optional.empty(), Optional.empty());

        assertSame(u, adb.fetchDetails(u));
        assertTrue(fake.calls.isEmpty());
    }

    @Test
    void wifiCommands_exactArguments() {
        fake.whenArgs(List.of("-s", "R58N12ABCDE", "tcpip", "5555"), ok("restarting in TCP mode port: 5555\n"))
                .whenArgs(List.of("-s", "R58N12ABCDE", "shell", "ip route"), ok("192.168.1.0/24 dev wlan0 proto kernel scope link src 192.168.1.25\n"))
                .whenArgs(List.of("disconnect", "192.168.1.25:5555"), ok("disconnected 192.168.1.25:5555\n"));

        assertEquals("restarting in TCP mode port: 5555", adb.enableTcpIp("R58N12ABCDE", 5555));
        assertEquals(Optional.of("192.168.1.25"), adb.detectWifiIp("R58N12ABCDE"));
        assertEquals("disconnected 192.168.1.25:5555", adb.disconnectWifi("192.168.1.25:5555"));
    }

    @Test
    void connect_successAndAlreadyConnected() {
        fake.whenArgs(List.of("connect", "192.168.1.25:5555"), ok("connected to 192.168.1.25:5555\n"));
        assertEquals("connected to 192.168.1.25:5555", adb.connectWifi("192.168.1.25:5555"));

        fake.whenArgs(List.of("connect", "192.168.1.25:5555"), ok("already connected to 192.168.1.25:5555\n"));
        assertEquals("already connected to 192.168.1.25:5555", adb.connectWifi("192.168.1.25:5555"));
    }

    @Test
    void connect_failureWithExitCodeZero() {
        for (String out : List.of(
                "failed to connect to '192.168.1.99:5555': Connection refused\n",
                "cannot connect to 192.168.1.99:5555: No connection could be made because the target machine actively refused it. (10061)\n",
                "unable to connect to 192.168.1.99:5555\n")) {
            fake.whenArgs(List.of("connect", "192.168.1.99:5555"), ok(out));

            AdbException e = assertThrows(AdbException.class, () -> adb.connectWifi("192.168.1.99:5555"), out);
            assertTrue(e.getMessage().startsWith("Could not connect to 192.168.1.99:5555"), e::getMessage);
        }
    }

    @Test
    void connect_realWindowsErrors_explainTheNetwork() throws Exception {
        for (var c : List.of(List.of("adb-connect-timeout.txt", "block devices from reaching each other"),
                List.of("adb-connect-refused.txt", "isn't listening on that port"),
                List.of("adb-connect-unreachable.txt", "check both are on the same network"),
                List.of("adb-connect-unauthorized.txt", "accept \"Allow USB debugging\""))) {
            fake.whenArgs(List.of("connect", "192.168.1.99:5555"), ok(AdbParserTest.sample(c.get(0))));

            String msg = assertThrows(AdbException.class, () -> adb.connectWifi("192.168.1.99:5555")).getMessage();
            assertTrue(msg.contains(c.get(1)), msg);
        }
        assertTrue(AdbService.networkHint("failed to connect to 192.168.1.99:5555: No route to host") // Linux
                .contains("can't reach that address"));
        assertEquals("", AdbService.networkHint("unable to connect to 192.168.1.99:5555"));
    }

    @Test
    void connect_lateSignIn_succeeds() throws Exception {
        fake.whenArgs(List.of("connect", "192.168.1.99:5555"), ok(AdbParserTest.sample("adb-connect-unauthorized.txt")))
                .whenArgs(List.of("-s", "192.168.1.99:5555", "wait-for-device"), ok(""));

        assertEquals("connected to 192.168.1.99:5555", adb.connectWifi("192.168.1.99:5555"));
    }

    @Test
    void connectAfterRestart_retriesOnlyWhenRefused() throws Exception {
        fake.whenArgs(List.of("connect", "192.168.1.99:5555"), ok(AdbParserTest.sample("adb-connect-refused.txt")));
        assertThrows(AdbException.class, () -> adb.connectAfterRestart("192.168.1.99:5555"));
        assertEquals(3, fake.calls.size());

        fake.calls.clear();
        fake.whenArgs(List.of("connect", "192.168.1.99:5555"), ok(AdbParserTest.sample("adb-connect-timeout.txt")));
        assertThrows(AdbException.class, () -> adb.connectAfterRestart("192.168.1.99:5555"));
        assertEquals(1, fake.calls.size());
    }

    @Test
    void connect_processTimeout_suggestsIsolation() {
        fake.whenArgs(List.of("connect", "192.168.1.99:5555"), new ProcessResult(-1, "", "", true));

        String msg = assertThrows(AdbException.class, () -> adb.connectWifi("192.168.1.99:5555")).getMessage();
        assertTrue(msg.contains("timed out") && msg.contains("block devices from reaching each other"), msg);
    }

    @Test
    void disableTcpIp_runsAdbUsb() {
        fake.whenArgs(List.of("-s", "192.168.1.25:5555", "usb"), ok("restarting in USB mode\n"));

        assertEquals("restarting in USB mode", adb.disableTcpIp("192.168.1.25:5555"));
    }

    @Test
    void reconnectIfSame_keepsTheSamePhone() {
        stubReconnect(ok("R58N12ABCDE\n"));

        assertEquals("R58N12ABCDE", adb.reconnectIfSame("192.168.1.25:5555", "R58N12ABCDE"));
        assertTrue(fake.calls.stream().noneMatch(c -> c.command().contains("disconnect")));
    }

    @Test
    void reconnectIfSame_unknownSerial_learnsIt() {
        stubReconnect(ok("R58N12ABCDE\n"));

        assertEquals("R58N12ABCDE", adb.reconnectIfSame("192.168.1.25:5555", ""));
    }

    @Test
    void reconnectIfSame_otherOrUnauthorizedPhone_disconnects() {
        for (ProcessResult serial : List.of(ok("STRANGER01\n"),
                new ProcessResult(1, "", "error: device unauthorized.\n", false))) {
            fake.calls.clear();
            stubReconnect(serial);

            String msg = assertThrows(AdbException.class,
                    () -> adb.reconnectIfSame("192.168.1.25:5555", "R58N12ABCDE")).getMessage();
            assertTrue(msg.contains("different or unauthorized phone"), msg);
            assertTrue(fake.calls.stream().anyMatch(c -> c.command().equals(
                    List.of(ADB.toString(), "disconnect", "192.168.1.25:5555"))), "disconnected");
        }
    }

    @Test
    void reconnectIfSame_failedAuthentication_removesTheEntry() throws Exception {
        fake.whenArgs(List.of("connect", "192.168.1.99:5555"),
                ok(AdbParserTest.sample("adb-connect-unauthorized.txt")));

        assertThrows(AdbException.class, () -> adb.reconnectIfSame("192.168.1.99:5555", "R58N12ABCDE"));
        assertEquals(List.of(ADB.toString(), "disconnect", "192.168.1.99:5555"), fake.calls.getLast().command());
    }

    private void stubReconnect(ProcessResult serial) {
        fake.whenArgs(List.of("connect", "192.168.1.25:5555"), ok("connected to 192.168.1.25:5555\n"))
                .whenArgs(List.of("-s", "192.168.1.25:5555", "shell", "getprop ro.serialno"), serial)
                .whenArgs(List.of("disconnect", "192.168.1.25:5555"), ok("disconnected 192.168.1.25:5555\n"));
    }

    @Test
    void pair_exactArgumentsAndSuccess() {
        fake.whenArgs(List.of("pair", "192.168.1.25:37099", "123456"),
                ok("Successfully paired to 192.168.1.25:37099 [guid=adb-R58N12ABCDE-AbCdEf]\n"));

        assertTrue(adb.pair("192.168.1.25:37099", "123456").startsWith("Successfully paired"));
    }

    @Test
    void pair_failureWithExitCodeZero_doesNotEchoCode() {
        fake.whenArgs(List.of("pair", "192.168.1.25:37099", "000000"), ok("Failed: Wrong password or connection was dropped.\n"));

        String msg = assertThrows(AdbException.class, () -> adb.pair("192.168.1.25:37099", "000000")).getMessage();
        assertTrue(msg.startsWith("Could not pair with 192.168.1.25:37099: Failed: Wrong password"), msg);
        assertTrue(!msg.contains("000000"), msg);
    }

    @Test
    void timeoutAndNonZeroExit() {
        fake.whenArgs(List.of("devices", "-l"), new ProcessResult(-1, "", "", true));
        assertTrue(assertThrows(AdbException.class, adb::listDevices).getMessage().contains("timed out after 6 s"));

        fake.whenArgs(List.of("disconnect", "1.2.3.4:5555"),
                new ProcessResult(1, "", "error: no such device '1.2.3.4:5555'\n", false));
        String msg = assertThrows(AdbException.class, () -> adb.disconnectWifi("1.2.3.4:5555")).getMessage();
        assertTrue(msg.contains("exit code 1") && msg.contains("no such device"), msg);
    }

    @Test
    void versionConflict_explainsFix() {
        fake.whenArgs(List.of("devices", "-l"), new ProcessResult(0, "List of devices attached\n",
                "adb server version (40) doesn't match this client (41); killing...\n", false));

        String msg = assertThrows(AdbException.class, adb::listDevices).getMessage();
        assertTrue(msg.contains("Close the adb tools") && msg.contains("doesn't match this client"), msg);
    }

    // ---- screenshots and key events (Phase 5) ----

    static final List<String> SCREENCAP = List.of("-s", "R58N12ABCDE", "exec-out", "screencap", "-p");
    static final byte[] PNG = {(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, (byte) 0xFF, 0x0A, 0x0D};
    static final LocalDateTime T = LocalDateTime.of(2026, 12, 9, 7, 5, 3);

    @TempDir Path tmp;

    private static BinaryProcessResult bin(int code, byte[] out, boolean timedOut) {
        return new BinaryProcessResult(code, out, "", timedOut);
    }

    @Test
    void captureScreenshot_execOut_writesBytesUntouched() throws IOException {
        fake.whenBinary(SCREENCAP::equals, bin(0, PNG, false));
        Path dir = tmp.resolve("new folder");

        Path file = adb.captureScreenshot(USB, dir, T);

        assertEquals(List.of(new FakeProcessRunner.Call(List.of(ADB.toString(), "-s", "R58N12ABCDE", "exec-out",
                "screencap", "-p"), DIR)), fake.calls);
        assertEquals(dir.resolve("SM_A525F_20261209_070503.png"), file);
        assertArrayEquals(PNG, Files.readAllBytes(file));
        try (var files = Files.list(dir)) {
            assertEquals(1, files.count(), "no temp file left");
        }
    }

    @Test
    void captureScreenshot_sameSecondTwice_keepsBoth() throws IOException {
        fake.whenBinary(SCREENCAP::equals, bin(0, PNG, false));

        Path first = adb.captureScreenshot(USB, tmp, T);
        Path second = adb.captureScreenshot(USB, tmp, T);

        assertEquals(tmp.resolve("SM_A525F_20261209_070503.png"), first);
        assertEquals(tmp.resolve("SM_A525F_20261209_070503_2.png"), second);
        assertArrayEquals(PNG, Files.readAllBytes(first));
        assertArrayEquals(PNG, Files.readAllBytes(second));
    }

    @Test
    void captureScreenshot_failures_throwAndLeaveNoFile() throws IOException {
        byte[] notPng = "error: closed\n".getBytes();
        List<BinaryProcessResult> bad = List.of(bin(0, notPng, false), bin(0, new byte[0], false),
                bin(1, PNG, false), bin(-1, PNG, true));
        for (BinaryProcessResult r : bad) {
            fake.whenBinary(SCREENCAP::equals, r);
            Path dir = tmp.resolve("shots");
            assertThrows(AdbException.class, () -> adb.captureScreenshot(USB, dir, T), r.toString());
            if (Files.exists(dir)) {
                try (var files = Files.list(dir)) {
                    assertEquals(0, files.count(), "nothing written for " + r);
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(AdbKeyEvent.class)
    void sendKeyEvent_runsInputKeyevent(AdbKeyEvent key) {
        List<String> args = List.of("-s", "R58N12ABCDE", "shell", "input", "keyevent", key.keycode());
        fake.whenArgs(args, ok(""));

        adb.sendKeyEvent("R58N12ABCDE", key);

        assertEquals(1, fake.calls.size());
        assertEquals(ADB.toString(), fake.calls.get(0).command().get(0));
        assertEquals(args, fake.calls.get(0).command().subList(1, 7));
    }

    @Test
    void keycodes_matchAndroidNames() {
        assertEquals(List.of("KEYCODE_BACK", "KEYCODE_HOME", "KEYCODE_APP_SWITCH", "KEYCODE_VOLUME_DOWN",
                "KEYCODE_VOLUME_UP", "KEYCODE_WAKEUP", "KEYCODE_POWER"),
                java.util.Arrays.stream(AdbKeyEvent.values()).map(AdbKeyEvent::keycode).toList());
    }

    @Test
    void sendKeyEvent_failure_throws() {
        fake.whenArgs(List.of("-s", "R58N12ABCDE", "shell", "input", "keyevent", "KEYCODE_HOME"),
                new ProcessResult(1, "", "error: device offline", false));

        AdbException e = assertThrows(AdbException.class, () -> adb.sendKeyEvent("R58N12ABCDE", AdbKeyEvent.HOME));
        assertTrue(e.getMessage().contains("device offline"), e.getMessage());
    }

    @Test
    void mdnsServices_usesTheBundledAdb() throws IOException {
        fake.whenArgs(List.of("mdns", "services"), ok(AdbParserTest.sample("adb-mdns-services.txt")));

        assertEquals(3, adb.discoverMdnsServices().size());
        assertEquals(List.of(new FakeProcessRunner.Call(List.of(ADB.toString(), "mdns", "services"), DIR)), fake.calls);
    }

    @Test
    void mdnsServices_parsesEveryTypeWithAnyLineEnding() throws IOException {
        for (String eol : List.of("\n", "\r\n")) {
            String out = AdbParserTest.sample("adb-mdns-services.txt").replaceAll("\\R", eol);
            List<AdbService.MdnsService> found = AdbService.parseMdnsServices(out);
            assertEquals(List.of(
                    new AdbService.MdnsService("adb-R58N12ABCDE-x7Yz1Q", "_adb-tls-connect._tcp", "10.203.18.11:41235"),
                    new AdbService.MdnsService("adb-R58N12ABCDE-x7Yz1Q", "_adb-tls-pairing._tcp", "10.203.18.11:37099"),
                    new AdbService.MdnsService("adb-8A2X0KL3M", "_adb._tcp", "10.203.18.25:5555")), found);
            assertEquals(List.of(true, false, true), found.stream().map(AdbService.MdnsService::isConnectable).toList());
            assertEquals(List.of(false, true, false), found.stream().map(AdbService.MdnsService::isPairing).toList());
        }
    }

    @Test
    void mdnsServices_emptyAndMalformedLines() throws IOException {
        assertEquals(List.of(), AdbService.parseMdnsServices(AdbParserTest.sample("adb-mdns-services-empty.txt")));
        assertEquals(List.of(), AdbService.parseMdnsServices(""));
        assertEquals(List.of(new AdbService.MdnsService("adb-X (2)", "_adb-tls-connect._tcp", "10.0.0.5:41235")),
                AdbService.parseMdnsServices("""
                        List of discovered mdns services
                        * daemon started successfully
                        adb-NoAddress\t_adb._tcp
                        adb-NoPort\t_adb._tcp\t10.0.0.5
                        garbage
                        adb-X (2)    _adb-tls-connect._tcp.    10.0.0.5:41235
                        """));
    }

    @Test
    void mdnsServices_failureOrTimeoutIsAnEmptyList() {
        assertEquals(List.of(), adb.discoverMdnsServices(), "exit code -1");
        fake.whenArgs(List.of("mdns", "services"), new ProcessResult(-1, "", "", true));
        assertEquals(List.of(), adb.discoverMdnsServices());
    }

    /** Real output of the bundled adb when Wireless debugging refuses an unknown PC. */
    @Test
    void connect_refusedByWirelessDebugging_meansNotPaired() throws IOException {
        fake.whenArgs(List.of("connect", "10.203.18.11:41235"), ok(AdbParserTest.sample("adb-connect-not-paired.txt")))
                .whenArgs(List.of("connect", "10.203.18.11:5555"), ok("failed to connect to 10.203.18.11:5555\n"))
                .whenArgs(List.of("connect", "10.203.18.12:41235"), ok(AdbParserTest.sample("adb-connect-refused.txt")));

        assertEquals("10.203.18.11:41235", assertThrows(AdbService.NotPairedException.class,
                () -> adb.connectWifi("10.203.18.11:41235")).hostPort());
        assertSame(AdbException.class, assertThrows(AdbException.class,
                () -> adb.connectWifi("10.203.18.11:5555")).getClass(), "5555 isn't Wireless debugging");
        assertSame(AdbException.class, assertThrows(AdbException.class,
                () -> adb.connectWifi("10.203.18.12:41235")).getClass(), "a network error");
    }

    @Test
    void connectPaired_usesAdbsOwnConnection_elseConnectsToTheAnnouncedPort() throws IOException {
        fake.whenArgs(List.of("mdns", "services"), ok(AdbParserTest.sample("adb-mdns-services.txt")))
                .whenArgs(List.of("devices", "-l"), ok("adb-R58N12ABCDE-x7Yz1Q._adb-tls-connect._tcp device\n"));
        assertEquals("adb-R58N12ABCDE-x7Yz1Q._adb-tls-connect._tcp", adb.connectPaired("10.203.18.11:37099"));

        fake.whenArgs(List.of("devices", "-l"), ok("List of devices attached\n"))
                .whenArgs(List.of("connect", "10.203.18.11:41235"), ok("connected to 10.203.18.11:41235\n"));
        assertEquals("10.203.18.11:41235", adb.connectPaired("10.203.18.11:37099"));
    }
}
