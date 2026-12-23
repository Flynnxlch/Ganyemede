package com.flynnxchh.scrcpygui.util;

import static com.flynnxchh.scrcpygui.util.FakeProcessRunner.ok;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.flynnxchh.scrcpygui.util.WifiNetworkInfo.NetworkProfile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class NetworkInfoServiceTest {

    private static final List<String> WLAN = List.of("wlan", "show", "interfaces");

    private final FakeProcessRunner fake = new FakeProcessRunner();
    private final List<String> probed = new ArrayList<>();
    private boolean portOpen;
    private final NetworkInfoService service = new NetworkInfoService(Os.WINDOWS, fake, (host, port, timeout) -> {
        probed.add(host + ":" + port);
        return portOpen;
    });

    /** Same text whatever Git did to the line endings on checkout. */
    private static String sample(String name) throws IOException {
        return Files.readString(Path.of("src/test/resources/samples", name)).replaceAll("\\R", "\r\n");
    }

    private void connectedTo(String wlan, ProcessResult profile) throws IOException {
        fake.whenArgs(WLAN, ok(wlan))
                .when(a -> a.contains("config"), ok(sample("netsh-ip-config.txt")))
                .on("powershell.exe", profile);
    }

    @Test
    void privateNetwork_exactCommandsAndAllFields() throws IOException {
        connectedTo(sample("netsh-wlan-connected.txt"), ok("Private\r\n"));

        assertEquals(new WifiNetworkInfo(true, Optional.of("Wi-Fi"), Optional.of("E027392"),
                Optional.of("10.203.18.48"), Optional.of("10.203.18.0/24"), Optional.of("10.203.18.11"),
                NetworkProfile.PRIVATE, OptionalInt.empty()), service.inspect());
        assertEquals(List.of(
                List.of("netsh", "wlan", "show", "interfaces"),
                List.of("netsh", "interface", "ip", "show", "config", "name=Wi-Fi"),
                List.of("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                        "(Get-NetConnectionProfile -InterfaceAlias $env:SCRCPY_IFACE).NetworkCategory")),
                fake.calls.stream().map(FakeProcessRunner.Call::command).toList());
        assertEquals(List.of(Map.of(), Map.of(), Map.of("SCRCPY_IFACE", "Wi-Fi")), fake.envs);
    }

    @Test
    void linux_runsNothing() {
        NetworkInfoService linux = new NetworkInfoService(Os.LINUX, fake, (host, port, timeout) -> true);

        assertEquals(WifiNetworkInfo.DISCONNECTED, linux.inspect());
        assertEquals(List.of(), fake.calls);
    }

    @ParameterizedTest
    @CsvSource({"Public,PUBLIC", "DomainAuthenticated,DOMAIN", "Something else,UNKNOWN", "'',UNKNOWN"})
    void otherProfiles(String category, NetworkProfile expected) throws IOException {
        connectedTo(sample("netsh-wlan-connected.txt"), ok(category + "\r\n"));
        assertEquals(expected, service.inspect().profile());
    }

    @Test
    void interfaceName_isNeverPartOfTheScript() throws IOException {
        String evil = "Wi-Fi'); calc; ('";
        connectedTo(sample("netsh-wlan-connected.txt").replace(": Wi-Fi", ": " + evil), ok("Private\r\n"));
        assertEquals(Optional.of(evil), service.inspect().interfaceName());
        assertEquals(NetworkInfoService.PROFILE_SCRIPT, fake.calls.get(2).command().get(4));
        assertEquals(evil, fake.envs.get(2).get("SCRCPY_IFACE"));
    }

    @Test
    void secondAdapterConnected_isTheOneUsed() throws IOException {
        connectedTo(sample("netsh-wlan-disconnected.txt")
                + sample("netsh-wlan-connected.txt").replace(": Wi-Fi", ": Wi-Fi 2"), ok("Public\r\n"));
        WifiNetworkInfo info = service.inspect();
        assertEquals(Optional.of("Wi-Fi 2"), info.interfaceName());
        assertEquals(Optional.of("E027392"), info.ssid());
        assertTrue(fake.calls.get(1).command().contains("name=Wi-Fi 2"));
    }

    @Test
    void disconnected_skipsTheOtherQueries() throws IOException {
        fake.whenArgs(WLAN, ok(sample("netsh-wlan-disconnected.txt")));
        assertEquals(WifiNetworkInfo.DISCONNECTED, service.inspect());
        assertEquals(1, fake.calls.size());
        assertTrue(probed.isEmpty());
    }

    @Test
    void powershellFailsOrTimesOut_keepsTheRest() throws IOException {
        for (ProcessResult bad : List.of(new ProcessResult(1, "", "Access denied", false),
                new ProcessResult(-1, "Private", "", true))) {
            connectedTo(sample("netsh-wlan-connected.txt"), bad);
            WifiNetworkInfo info = service.inspect();
            assertEquals(NetworkProfile.UNKNOWN, info.profile());
            assertEquals(Optional.of("E027392"), info.ssid());
            assertEquals(Optional.of("10.203.18.48"), info.ipAddress());
        }
    }

    @Test
    void netshFailsOrNoAdapter_isDisconnected() {
        assertEquals(WifiNetworkInfo.DISCONNECTED, service.inspect(), "can't start");
        fake.whenArgs(WLAN, new ProcessResult(1, "The Wireless AutoConfig Service (wlansvc) is not running.", "", false));
        assertEquals(WifiNetworkInfo.DISCONNECTED, service.inspect());
        fake.whenArgs(WLAN, ok("There is no wireless interface on the system.\r\n"));
        assertEquals(WifiNetworkInfo.DISCONNECTED, service.inspect());
    }

    @Test
    void gatewayProbe_onlyPort5555OfTheGateway() throws IOException {
        connectedTo(sample("netsh-wlan-connected.txt"), ok("Public\r\n"));
        assertEquals(OptionalInt.empty(), service.inspect().detectedPort());
        portOpen = true;
        assertEquals(OptionalInt.of(5555), service.inspect().detectedPort());
        assertEquals(List.of("10.203.18.11:5555", "10.203.18.11:5555"), probed);
    }

    @Test
    void noGateway_noProbe() throws IOException {
        portOpen = true;
        connectedTo(sample("netsh-wlan-connected.txt"), ok("Public\r\n"));
        fake.when(a -> a.contains("config"),
                ok(sample("netsh-ip-config.txt").replaceAll("(?m)^ *Default Gateway.*\\R", "")));
        WifiNetworkInfo info = service.inspect();
        assertEquals(Optional.empty(), info.defaultGateway());
        assertEquals(OptionalInt.empty(), info.detectedPort());
        assertTrue(probed.isEmpty());
    }

    @ParameterizedTest
    @CsvSource({
            "10.203.18.0/24, 10.203.18.11,      true",
            "10.203.18.0/24, 10.203.18.11:5555, true",
            "10.203.18.0/24, 10.203.19.11,      false",
            "10.203.18.0/24, 192.168.1.25:5555, false",
            "10.203.0.0/16,  10.203.99.1:41235, true",
            "10.203.0.0/16,  10.204.18.48,      false",
            "10.203.18.32/27, 10.203.18.64,     false",
            "'',             10.203.18.11,      true",
            "'',             10.203.19.11,      false",
            "10.203.18.0/24, 10.203.18.999,     false",
            "10.203.18.0/24, 10.203.18,         false",
            "10.203.18.0/24, [fe80::1]:5555,    false",
            "10.203.18.0/24, fe80::1,           false",
            "10.203.18.0/24, phone.local:5555,  false",
            "10.203.18.0/24, '',                false",
            "10.203.18.0/24, ,                  false"})
    void sameSubnet(String prefix, String candidate, boolean expected) {
        WifiNetworkInfo info = new WifiNetworkInfo(true, Optional.empty(), Optional.empty(),
                Optional.of("10.203.18.48"), Optional.of(prefix), Optional.empty(), NetworkProfile.UNKNOWN,
                OptionalInt.empty());
        assertEquals(expected, info.sameSubnet(candidate));
    }

    @Test
    void sameSubnet_withoutAPcAddress() {
        assertFalse(WifiNetworkInfo.DISCONNECTED.sameSubnet("10.203.18.11"));
    }
}
