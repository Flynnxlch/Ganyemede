package com.flynnxchh.scrcpygui.scrcpy;

import com.flynnxchh.scrcpygui.adb.Device;
import com.flynnxchh.scrcpygui.adb.DeviceState;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities.Camera;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities.Display;
import com.flynnxchh.scrcpygui.scrcpy.DeviceCapabilities.Encoder;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.util.LogSink;
import com.flynnxchh.scrcpygui.util.ProcessResult;
import com.flynnxchh.scrcpygui.util.ProcessRunner;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Asks scrcpy what a device offers ({@code --list-encoders/displays/cameras/camera-sizes}) and caches it per serial
 * (CLAUDE.md §10). Blocking: call off the FX thread.
 */
public final class CapabilitiesService {

    static final Duration TIMEOUT = Duration.ofSeconds(10);

    private static final Pattern ENCODER =
            Pattern.compile("--video-codec=(\\S+)\\s+--video-encoder=(?:'([^']*)'|(\\S+))");
    private static final Pattern DISPLAY = Pattern.compile("--display-id=(\\d+)\\s*(?:\\(([^)]*)\\))?");
    private static final Pattern CAMERA =
            Pattern.compile("--camera-id=(\\S+)\\s*\\(\\s*([\\w-]+)\\s*,\\s*(\\d+x\\d+)");
    private static final Pattern SIZE_LINE = Pattern.compile("^\\s*-\\s*(\\d+x\\d+)\\s*$");

    private final ProcessRunner runner;
    private final ToolPaths.Resolved tools;
    private final Map<String, String> env;
    private final LogSink log;
    private final Map<String, DeviceCapabilities> cache = new ConcurrentHashMap<>();

    /** @param adb passed as the absolute {@code ADB} env var, like every scrcpy launch (§8) */
    public CapabilitiesService(ProcessRunner runner, ToolPaths.Resolved tools, Path adb, LogSink log) {
        this.runner = runner;
        this.tools = tools;
        this.env = Map.of("ADB", adb.toAbsolutePath().toString());
        this.log = log;
    }

    /** Cached result, if this serial was queried already. Doesn't block. */
    public Optional<DeviceCapabilities> cached(String serial) {
        return Optional.ofNullable(cache.get(serial));
    }

    /** Cached result, or queries the device once. Devices not in {@code device} state get EMPTY, uncached. */
    public DeviceCapabilities get(Device d) {
        DeviceCapabilities c = cache.get(d.serial());
        return c != null ? c : refresh(d);
    }

    /** Queries the device again and replaces the cache entry. */
    public DeviceCapabilities refresh(Device d) {
        if (d.state() != DeviceState.DEVICE) {
            return DeviceCapabilities.EMPTY;
        }
        List<Encoder> encoders = parseEncoders(list(d, "--list-encoders"));
        List<Display> displays = parseDisplays(list(d, "--list-displays"));
        List<Camera> cameras = List.of();
        Map<String, List<String>> sizes = Map.of();
        if (DeviceCapabilities.cameraAllowed(d.sdkInt())) { // saves two slow calls on older phones
            cameras = parseCameras(list(d, "--list-cameras"));
            sizes = parseCameraSizes(list(d, "--list-camera-sizes"));
        }
        DeviceCapabilities c = new DeviceCapabilities(encoders, displays, cameras, sizes);
        cache.put(d.serial(), c);
        log.info("Capabilities of " + d.displayName() + ": " + encoders.size() + " video encoders, "
                + displays.size() + " displays, " + cameras.size() + " cameras.");
        return c;
    }

    public void evict(String serial) {
        cache.remove(serial);
    }

    /** Output of one list command, or "" after logging a warning. */
    private String list(Device d, String flag) {
        List<String> cmd = List.of(tools.scrcpyExe().toString(), "--serial=" + d.serial(), flag);
        ProcessResult r = runner.run(cmd, tools.scrcpyDir(), env, TIMEOUT);
        if (r.timedOut() || r.exitCode() != 0) {
            log.warn("scrcpy " + flag + " failed for " + d.serial()
                    + (r.timedOut() ? " (timed out)" : " (exit " + r.exitCode() + ")") + "; using defaults.");
            return "";
        }
        return r.stdout() + "\n" + r.stderr(); // scrcpy prints the lists through its logger
    }

    static List<Encoder> parseEncoders(String out) {
        List<Encoder> list = new ArrayList<>();
        Matcher m = ENCODER.matcher(out);
        while (m.find()) {
            Optional<VideoCodec> codec = codec(m.group(1));
            String name = m.group(2) != null ? m.group(2) : m.group(3);
            codec.ifPresent(c -> list.add(new Encoder(c, name))); // vp8/vp9 aren't offered by the GUI (§10)
        }
        return list;
    }

    static List<Display> parseDisplays(String out) {
        List<Display> list = new ArrayList<>();
        Matcher m = DISPLAY.matcher(out);
        while (m.find()) {
            list.add(new Display(Integer.parseInt(m.group(1)), Optional.ofNullable(m.group(2)).map(String::strip)));
        }
        return list;
    }

    static List<Camera> parseCameras(String out) {
        List<Camera> list = new ArrayList<>();
        Matcher m = CAMERA.matcher(out);
        while (m.find()) {
            list.add(new Camera(m.group(1), m.group(2), m.group(3)));
        }
        return list;
    }

    /** Sizes listed under each camera line; the "High speed capture" sizes need another flag, so they're skipped. */
    static Map<String, List<String>> parseCameraSizes(String out) {
        Map<String, List<String>> map = new LinkedHashMap<>();
        String camera = null;
        boolean highSpeed = false;
        for (String line : out.split("\\R")) {
            Matcher cam = CAMERA.matcher(line);
            if (cam.find()) {
                camera = cam.group(1);
                highSpeed = false;
                map.put(camera, new ArrayList<>());
            } else if (line.toLowerCase(Locale.ROOT).contains("high speed")) {
                highSpeed = true;
            } else if (camera != null && !highSpeed) {
                Matcher size = SIZE_LINE.matcher(line);
                if (size.find()) {
                    map.get(camera).add(size.group(1));
                }
            }
        }
        map.replaceAll((k, v) -> List.copyOf(v));
        return map;
    }

    private static Optional<VideoCodec> codec(String flag) {
        for (VideoCodec c : VideoCodec.values()) {
            if (c.flag().equals(flag)) {
                return Optional.of(c);
            }
        }
        return Optional.empty();
    }
}
