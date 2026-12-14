package com.flynnxchh.scrcpygui.util;

import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Wi-Fi network this PC is on, read by {@link NetworkInfoService}.
 *
 * @param ipAddress    the PC's own IPv4: for display only, phones are never reached through it
 * @param subnetPrefix CIDR form, e.g. {@code 10.203.18.0/24}
 * @param detectedPort 5555 when the gateway (a phone sharing its hotspot) answers on it
 */
public record WifiNetworkInfo(boolean connected, Optional<String> interfaceName, Optional<String> ssid,
                              Optional<String> ipAddress, Optional<String> subnetPrefix,
                              Optional<String> defaultGateway, NetworkProfile profile, OptionalInt detectedPort) {

    /** How Windows classifies the network. */
    public enum NetworkProfile { PRIVATE, PUBLIC, DOMAIN, UNKNOWN }

    public static final WifiNetworkInfo DISCONNECTED = new WifiNetworkInfo(false, Optional.empty(), Optional.empty(),
            Optional.empty(), Optional.empty(), Optional.empty(), NetworkProfile.UNKNOWN, OptionalInt.empty());

    private static final Pattern IPV4 = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final Pattern CIDR = Pattern.compile(".*/(\\d|[12]\\d|3[0-2])");

    /** True if the IPv4 {@code host} or {@code host:port} is on this PC's subnet (/24 when the prefix is unknown). */
    public boolean sameSubnet(String candidateHostOrHostPort) {
        if (candidateHostOrHostPort == null) {
            return false;
        }
        long pc = ipv4(ipAddress.orElse(""));
        long other = ipv4(candidateHostOrHostPort.strip().replaceFirst(":\\d+$", ""));
        Matcher m = CIDR.matcher(subnetPrefix.orElse(""));
        int hostBits = 32 - (m.matches() ? Integer.parseInt(m.group(1)) : 24);
        return pc >= 0 && other >= 0 && pc >> hostBits == other >> hostBits;
    }

    /** The address as a number, or -1 if it isn't a valid IPv4. */
    private static long ipv4(String s) {
        Matcher m = IPV4.matcher(s);
        if (!m.matches()) {
            return -1;
        }
        long value = 0;
        for (int i = 1; i <= 4; i++) {
            int octet = Integer.parseInt(m.group(i));
            if (octet > 255) {
                return -1;
            }
            value = value << 8 | octet;
        }
        return value;
    }
}
