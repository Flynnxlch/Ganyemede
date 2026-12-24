package com.flynnxchh.scrcpygui.settings;

import com.flynnxchh.scrcpygui.scrcpy.ScrcpyOptions;
import com.flynnxchh.scrcpygui.util.Os;
import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

/** Global settings, stored as {@code config.properties} in the {@link #dirFor settings folder} (CLAUDE.md §6). */
public final class AppConfig {

    private static final System.Logger LOG = System.getLogger(AppConfig.class.getName());

    private final Path file;

    private Optional<Path> scrcpyDir = Optional.empty();
    private Optional<Path> adbOverride = Optional.empty();
    private Optional<Path> recordDir = Optional.empty();
    private Optional<Path> screenshotDir = Optional.empty();
    private Theme theme = Theme.DARK;
    private boolean reducedMotion;
    private boolean perfMonitorEnabled = true;
    private boolean wifiAutoReconnect;
    private ScrcpyOptions shared = ScrcpyOptions.defaults();
    // host:port → the phone's serial ("" = not known yet), oldest first
    private final LinkedHashMap<String, String> wifiAddresses = new LinkedHashMap<>();

    public AppConfig(Path baseDir) {
        this.file = baseDir.resolve("config.properties");
    }

    /** Config for the current user, in {@link #dirFor}. */
    public static AppConfig forUser() {
        return new AppConfig(dirFor(Os.current(), System.getenv(), Path.of(System.getProperty("user.home"))));
    }

    /**
     * Windows: {@code %APPDATA%\ScrcpyGUI}, or {@code ~/ScrcpyGUI} without APPDATA. Linux:
     * {@code $XDG_CONFIG_HOME/ScrcpyGUI}, or {@code ~/.config/ScrcpyGUI} if it's unset or relative (XDG spec).
     */
    static Path dirFor(Os os, Map<String, String> env, Path home) {
        Path base;
        if (os == Os.WINDOWS) {
            base = env.containsKey("APPDATA") ? Path.of(env.get("APPDATA")) : home;
        } else {
            Path xdg = Path.of(env.getOrDefault("XDG_CONFIG_HOME", ""));
            base = xdg.isAbsolute() ? xdg : home.resolve(".config");
        }
        return base.resolve("ScrcpyGUI");
    }

    /** Reads the file. A missing or unreadable file leaves the defaults in place; it never throws. */
    public AppConfig load() {
        if (!Files.exists(file)) {
            return this;
        }
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            Properties p = new Properties();
            p.load(r);
            scrcpyDir = path(p, "scrcpyDir");
            adbOverride = path(p, "adbOverride");
            recordDir = path(p, "recordDir");
            screenshotDir = path(p, "screenshotDir");
            theme = Theme.valueOf(p.getProperty("theme", Theme.DARK.name()));
            reducedMotion = Boolean.parseBoolean(p.getProperty("reducedMotion"));
            perfMonitorEnabled = Boolean.parseBoolean(p.getProperty("perfMonitor", "true"));
            wifiAutoReconnect = Boolean.parseBoolean(p.getProperty("wifi.autoReconnect"));
            shared = SettingsStore.readShared(p);
            wifiAddresses.clear();
            Arrays.stream(p.getProperty("wifi.addresses", "").split(","))
                    .map(String::strip).filter(a -> !a.isEmpty()).forEach(a -> {
                        int eq = a.indexOf('='); // "host:port=serial"; older files have no serial
                        wifiAddresses.put(eq < 0 ? a : a.substring(0, eq), eq < 0 ? "" : a.substring(eq + 1));
                    });
        } catch (IOException | RuntimeException e) {
            // Malformed unicode escape, invalid path, unknown theme, unreadable file: start clean rather than crash.
            LOG.log(System.Logger.Level.WARNING, "Ignoring unreadable config " + file + ": " + e);
            scrcpyDir = adbOverride = recordDir = screenshotDir = Optional.empty();
            theme = Theme.DARK;
            reducedMotion = false;
            perfMonitorEnabled = true;
            wifiAutoReconnect = false;
            shared = ScrcpyOptions.defaults();
            wifiAddresses.clear();
        }
        return this;
    }

    /** Writes the file as UTF-8, creating the folder if needed. */
    public void save() {
        Properties p = new Properties();
        scrcpyDir.ifPresent(v -> p.setProperty("scrcpyDir", v.toString()));
        adbOverride.ifPresent(v -> p.setProperty("adbOverride", v.toString()));
        recordDir.ifPresent(v -> p.setProperty("recordDir", v.toString()));
        screenshotDir.ifPresent(v -> p.setProperty("screenshotDir", v.toString()));
        p.setProperty("theme", theme.name());
        p.setProperty("reducedMotion", Boolean.toString(reducedMotion));
        p.setProperty("perfMonitor", Boolean.toString(perfMonitorEnabled));
        p.setProperty("wifi.autoReconnect", Boolean.toString(wifiAutoReconnect));
        SettingsStore.writeShared(p, shared);
        if (!wifiAddresses.isEmpty()) {
            p.setProperty("wifi.addresses", String.join(",", wifiAddresses.entrySet().stream()
                    .map(e -> e.getValue().isEmpty() ? e.getKey() : e.getKey() + "=" + e.getValue()).toList()));
        }
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                p.store(w, "scrcpy GUI settings");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save " + file, e);
        }
    }

    /** The adb to run: the troubleshooting override if set, else the one found with scrcpy (§3). */
    public Path effectiveAdb(ToolPaths.Resolved resolved) {
        return adbOverride.orElse(resolved.adb());
    }

    /** Where recordings go: the chosen folder, else {@code ~\Videos\ScrcpyGUI}. */
    public Path effectiveRecordDir() {
        return recordDir.orElse(defaultRecordDir());
    }

    public static Path defaultRecordDir() {
        return Path.of(System.getProperty("user.home"), "Videos", "ScrcpyGUI");
    }

    /** Where screenshots go: the chosen folder, else {@code ~\Pictures\ScrcpyGUI}. */
    public Path effectiveScreenshotDir() {
        return screenshotDir.orElse(defaultScreenshotDir());
    }

    public static Path defaultScreenshotDir() {
        return Path.of(System.getProperty("user.home"), "Pictures", "ScrcpyGUI");
    }

    private static Optional<Path> path(Properties p, String key) {
        String v = p.getProperty(key, "").trim();
        return v.isEmpty() ? Optional.empty() : Optional.of(Path.of(v));
    }

    public Path file() { return file; }
    public Optional<Path> scrcpyDir() { return scrcpyDir; }
    public void scrcpyDir(Path v) { scrcpyDir = Optional.ofNullable(v); }
    public Optional<Path> adbOverride() { return adbOverride; }
    public void adbOverride(Path v) { adbOverride = Optional.ofNullable(v); }
    public Optional<Path> recordDir() { return recordDir; }
    public void recordDir(Path v) { recordDir = Optional.ofNullable(v); }
    public Optional<Path> screenshotDir() { return screenshotDir; }
    public void screenshotDir(Path v) { screenshotDir = Optional.ofNullable(v); }
    public Theme theme() { return theme; }
    public void theme(Theme v) { theme = v; }
    /** Turns every animation off (opt-in). */
    public boolean reducedMotion() { return reducedMotion; }
    public void reducedMotion(boolean v) { reducedMotion = v; }
    /** Read frame rate, CPU, memory, network and battery while mirroring. */
    public boolean perfMonitorEnabled() { return perfMonitorEnabled; }
    public void perfMonitorEnabled(boolean v) { perfMonitorEnabled = v; }
    /** Input and Recording, the same for every device; its other fields mean nothing. */
    public ScrcpyOptions shared() { return shared; }
    public void shared(ScrcpyOptions v) { shared = v; }
    /** Reconnect the saved Wi-Fi addresses at startup (opt-in). */
    public boolean wifiAutoReconnect() { return wifiAutoReconnect; }
    public void wifiAutoReconnect(boolean v) { wifiAutoReconnect = v; }
    /** Wi-Fi addresses that connected successfully and weren't disconnected by the user. */
    public List<String> wifiAddresses() { return List.copyOf(wifiAddresses.keySet()); }
    /** The serial of the phone last seen at {@code hostPort}; empty if not known. */
    public String wifiSerial(String hostPort) { return wifiAddresses.getOrDefault(hostPort, ""); }
    /** An empty {@code serial} keeps the one already known. */
    public void rememberWifiAddress(String hostPort, String serial) {
        wifiAddresses.merge(hostPort, serial, (old, now) -> now.isEmpty() ? old : now);
    }
    public void forgetWifiAddress(String hostPort) { wifiAddresses.remove(hostPort); }
}
