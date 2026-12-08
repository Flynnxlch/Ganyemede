package com.flynnxchh.scrcpygui.adb;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AdbParserTest {

    static String sample(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/samples", name));
    }

    @Test
    void mixedSample_allStatesAndTokens() throws IOException {
        List<Device> d = AdbService.parseDevices(sample("adb-devices-mixed.txt"));

        assertEquals(List.of("R58N12ABCDE", "192.168.1.25:5555", "adb-R5CT123456-AbCdEf._adb-tls-connect._tcp",
                "0123456789ABCDEF", "emulator-5554", "ZY22ABCDEF"), d.stream().map(Device::serial).toList());
        assertEquals(List.of(DeviceState.DEVICE, DeviceState.DEVICE, DeviceState.DEVICE, DeviceState.UNAUTHORIZED,
                DeviceState.OFFLINE, DeviceState.NO_PERMISSIONS), d.stream().map(Device::state).toList());
        assertEquals(List.of(false, true, true, false, false, false), d.stream().map(Device::wifi).toList());

        Device usb = d.get(0);
        assertEquals(Optional.of("SM_A525F"), usb.model());
        assertEquals(Optional.of("a52qnsxx"), usb.product());
        assertEquals(Optional.of("a52q"), usb.deviceName());
        assertEquals("SM A525F", usb.displayName());
        assertTrue(d.get(1).isXiaomiFamily(), "Redmi_Note_8_Pro");
        assertFalse(usb.isXiaomiFamily());
    }

    @Test
    void missingModelToken_displaysSerial() throws IOException {
        Device unauthorized = AdbService.parseDevices(sample("adb-devices-mixed.txt")).get(3);

        assertEquals(Optional.empty(), unauthorized.model());
        assertEquals("0123456789ABCDEF", unauthorized.displayName());
    }

    @Test
    void emptyList_withCrLf() throws IOException {
        assertTrue(AdbService.parseDevices(sample("adb-devices-empty.txt")).isEmpty());
        assertTrue(AdbService.parseDevices("").isEmpty());
    }

    @Test
    void crLfLineEndings_parseTheSame() throws IOException {
        String lf = sample("adb-devices-mixed.txt").replace("\r\n", "\n");

        assertEquals(AdbService.parseDevices(lf), AdbService.parseDevices(lf.replace("\n", "\r\n")));
        assertEquals(6, AdbService.parseDevices(lf.replace("\n", "\r\n")).size());
    }

    @Test
    void wifiSerialDetection() {
        assertTrue(Device.isWifiSerial("192.168.1.25:5555"));
        assertTrue(Device.isWifiSerial("[fe80::1]:5555"));
        assertTrue(Device.isWifiSerial("adb-XYZ-abc._adb-tls-connect._tcp"));
        assertFalse(Device.isWifiSerial("emulator-5554"));
        assertFalse(Device.isWifiSerial("R58N12ABCDE"));
    }

    @Test
    void wifiIp_prefersWlanOverMobileData() throws IOException {
        assertEquals(Optional.of("192.168.1.25"), AdbService.parseWifiIp(sample("ip-route-wlan.txt")));
    }

    @Test
    void wifiIp_noWifi() {
        assertEquals(Optional.empty(), AdbService.parseWifiIp(""));
        assertEquals(Optional.empty(), AdbService.parseWifiIp(
                "10.120.45.0/24 dev rmnet_data0 proto kernel scope link src 10.120.45.17\n"));
    }

    @Test
    void getprop_blankLinesBecomeEmpty() {
        assertEquals(List.of(Optional.of("Xiaomi"), Optional.empty(), Optional.of("13"), Optional.empty()),
                AdbService.parseGetprop("Xiaomi\r\n\r\n13\r\n", 4));
    }

    @Test
    void versionConflictText() {
        assertTrue(AdbService.isVersionConflict(
                "adb server version (41) doesn't match this client (40); killing...\n* daemon started successfully"));
        assertTrue(AdbService.isVersionConflict("adb server is out of date.  killing..."));
        assertFalse(AdbService.isVersionConflict("List of devices attached\n"));
    }

    @Test
    void hostPortNormalization() {
        assertEquals(Optional.of("192.168.1.25:5555"), AdbService.normalizeHostPort(" 192.168.1.25 "));
        assertEquals(Optional.of("192.168.1.25:37000"), AdbService.normalizeHostPort("192.168.1.25:37000"));
        assertEquals(Optional.empty(), AdbService.normalizeHostPort(""));
        assertEquals(Optional.empty(), AdbService.normalizeHostPort("192.168 1.25"));
    }
}
