package com.flynnxchh.scrcpygui.util;

import com.flynnxchh.scrcpygui.util.WifiNetworkInfo.NetworkProfile;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reads which Wi-Fi network the PC is on, with Windows' own tools. Blocking: call off the FX thread. */
public final class NetworkInfoService {

    /** True if something accepts a TCP connection there. An interface so tests never open sockets. */
    @FunctionalInterface
    public interface TcpProbe {
        boolean isOpen(String host, int port, Duration timeout);
    }

    static final int ADB_PORT = 5555;
    static final Duration TIMEOUT = Duration.ofSeconds(4);
    static final Duration PROBE_TIMEOUT = Duration.ofMillis(300);
    // The name goes in through the environment, so no character in it can be run as PowerShell code.
    static final String IFACE_ENV = "SCRCPY_IFACE";
    static final String PROFILE_SCRIPT =
            "(Get-NetConnectionProfile -InterfaceAlias $env:" + IFACE_ENV + ").NetworkCategory";

    private static final String IPV4 = "(\\d{1,3}(?:\\.\\d{1,3}){3})";

    private final Os os;
    private final ProcessRunner runner;
    private final TcpProbe probe;

    public NetworkInfoService(ProcessRunner runner) {
        this(Os.current(), runner, NetworkInfoService::connects);
    }

    public NetworkInfoService(Os os, ProcessRunner runner, TcpProbe probe) {
        this.os = os;
        this.runner = runner;
        this.probe = probe;
    }

    /** False where the network can't be read (no netsh), so the UI doesn't claim there is no Wi-Fi. */
    public boolean supported() {
        return os == Os.WINDOWS;
    }

    /** Never throws: whatever can't be read is left empty or {@code UNKNOWN}. */
    // shortcut: expects English netsh output, and an SSID with non-ASCII letters may look garbled; use the Windows
    // WLAN API if the app has to support other Windows display languages.
    public WifiNetworkInfo inspect() {
        if (!supported()) {
            return WifiNetworkInfo.DISCONNECTED;
        }
        String wlan = run(Map.of(), "netsh", "wlan", "show", "interfaces");
        for (String adapter : wlan.split("(?m)^(?=\\s*Name\\s*:)")) {
            Optional<String> name = find(adapter, "^\\s*Name\\s*:\\s*(.+?)\\s*$");
            if (name.isPresent() && find(adapter, "^\\s*State\\s*:\\s*(connected)\\s*$").isPresent()) {
                return inspect(name.get(), find(adapter, "^\\s*SSID\\s*:\\s*(\\S.*?)\\s*$"));
            }
        }
        return WifiNetworkInfo.DISCONNECTED;
    }

    private WifiNetworkInfo inspect(String iface, Optional<String> ssid) {
        String ip = run(Map.of(), "netsh", "interface", "ip", "show", "config", "name=" + iface);
        Optional<String> gateway = find(ip, "^\\s*Default Gateway:\\s*" + IPV4);
        String category = run(Map.of(IFACE_ENV, iface),
                "powershell.exe", "-NoProfile", "-NonInteractive", "-Command", PROFILE_SCRIPT).strip();
        NetworkProfile profile = switch (category) {
            case "Private" -> NetworkProfile.PRIVATE;
            case "Public" -> NetworkProfile.PUBLIC;
            case "DomainAuthenticated" -> NetworkProfile.DOMAIN;
            default -> NetworkProfile.UNKNOWN;
        };
        // On a phone's hotspot the gateway is the phone. Only a TCP connect, so no prompt appears on it.
        boolean open = gateway.isPresent() && probe.isOpen(gateway.get(), ADB_PORT, PROBE_TIMEOUT);
        return new WifiNetworkInfo(true, Optional.of(iface), ssid, find(ip, "^\\s*IP Address:\\s*" + IPV4),
                find(ip, "^\\s*Subnet Prefix:\\s*(" + IPV4 + "/\\d{1,2})"), gateway, profile,
                open ? OptionalInt.of(ADB_PORT) : OptionalInt.empty());
    }

    /** stdout, or "" when the command failed. */
    private String run(Map<String, String> env, String... command) {
        ProcessResult r = runner.run(List.of(command), Path.of("").toAbsolutePath(), env, TIMEOUT);
        return r.exitCode() == 0 && !r.timedOut() ? r.stdout() : "";
    }

    private static Optional<String> find(String text, String regex) {
        Matcher m = Pattern.compile(regex, Pattern.MULTILINE).matcher(text);
        return m.find() ? Optional.of(m.group(1)) : Optional.empty();
    }

    private static boolean connects(String host, int port, Duration timeout) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(host, port), (int) timeout.toMillis());
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
