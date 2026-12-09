package com.flynnxchh.scrcpygui.adb;

import com.flynnxchh.scrcpygui.util.BinaryProcessResult;
import com.flynnxchh.scrcpygui.util.MediaFileNames;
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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs the bundled adb (always by absolute path, never via PATH). Blocking: call off the FX thread.
 * Every method throws {@link AdbException} with a user-readable message on failure.
 */
public final class AdbService {

    public static final int DEFAULT_PORT = 5555;
    static final Duration TIMEOUT = Duration.ofSeconds(6);
    // getprop runs inside each watcher poll, so a hung phone shell must not stall the list for long.
    static final Duration DETAILS_TIMEOUT = Duration.ofSeconds(2);
    // adb connect to an unreachable IP waits for the TCP timeout, which is longer than a normal call.
    static final Duration NETWORK_TIMEOUT = Duration.ofSeconds(20);

    static final Duration KEY_TIMEOUT = Duration.ofSeconds(5);
    // A full-resolution PNG can take a few seconds to encode on slow phones, and longer over Wi-Fi.
    static final Duration SCREENSHOT_TIMEOUT = Duration.ofSeconds(15);
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n'};

    static final String CONFLICT_FIX = "Another adb version is running (often Android Studio's SDK adb), so the two "
            + "adb servers keep replacing each other. Close Android Studio and other adb tools, then press Refresh.";

    private static final Pattern ROUTE = Pattern.compile("\\bdev (\\S+).*?\\bsrc (\\d{1,3}(?:\\.\\d{1,3}){3})");
    private static final Pattern MOBILE_DATA_DEV = Pattern.compile("rmnet.*|ccmni.*|v4-.*|lo|dummy.*");
    private static final Pattern HOST_PORT = Pattern.compile("[^\\s:]+(:\\d{1,5})?|\\[[0-9a-fA-F:]+](:\\d{1,5})?");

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
        String out = run("Connect " + hostPort, NETWORK_TIMEOUT, "connect", hostPort).strip();
        // "connected to X" and "already connected to X" succeed; "failed/cannot/unable to connect" don't.
        if (!out.toLowerCase(Locale.ROOT).contains("connected to")) {
            throw new AdbException("Could not connect to " + hostPort + ": " + firstLine(out)
                    + ". Check the phone is on the same Wi-Fi and TCP/IP is enabled.");
        }
        return out;
    }

    /**
     * {@code adb pair <host:port> <code>} for Android 11+ Wireless debugging. Once paired, adb reconnects to the
     * phone by itself (mDNS) whenever Wireless debugging is on. Success is read from the message, like connect.
     */
    public String pair(String hostPort, String code) {
        String out = run("Pair with " + hostPort, NETWORK_TIMEOUT, "pair", hostPort, code).strip();
        if (!out.toLowerCase(Locale.ROOT).contains("successfully paired")) {
            throw new AdbException("Could not pair with " + hostPort + ": " + firstLine(out)
                    + ". Check the code and the pairing address on the phone's \"Pair device with pairing code\" "
                    + "screen; they change each time it opens.");
        }
        return out;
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
    static boolean isVersionConflict(String output) {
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
