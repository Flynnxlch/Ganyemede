package com.flynnxchh.scrcpygui.adb;

import static com.flynnxchh.scrcpygui.util.FakeProcessRunner.ok;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.FakeProcessRunner;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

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
        assertTrue(msg.contains("Android Studio") && msg.contains("doesn't match this client"), msg);
    }
}
