package com.flynnxchh.scrcpygui.adb;

import com.flynnxchh.scrcpygui.adb.AdbService.MdnsService;
import com.flynnxchh.scrcpygui.util.WifiNetworkInfo;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A phone that is connected over Wi-Fi, or that could be.
 *
 * @param name     model, mDNS name or "Hotspot device"; empty when only the address is known
 * @param hostPort the phone's own address. For a connected mDNS phone whose address isn't known, its serial
 * @param device   the adb device, only for {@link Kind#CONNECTED}
 */
public record WifiCandidate(Kind kind, String name, String hostPort, Optional<Device> device) {

    /** In the order they are listed. */
    public enum Kind {
        CONNECTED("Connected"),
        MDNS_CONNECT("Found on Wi-Fi"),
        MDNS_PAIRING("Ready to pair"),
        HOTSPOT_GATEWAY("Hotspot"),
        SAVED_SAME_SUBNET("Saved");

        private final String label;

        Kind(String label) {
            this.label = label;
        }
    }

    private static final Pattern PORT = Pattern.compile(":(\\d{1,5})$");

    /** Every phone once, best first. Saved addresses on another network are left out. */
    public static List<WifiCandidate> merge(List<Device> connectedWifi, List<MdnsService> mdns,
                                            List<String> savedAddresses, WifiNetworkInfo network,
                                            boolean gateway5555Open) {
        List<WifiCandidate> all = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (Device d : connectedWifi) {
            // An mDNS serial is "<instance>._adb-tls-connect._tcp"; its address is only in the mDNS list.
            String address = mdns.stream()
                    .filter(s -> d.serial().equals(s.instanceName() + "." + s.serviceType()))
                    .map(MdnsService::hostPort).findFirst().orElse(d.serial());
            listed.add(key(address));
            // Never merged with each other: each serial has to be disconnected on its own.
            all.add(new WifiCandidate(Kind.CONNECTED, d.model().isPresent() ? d.displayName() : "", address,
                    Optional.of(d)));
        }
        List<WifiCandidate> found = new ArrayList<>();
        mdns.stream().filter(MdnsService::isConnectable).forEach(s ->
                found.add(new WifiCandidate(Kind.MDNS_CONNECT, s.instanceName(), s.hostPort(), Optional.empty())));
        mdns.stream().filter(MdnsService::isPairing).forEach(s ->
                found.add(new WifiCandidate(Kind.MDNS_PAIRING, s.instanceName(), s.hostPort(), Optional.empty())));
        if (gateway5555Open) {
            network.defaultGateway().ifPresent(g -> found.add(new WifiCandidate(Kind.HOTSPOT_GATEWAY,
                    "Hotspot device", g + ":" + AdbService.DEFAULT_PORT, Optional.empty())));
        }
        savedAddresses.stream().filter(network::sameSubnet).forEach(a ->
                found.add(new WifiCandidate(Kind.SAVED_SAME_SUBNET, "", a, Optional.empty())));
        found.stream().filter(c -> listed.add(key(c.hostPort()))).forEach(all::add);
        return all;
    }

    private static String key(String hostPort) {
        return AdbService.normalizeHostPort(hostPort).orElse(hostPort).toLowerCase(Locale.ROOT);
    }

    /** The adb serial of a connected phone, else its address. */
    public String id() {
        return device.map(Device::serial).orElse(hostPort);
    }

    /** The phone's adb port; empty when its address isn't known. */
    public OptionalInt port() {
        Matcher m = PORT.matcher(hostPort);
        return m.find() ? OptionalInt.of(Integer.parseInt(m.group(1))) : OptionalInt.empty();
    }

    public String displayLabel() {
        // A listed phone can also be offline or unauthorized, which isn't "Connected".
        String state = device.map(Device::state).filter(s -> s != DeviceState.DEVICE).map(DeviceState::label)
                .orElse(kind.label);
        return (name.isEmpty() ? hostPort : name + " (" + hostPort + ")") + " · " + state;
    }
}
