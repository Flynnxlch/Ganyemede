package com.flynnxchh.scrcpygui.settings;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.AudioSource;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CameraFacing;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.CaptureOrientation;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.GamepadMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.KeyboardMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.MouseMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.RecordFormat;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.TextInputMode;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoCodec;
import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions.VideoSource;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HexFormat;
import java.util.OptionalInt;
import java.util.Properties;
import java.util.function.Function;

/**
 * Last-used settings per device serial (CLAUDE.md §10), one {@code devices/<hex>.properties} file each, under the
 * same folder as {@link AppConfig}. Input and Recording are shared by all devices, so they're in the AppConfig file.
 * Never throws on read: a bad value falls back to that field's default.
 */
public final class SettingsStore {

    private static final System.Logger LOG = System.getLogger(SettingsStore.class.getName());

    /** What was saved for one device. */
    public record Saved(ScrcpyOptions options, Preset preset) {
        public static final Saved DEFAULTS = new Saved(ScrcpyOptions.defaults(), Preset.CUSTOM);
    }

    private final Path dir;

    public SettingsStore(Path baseDir) {
        this.dir = baseDir.resolve("devices");
    }

    /**
     * Hex of the serial's UTF-8 bytes: always a legal Windows name (Wi-Fi serials have {@code :} and {@code []}),
     * and two serials differing only in letter case can't share a file on a case-insensitive disk.
     */
    static String fileName(String serial) {
        return HexFormat.of().formatHex(serial.getBytes(StandardCharsets.UTF_8)) + ".properties";
    }

    Path file(String serial) {
        return dir.resolve(fileName(serial));
    }

    /** The saved settings (the shared ones at their defaults), or {@link Saved#DEFAULTS} when there's no file or it can't be read. */
    public Saved load(String serial) {
        Path f = file(serial);
        if (!Files.exists(f)) {
            return Saved.DEFAULTS;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Ignoring unreadable device settings " + f + ": " + e);
            return Saved.DEFAULTS;
        }
        ScrcpyOptions d = ScrcpyOptions.defaults();
        ScrcpyOptions.Builder b = d.toBuilder()
                .maxSize(num(p, "maxSize", d.maxSize()))
                .maxFps(num(p, "maxFps", d.maxFps()))
                .videoBitRateM(num(p, "videoBitRateM", d.videoBitRateM()))
                .videoCodec(get(p, "videoCodec", VideoCodec::valueOf, d.videoCodec()))
                .videoEncoder(p.getProperty("videoEncoder"))
                .videoSource(get(p, "videoSource", VideoSource::valueOf, d.videoSource()))
                .displayId(num(p, "displayId", d.displayId()))
                .orientation(get(p, "orientation", CaptureOrientation::valueOf, d.orientation()),
                        bool(p, "orientationLock", d.orientationLock()))
                .audioEnabled(bool(p, "audioEnabled", d.audioEnabled()))
                .audioSource(get(p, "audioSource", AudioSource::valueOf, d.audioSource()))
                .audioCodec(get(p, "audioCodec", AudioCodec::valueOf, d.audioCodec()))
                .audioBitRateK(num(p, "audioBitRateK", d.audioBitRateK()))
                .control(bool(p, "control", d.control()))
                .stayAwake(bool(p, "stayAwake", d.stayAwake()))
                .showTouches(bool(p, "showTouches", d.showTouches()))
                .turnScreenOff(bool(p, "turnScreenOff", d.turnScreenOff()))
                .powerOffOnClose(bool(p, "powerOffOnClose", d.powerOffOnClose()))
                .alwaysOnTop(bool(p, "alwaysOnTop", d.alwaysOnTop()))
                .fullscreen(bool(p, "fullscreen", d.fullscreen()))
                .borderless(bool(p, "borderless", d.borderless()))
                .windowPosition(optNum(p, "windowX"), optNum(p, "windowY"))
                .windowSize(num(p, "windowWidth", d.windowWidth()), num(p, "windowHeight", d.windowHeight()))
                .cameraFacing(get(p, "cameraFacing", CameraFacing::valueOf, null))
                .cameraSize(p.getProperty("cameraSize"))
                .cameraFps(num(p, "cameraFps", d.cameraFps()));
        return new Saved(b.build(), get(p, "preset", Preset::valueOf, Preset.CUSTOM));
    }

    /** Writes the device's file (UTF-8), creating the folder. The record file is per-session, so it isn't saved. */
    public void save(String serial, ScrcpyOptions o, Preset preset) {
        Properties p = new Properties();
        p.setProperty("serial", serial); // so a person can tell which file is which phone
        p.setProperty("preset", preset.name());
        p.setProperty("maxSize", Integer.toString(o.maxSize()));
        p.setProperty("maxFps", Integer.toString(o.maxFps()));
        p.setProperty("videoBitRateM", Integer.toString(o.videoBitRateM()));
        p.setProperty("videoCodec", o.videoCodec().name());
        o.videoEncoder().ifPresent(v -> p.setProperty("videoEncoder", v));
        p.setProperty("videoSource", o.videoSource().name());
        p.setProperty("displayId", Integer.toString(o.displayId()));
        p.setProperty("orientation", o.orientation().name());
        p.setProperty("orientationLock", Boolean.toString(o.orientationLock()));
        p.setProperty("audioEnabled", Boolean.toString(o.audioEnabled()));
        p.setProperty("audioSource", o.audioSource().name());
        p.setProperty("audioCodec", o.audioCodec().name());
        p.setProperty("audioBitRateK", Integer.toString(o.audioBitRateK()));
        p.setProperty("control", Boolean.toString(o.control()));
        p.setProperty("stayAwake", Boolean.toString(o.stayAwake()));
        p.setProperty("showTouches", Boolean.toString(o.showTouches()));
        p.setProperty("turnScreenOff", Boolean.toString(o.turnScreenOff()));
        p.setProperty("powerOffOnClose", Boolean.toString(o.powerOffOnClose()));
        p.setProperty("alwaysOnTop", Boolean.toString(o.alwaysOnTop()));
        p.setProperty("fullscreen", Boolean.toString(o.fullscreen()));
        p.setProperty("borderless", Boolean.toString(o.borderless()));
        o.windowX().ifPresent(v -> p.setProperty("windowX", Integer.toString(v)));
        o.windowY().ifPresent(v -> p.setProperty("windowY", Integer.toString(v)));
        p.setProperty("windowWidth", Integer.toString(o.windowWidth()));
        p.setProperty("windowHeight", Integer.toString(o.windowHeight()));
        o.cameraFacing().ifPresent(v -> p.setProperty("cameraFacing", v.name()));
        o.cameraSize().ifPresent(v -> p.setProperty("cameraSize", v));
        p.setProperty("cameraFps", Integer.toString(o.cameraFps()));
        Path f = file(serial);
        try {
            Files.createDirectories(dir);
            try (Writer w = Files.newBufferedWriter(f, StandardCharsets.UTF_8)) {
                p.store(w, "scrcpy GUI settings for one device");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save " + f, e);
        }
    }

    /** The settings all devices share, everything else at its default. */
    static ScrcpyOptions readShared(Properties p) {
        ScrcpyOptions d = ScrcpyOptions.defaults();
        return d.toBuilder()
                .record(null, get(p, "recordFormat", RecordFormat::valueOf, d.recordFormat()),
                        bool(p, "recordWithoutWindow", d.recordWithoutWindow()))
                .keyboard(get(p, "keyboard", KeyboardMode::valueOf, d.keyboard()))
                .mouse(get(p, "mouse", MouseMode::valueOf, d.mouse()))
                .gamepad(get(p, "gamepad", GamepadMode::valueOf, d.gamepad()))
                .textInput(get(p, "textInput", TextInputMode::valueOf, d.textInput()))
                .clipboardAutosync(bool(p, "clipboardAutosync", d.clipboardAutosync()))
                .legacyPaste(bool(p, "legacyPaste", d.legacyPaste())).build();
    }

    static void writeShared(Properties p, ScrcpyOptions o) {
        p.setProperty("recordFormat", o.recordFormat().name());
        p.setProperty("recordWithoutWindow", Boolean.toString(o.recordWithoutWindow()));
        p.setProperty("keyboard", o.keyboard().name());
        p.setProperty("mouse", o.mouse().name());
        p.setProperty("gamepad", o.gamepad().name());
        p.setProperty("textInput", o.textInput().name());
        p.setProperty("clipboardAutosync", Boolean.toString(o.clipboardAutosync()));
        p.setProperty("legacyPaste", Boolean.toString(o.legacyPaste()));
    }

    private static <T> T get(Properties p, String key, Function<String, T> parse, T fallback) {
        String v = p.getProperty(key);
        if (v == null) {
            return fallback;
        }
        try {
            return parse.apply(v.strip());
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "Bad device setting " + key + "=" + v + "; using the default.");
            return fallback;
        }
    }

    private static int num(Properties p, String key, int fallback) {
        return get(p, key, Integer::parseInt, fallback);
    }

    private static boolean bool(Properties p, String key, boolean fallback) {
        return get(p, key, Boolean::parseBoolean, fallback);
    }

    private static OptionalInt optNum(Properties p, String key) {
        Integer v = get(p, key, Integer::valueOf, null);
        return v == null ? OptionalInt.empty() : OptionalInt.of(v);
    }
}
