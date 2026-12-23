package com.flynnxchh.scrcpygui.adb;

import com.flynnxchh.scrcpygui.util.BinaryProcessResult;
import com.flynnxchh.scrcpygui.util.MediaFileNames;
import com.flynnxchh.scrcpygui.util.InteractiveProcess;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the bundled adb (always by absolute path, never via PATH). Blocking: call off the FX thread.
 * Every method throws {@link AdbException} with a user-readable message on failure.
 */
public final class AdbService {

    private static final System.Logger LOG = System.getLogger(AdbService.class.getName());

    public static final int DEFAULT_PORT = 5555;
    static final Duration TIMEOUT = Duration.ofSeconds(6);
    // getprop runs inside each watcher poll, so a hung phone shell must not stall the list for long.
    static final Duration DETAILS_TIMEOUT = Duration.ofSeconds(2);
    // adb connect to an unreachable IP waits for the TCP timeout, which is longer than a normal call.
    static final Duration NETWORK_TIMEOUT = Duration.ofSeconds(20);

    static final Duration MDNS_TIMEOUT = Duration.ofSeconds(4);
    static final Duration KEY_TIMEOUT = Duration.ofSeconds(5);
    // A full-resolution PNG can take a few seconds to encode on slow phones, and longer over Wi-Fi.
    static final Duration AUTH_TIMEOUT = Duration.ofSeconds(5);
    static final Duration SCREENSHOT_TIMEOUT = Duration.ofSeconds(15);
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    static final String CONFLICT_FIX = "Another adb version is running or existed, so the two "
            + "adb servers keep replacing each other. Close the adb tools, then press Refresh.";

    private static final Pattern ROUTE = Pattern.compile("\\bdev (\\S+).*?\\bsrc (\\d{1,3}(?:\\.\\d{1,3}){3})");
    private static final Pattern MOBILE_DATA_DEV = Pattern.compile("rmnet.*|ccmni.*|v4-.*|lo|dummy.*");
    private static final Pattern HOST_PORT = Pattern.compile("[^\\s:]+(:\\d{1,5})?|\\[[0-9a-fA-F:]+](:\\d{1,5})?");

    // The name can contain spaces ("adb-X (2)"), so the service type is what splits the line.
    private static final Pattern MDNS_LINE =
            Pattern.compile("(\\S.*?)\\s+(_[\\w-]+\\._tcp)\\.?\\s+(\\S+:\\d{1,5})(?:\\s.*)?");

    /**
     * The phone answered but refused this PC's key. Wireless debugging never asks "Allow debugging?" for an unknown
     * PC: it has to be paired with a code (or allowed once over USB) first.
     */
    public static final class NotPairedException extends AdbException {
        private final String hostPort;

        NotPairedException(String hostPort) {
            super("The phone at " + hostPort + " doesn't know this PC yet, so it has to be paired once.");
            this.hostPort = hostPort;
        }

        public String hostPort() {
            return hostPort;
        }
    }

    /** One line of {@code adb mdns services}: a phone announcing itself on this network. */
    public record MdnsService(String instanceName, String serviceType, String hostPort) {

        /** {@code adb connect} works on this address (if the phone knows this PC). */
        public boolean isConnectable() {
            return serviceType.equals("_adb-tls-connect._tcp") || serviceType.equals("_adb._tcp");
        }

        /** The phone is showing its pairing code now. */
        public boolean isPairing() {
            return serviceType.equals("_adb-tls-pairing._tcp");
        }

        public boolean sameHost(String otherHostPort) {
            return host(hostPort).equals(host(otherHostPort));
        }

        private static String host(String hostPort) {
            return hostPort.replaceFirst(":\\d+$", "");
        }
    }

    private final ProcessRunner runner;
    private final Path adb;
    private final Path workingDir;

    /**
     * @param adb        absolute path of the bundled adb
     * @param workingDir the scrcpy folder
     */
    public AdbService(ProcessRunner runner, Path adb, Path workingDir) {
        this.runner = runner;
        this.adb = adb;
        this.workingDir = workingDir;
    }

    /** {@code adb devices -l}. */
    public List<Device> listDevices() {
        return parseDevices(run("List devices", TIMEOUT, "devices", "-l"));
    }

    /**
     * Adds manufacturer, model, Android release and SDK via one {@code getprop} shell call.
     * Devices not in {@link DeviceState#DEVICE} can't answer, so they're returned unchanged.
     */
    public Device fetchDetails(Device base) {
        if (base.state() != DeviceState.DEVICE) {
            return base;
        }
        // One argument for the phone's shell (not a PC shell): four props, one per line, in this order.
        String out = run("Read device info", DETAILS_TIMEOUT, "-s", base.serial(), "shell",
                "getprop ro.product.manufacturer; getprop ro.product.model; "
                        + "getprop ro.build.version.release; getprop ro.build.version.sdk");
        List<Optional<String>> v = parseGetprop(out, 4);
        OptionalInt sdk;
        try {
            sdk = v.get(3).map(s -> OptionalInt.of(Integer.parseInt(s))).orElse(OptionalInt.empty());
        } catch (NumberFormatException e) {
            sdk = OptionalInt.empty();
        }
        return base.withDetails(v.get(0), v.get(1), v.get(2), sdk);
    }

    /** Phones announcing adb on this network; empty when adb can't search, which is never worth an error. */
    public List<MdnsService> discoverMdnsServices() {
        try {
            return parseMdnsServices(run("Find phones on Wi-Fi", MDNS_TIMEOUT, "mdns", "services"));
        } catch (AdbException e) {
            LOG.log(System.Logger.Level.INFO, e.getMessage());
            return List.of();
        }
    }

    /** {@code adb -s <serial> tcpip <port>}: the phone's adb restarts listening on that port. */
    public String enableTcpIp(String serial, int port) {
        return run("Enable TCP/IP", NETWORK_TIMEOUT, "-s", serial, "tcpip", Integer.toString(port)).strip();
    }

    /** The phone's Wi-Fi IPv4 from {@code ip route}; empty if it isn't on Wi-Fi. */
    public Optional<String> detectWifiIp(String serial) {
        return parseWifiIp(run("Detect Wi-Fi IP", TIMEOUT, "-s", serial, "shell", "ip route"));
    }

    /** {@code adb connect}. adb exits 0 even when it fails, so success is read from its message. */
    public String connectWifi(String hostPort) {
        String out = withNetworkHint(() -> run("Connect " + hostPort, NETWORK_TIMEOUT, "connect", hostPort)).strip();
        if (out.toLowerCase(Locale.ROOT).contains("failed to authenticate")) {
            // Seen on a real phone: adb reports this early, then sign-in completes about 2 s later.
            try {
                run("Wait for sign-in", AUTH_TIMEOUT, "-s", hostPort, "wait-for-device");
                return "connected to " + hostPort;
            } catch (AdbException e) {
                // not allowed on the phone yet: reported below with adb's own message
            }
        }
        // "connected to X" and "already connected to X" succeed; "failed/cannot/unable to connect" don't.
        if (!out.toLowerCase(Locale.ROOT).contains("connected to")) {
            // No reason after the address means it was reached, but the TLS sign-in was refused.
            if (out.equals("failed to connect to " + hostPort) && !hostPort.endsWith(":" + DEFAULT_PORT)) {
                throw new NotPairedException(hostPort);
            }
            String hint = networkHint(out);
            throw new AdbException("Could not connect to " + hostPort + ": " + firstLine(out) + ". "
                    + (hint.isEmpty() ? "Check the phone is on the same Wi-Fi and was set up with a USB cable." : hint));
        }
        return out;
    }

    /**
     * {@link #connectWifi} right after {@link #enableTcpIp}: the phone's adb is restarting and refuses connections for
     * a moment, so a refusal is retried. Any other failure is reported at once.
     */
    public String connectAfterRestart(String hostPort) {
        for (int attempt = 1; ; attempt++) {
            try {
                Thread.sleep(1000); // first too: the old adb may still accept a connection it is about to drop
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AdbException("Connecting to " + hostPort + " was interrupted.");
            }
            try {
                return connectWifi(hostPort);
            } catch (AdbException e) {
                if (attempt == 3 || !e.getMessage().contains("refused")) {
                    throw e;
                }
            }
        }
    }

    /**
     * Connects to a saved address only if the same phone answers there: on another network the IP may belong to a
     * stranger's phone. A phone that can't be read (unauthorized, so not ours) or reports another serial is
     * disconnected again. An empty {@code expectedSerial} accepts any authorized phone (trust on first use).
     *
     * @return the phone's serial ({@code ro.serialno})
     */
    // shortcut: the connect attempt still reaches whatever device holds that IP before the check; checking the
    // PC's network (SSID or gateway) first would avoid that, add it if strangers seeing prompts becomes an issue.
    public String reconnectIfSame(String hostPort, String expectedSerial) {
        try {
            connectWifi(hostPort);
        } catch (AdbException e) {
            disconnectQuietly(hostPort); // "failed to authenticate" leaves an unauthorized entry in adb's list
            throw e;
        }
        Optional<String> serial;
        try {
            serial = phoneSerial(hostPort);
        } catch (AdbException e) {
            serial = Optional.empty();
        }
        if (serial.isEmpty() || (!expectedSerial.isEmpty() && !serial.get().equals(expectedSerial))) {
            disconnectQuietly(hostPort);
            throw new AdbException("A different or unauthorized phone answers at " + hostPort
                    + " (another network?), so it was disconnected.");
        }
        return serial.get();
    }

    private void disconnectQuietly(String hostPort) {
        try {
            disconnectWifi(hostPort);
        } catch (AdbException ignored) {
            // the caller's own error is the message that matters
        }
    }

    /** The phone's own serial ({@code ro.serialno}), the same one it shows over USB; empty if unset. */
    public Optional<String> phoneSerial(String serial) {
        return parseGetprop(run("Read serial", DETAILS_TIMEOUT, "-s", serial, "shell", "getprop ro.serialno"), 1)
                .get(0);
    }

    /** {@code adb -s <serial> usb}: the phone stops listening on TCP (closes port 5555 opened by {@code tcpip}). */
    public String disableTcpIp(String serial) {
        return run("Turn TCP/IP off", NETWORK_TIMEOUT, "-s", serial, "usb").strip();
    }

    /**
     * {@code adb pair <host:port> <code>} for Android 11+ Wireless debugging. Once paired, adb reconnects to the
     * phone by itself (mDNS) whenever Wireless debugging is on. Success is read from the message, like connect.
     */
    public String pair(String hostPort, String code) {
        String out = withNetworkHint(() -> run("Pair with " + hostPort, NETWORK_TIMEOUT, "pair", hostPort, code))
                .strip();
        if (!out.toLowerCase(Locale.ROOT).contains("successfully paired")) {
            String hint = networkHint(out);
            throw new AdbException("Could not pair with " + hostPort + ": " + firstLine(out) + ". "
                    + (hint.isEmpty() ? "Check the code and the pairing address on the phone's \"Pair device with "
                    + "pairing code\" screen; they change each time it opens." : hint));
        }
        return out;
    }

    /**
     * Connects to the phone that was just paired. adb often does this by itself, so it gets 2 s before we try; the
     * connect port is a different one and is read from the phone's mDNS announcement.
     *
     * @return the serial it is connected as
     */
    public String connectPaired(String pairingHostPort) {
        AdbException last = null;
        for (int attempt = 1; attempt <= 5; attempt++) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
            Optional<MdnsService> phone = discoverMdnsServices().stream()
                    .filter(s -> s.isConnectable() && s.sameHost(pairingHostPort)).findFirst();
            if (phone.isEmpty()) {
                continue;
            }
            String hostPort = phone.get().hostPort();
            String mdnsSerial = phone.get().instanceName() + "." + phone.get().serviceType();
            try {
                Optional<String> listed = listDevices().stream().filter(d -> d.state() == DeviceState.DEVICE)
                        .map(Device::serial).filter(s -> s.equals(mdnsSerial) || s.equals(hostPort)).findFirst();
                if (listed.isPresent()) {
                    return listed.get();
                }
                if (attempt > 2) {
                    connectWifi(hostPort);
                    return hostPort;
                }
            } catch (AdbException e) {
                last = e;
            }
        }
        throw new AdbException("The phone is paired, but connecting didn't work"
                + (last == null ? "." : " (" + last.getMessage() + ")")
                + " Turn Wireless debugging off and on, then scan again and press Connect.");
    }

    /** Adds {@link #networkHint} to a timeout thrown by {@link #run}. */
    private static String withNetworkHint(Supplier<String> call) {
        try {
            return call.get();
        } catch (AdbException e) {
            String hint = networkHint(e.getMessage());
            throw hint.isEmpty() ? e : new AdbException(e.getMessage() + " " + hint);
        }
    }

    /**
     * Explains a failed network connect from adb's socket error (Windows codes captured from the bundled adb, see
     * {@code samples/adb-connect-*.txt}); empty when the output isn't a known network error.
     */
    static String networkHint(String adbOutput) {
        String s = adbOutput.toLowerCase(Locale.ROOT);
        if (s.contains("failed to authenticate")) {
            return "The phone answered but hasn't allowed this PC: unlock it, accept \"Allow USB debugging\", then "
                    + "press Connect again.";
        }
        if (s.contains("(10060)") || s.contains("timed out")) {
            return "No answer from the phone: this Wi-Fi may block devices from reaching each other (common on "
                    + "cafe, hotel or guest Wi-Fi). Try a phone or PC hotspot instead.";
        }
        if (s.contains("(10061)") || s.contains("refused")) {
            return "The phone isn't listening on that port: set it up with a USB cable again, or use the IP:port shown under "
                    + "Wireless debugging.";
        }
        if (s.contains("(10051)") || s.contains("(10065)") || s.contains("unreachable")
                || s.contains("no route to host")) {
            return "The PC can't reach that address: wake the phone and try again, and check both are on the same "
                    + "network. Some shared Wi-Fi also blocks devices from reaching each other.";
        }
        return "";
    }

    /** {@code adb disconnect}. */
    public String disconnectWifi(String hostPort) {
        return run("Disconnect " + hostPort, TIMEOUT, "disconnect", hostPort).strip();
    }

    /** {@code adb -s <serial> shell input keyevent <KEYCODE>}. */
    public void sendKeyEvent(String serial, AdbKeyEvent key) {
        run(key.label(), KEY_TIMEOUT, "-s", serial, "shell", "input", "keyevent", key.keycode());
    }

    /**
     * Saves the screen as {@code <model>_<yyyyMMdd_HHmmss>.png} in {@code targetDir} (created if needed) and returns
     * the file. Uses {@code exec-out}, not {@code shell}: shell can rewrite line endings and corrupt the PNG.
     * Nothing is written unless the output really is a PNG.
     */
    public Path captureScreenshot(Device device, Path targetDir) {
        return captureScreenshot(device, targetDir, LocalDateTime.now());
    }

    Path captureScreenshot(Device device, Path targetDir, LocalDateTime time) {
        List<String> cmd = List.of(adb.toString(), "-s", device.serial(), "exec-out", "screencap", "-p");
        BinaryProcessResult r = runner.runBinary(cmd, workingDir, Map.of(), SCREENSHOT_TIMEOUT);
        String text = new String(r.stdout(), 0, Math.min(r.stdout().length, 512), StandardCharsets.UTF_8);
        check("Take screenshot", SCREENSHOT_TIMEOUT, r.exitCode(), r.timedOut(), text, r.stderr());
        byte[] png = r.stdout();
        if (png.length <= PNG_SIGNATURE.length
                || !Arrays.equals(png, 0, PNG_SIGNATURE.length, PNG_SIGNATURE, 0, PNG_SIGNATURE.length)) {
            throw new AdbException("Take screenshot failed: the phone didn't return a PNG image"
                    + (png.length == 0 ? " (empty output)." : ". Is the screen locked by a secure app?"));
        }
        String name = MediaFileNames.name(device.model(), device.serial(), time, "png");
        Path tmp = null;
        try {
            Files.createDirectories(targetDir);
            tmp = Files.createTempFile(targetDir, ".screenshot-", ".tmp");
            Files.write(tmp, png);
            // A same-folder rename, without REPLACE_EXISTING: an existing screenshot is never overwritten.
            Path file = MediaFileNames.unique(targetDir, name);
            Files.move(tmp, file);
            return file;
        } catch (IOException e) {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best effort; the error below is what matters
                }
            }
            throw new AdbException("Could not save the screenshot in " + targetDir + ": " + e.getMessage());
        }
    }

    /** Trims user input and appends {@code :5555} when no port is given; empty if it isn't a host[:port]. */
    public static Optional<String> normalizeHostPort(String input) {
        String s = input == null ? "" : input.strip();
        if (!HOST_PORT.matcher(s).matches()) {
            return Optional.empty();
        }
        boolean hasPort = s.startsWith("[") ? s.contains("]:") : s.contains(":");
        return Optional.of(hasPort ? s : s + ":" + DEFAULT_PORT);
    }

    /** A long-running {@code adb shell} for many quick reads (performance monitor). The caller must close it. */
    public InteractiveProcess openShell(String serial) throws IOException {
        return runner.startInteractive(List.of(adb.toString(), "-s", serial, "shell"), workingDir, Map.of());
    }

    private String run(String action, Duration timeout, String... args) {
        List<String> cmd = new ArrayList<>();
        cmd.add(adb.toString());
        cmd.addAll(List.of(args));
        ProcessResult r = runner.run(cmd, workingDir, Map.of(), timeout);
        check(action, timeout, r.exitCode(), r.timedOut(), r.stdout(), r.stderr());
        return r.stdout();
    }

    /** Throws a user-readable {@link AdbException} for a version conflict, a timeout or a failed exit. */
    private static void check(String action, Duration timeout, int exitCode, boolean timedOut, String stdout,
                              String stderr) {
        String all = stdout + "\n" + stderr;
        if (isVersionConflict(all)) {
            throw new AdbException(CONFLICT_FIX + " (adb said: " + firstLine(conflictLine(all)) + ")");
        }
        if (timedOut) {
            throw new AdbException(action + " timed out after " + timeout.toSeconds() + " s.");
        }
        if (exitCode != 0) {
            String detail = firstLine(stderr.isBlank() ? stdout : stderr);
            throw new AdbException(action + " failed (adb exit code " + exitCode + ")"
                    + (detail.isEmpty() ? "." : ": " + detail));
        }
    }

    // ---- pure parsers (package-visible for tests) ----

    /** Parses {@code adb devices -l}: skips the header, blank and {@code * daemon} lines; {@code \r\n} or {@code \n}. */
    static List<Device> parseDevices(String stdout) {
        List<Device> devices = new ArrayList<>();
        for (String raw : stdout.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("List of devices") || line.startsWith("*")
                    || line.startsWith("adb ")) {
                continue;
            }
            String[] t = line.split("\\s+");
            if (t.length < 2) {
                continue;
            }
            DeviceState state = t[1].equals("no") && t.length > 2 && t[2].startsWith("permissions")
                    ? DeviceState.NO_PERMISSIONS : DeviceState.parse(t[1]);
            Map<String, String> props = new HashMap<>();
            for (int i = 2; i < t.length; i++) {
                int colon = t[i].indexOf(':');
                if (colon > 0) {
                    props.putIfAbsent(t[i].substring(0, colon), t[i].substring(colon + 1));
                }
            }
            devices.add(Device.listed(t[0], state, value(props, "model"), value(props, "product"),
                    value(props, "device")));
        }
        return devices;
    }

    /** Parses {@code adb mdns services}; the header and lines that aren't a service are skipped. */
    static List<MdnsService> parseMdnsServices(String stdout) {
        return stdout.lines().map(l -> MDNS_LINE.matcher(l.strip())).filter(Matcher::matches)
                .map(m -> new MdnsService(m.group(1), m.group(2), m.group(3))).toList();
    }

    /** One value per output line, in order; blank lines (unset props) become empty. Always returns {@code count}. */
    static List<Optional<String>> parseGetprop(String stdout, int count) {
        String[] lines = stdout.split("\\R", -1);
        List<Optional<String>> values = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String v = i < lines.length ? lines[i].strip() : "";
            values.add(v.isEmpty() ? Optional.empty() : Optional.of(v));
        }
        return values;
    }

    /** The {@code src} IPv4 of a {@code wlan*} route, else of any route that isn't mobile data or loopback. */
    static Optional<String> parseWifiIp(String ipRoute) {
        String fallback = null;
        for (String line : ipRoute.split("\\R")) {
            Matcher m = ROUTE.matcher(line);
            if (!m.find()) {
                continue;
            }
            if (m.group(1).startsWith("wlan")) {
                return Optional.of(m.group(2));
            }
            if (fallback == null && !MOBILE_DATA_DEV.matcher(m.group(1)).matches()) {
                fallback = m.group(2);
            }
        }
        return Optional.ofNullable(fallback);
    }

    /** True when adb reports its server and client versions differ (another adb is running, §14). */
    public static boolean isVersionConflict(String output) {
        String s = output.toLowerCase(Locale.ROOT);
        return s.contains("doesn't match this client") || s.contains("adb server version")
                || s.contains("adb server is out of date");
    }

    private static String conflictLine(String output) {
        return output.lines().filter(AdbService::isVersionConflict).findFirst().orElse(output);
    }

    private static String firstLine(String s) {
        return s.strip().lines().findFirst().orElse("");
    }

    private static Optional<String> value(Map<String, String> props, String key) {
        return Optional.ofNullable(props.get(key)).filter(v -> !v.isBlank());
    }
}
