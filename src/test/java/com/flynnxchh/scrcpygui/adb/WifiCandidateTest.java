package com.flynnxchh.scrcpygui.adb;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.flynnxchh.scrcpygui.adb.AdbService.MdnsService;
import com.flynnxchh.scrcpygui.adb.WifiCandidate.Kind;
import com.flynnxchh.scrcpygui.util.WifiNetworkInfo;
import com.flynnxchh.scrcpygui.util.WifiNetworkInfo.NetworkProfile;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class WifiCandidateTest {

    private static final WifiNetworkInfo HOTSPOT = new WifiNetworkInfo(true, Optional.of("Wi-Fi"),
            Optional.of("E027392"), Optional.of("10.203.18.48"), Optional.of("10.203.18.0/24"),
            Optional.of("10.203.18.11"), NetworkProfile.PUBLIC, OptionalInt.of(5555));
    private static final MdnsService READY =
            new MdnsService("adb-R58N-x7", "_adb-tls-connect._tcp", "10.203.18.20:41235");
    private static final MdnsService PAIRING =
            new MdnsService("adb-R58N-x7", "_adb-tls-pairing._tcp", "10.203.18.20:37099");

    private static Device device(String serial, DeviceState state) {
        return Device.listed(serial, state, Optional.of("Galaxy_S24"), Optional.empty(), Optional.empty());
    }

    private static List<String> summary(List<WifiCandidate> list) {
        return list.stream().map(c -> c.kind() + " " + c.hostPort()).toList();
    }

    @Test
    void priorityOrder_whateverTheInputOrder() {
        List<WifiCandidate> all = WifiCandidate.merge(List.of(device("10.203.18.30:5555", DeviceState.DEVICE)),
                List.of(PAIRING, READY), List.of("10.203.18.25:5555"), HOTSPOT, true);
        assertEquals(List.of(Kind.values()), all.stream().map(WifiCandidate::kind).toList());
        assertEquals(List.of(
                "Galaxy S24 (10.203.18.30:5555) · Connected",
                "adb-R58N-x7 (10.203.18.20:41235) · Found on Wi-Fi",
                "adb-R58N-x7 (10.203.18.20:37099) · Ready to pair",
                "Hotspot device (10.203.18.11:5555) · Hotspot",
                "10.203.18.25:5555 · Saved"), all.stream().map(WifiCandidate::displayLabel).toList());
    }

    @Test
    void connectedPhone_isNotListedAgainAsSavedHotspotOrMdns() {
        Device gateway = device("10.203.18.11:5555", DeviceState.DEVICE);
        assertEquals(List.of("CONNECTED 10.203.18.11:5555"), summary(WifiCandidate.merge(List.of(gateway),
                List.of(new MdnsService("adb-R58N", "_adb._tcp", "10.203.18.11:5555")),
                List.of("10.203.18.11:5555", "10.203.18.11"), HOTSPOT, true)));
    }

    @Test
    void connectedMdnsSerial_getsItsAddress_andIsListedOnce() {
        Device d = device("adb-R58N-x7._adb-tls-connect._tcp", DeviceState.DEVICE);
        List<WifiCandidate> all = WifiCandidate.merge(List.of(d), List.of(READY), List.of("10.203.18.20:41235"),
                HOTSPOT, false);
        assertEquals(List.of("CONNECTED 10.203.18.20:41235"), summary(all));
        assertEquals(d.serial(), all.get(0).id(), "adb disconnect needs the serial");
    }

    @Test
    void onePhoneConnectedUnderTwoSerials_keepsBoth() {
        assertEquals(2, WifiCandidate.merge(List.of(device("adb-R58N-x7._adb-tls-connect._tcp", DeviceState.DEVICE),
                device("10.203.18.20:41235", DeviceState.DEVICE)), List.of(READY), List.of(), HOTSPOT, false).size());
    }

    @Test
    void savedAddresses_onlyFromThisSubnet() {
        List<String> saved = List.of("192.168.1.25:5555", "10.203.18.25:5555");
        assertEquals(List.of("SAVED_SAME_SUBNET 10.203.18.25:5555"),
                summary(WifiCandidate.merge(List.of(), List.of(), saved, HOTSPOT, false)));
        assertEquals(List.of(),
                WifiCandidate.merge(List.of(), List.of(), saved, WifiNetworkInfo.DISCONNECTED, false));
    }

    @Test
    void duplicateMdnsEntries_areListedOnce() {
        assertEquals(List.of("MDNS_CONNECT 10.203.18.20:41235"), summary(WifiCandidate.merge(List.of(),
                List.of(READY, READY, new MdnsService("other name", "_adb._tcp", READY.hostPort())), List.of(),
                HOTSPOT, false)));
    }

    @Test
    void port_forThePill() {
        List<WifiCandidate> all = WifiCandidate.merge(
                List.of(device("adb-GONE-1._adb-tls-connect._tcp", DeviceState.DEVICE)), List.of(READY), List.of(),
                HOTSPOT, true);
        assertEquals(List.of(OptionalInt.empty(), OptionalInt.of(41235), OptionalInt.of(5555)),
                all.stream().map(WifiCandidate::port).toList());
    }

    @Test
    void offlinePhone_isNotCalledConnected() {
        assertEquals("Galaxy S24 (10.203.18.30:5555) · " + DeviceState.OFFLINE.label(), WifiCandidate.merge(
                List.of(device("10.203.18.30:5555", DeviceState.OFFLINE)), List.of(), List.of(), HOTSPOT, false)
                .get(0).displayLabel());
    }
}
