package com.flynnxchh.scrcpygui.settings;

import com.flynnxchh.scrcpygui.util.ToolPaths;
import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Properties;

/** Global settings, stored as {@code config.properties} in {@code %APPDATA%\ScrcpyGUI} (CLAUDE.md §6). */
public final class AppConfig {

    private static final System.Logger LOG = System.getLogger(AppConfig.class.getName());

    private final Path file;

    private Optional<Path> scrcpyDir = Optional.empty();
    private Optional<Path> adbOverride = Optional.empty();
    private Optional<Path> recordDir = Optional.empty();
    private Optional<Path> screenshotDir = Optional.empty();
    private Theme theme = Theme.LIGHT;

    public AppConfig(Path baseDir) {
        this.file = baseDir.resolve("config.properties");
    }

    /** Config for the current Windows user: {@code %APPDATA%\ScrcpyGUI}, or {@code ~/ScrcpyGUI} without APPDATA. */
    public static AppConfig forUser() {
        String appData = System.getenv("APPDATA");
        Path base = appData != null ? Path.of(appData) : Path.of(System.getProperty("user.home"));
        return new AppConfig(base.resolve("ScrcpyGUI"));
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
            theme = Theme.valueOf(p.getProperty("theme", Theme.LIGHT.name()));
        } catch (IOException | RuntimeException e) {
            // Malformed unicode escape, invalid path, unknown theme, unreadable file: start clean rather than crash.
            LOG.log(System.Logger.Level.WARNING, "Ignoring unreadable config " + file + ": " + e);
            scrcpyDir = adbOverride = recordDir = screenshotDir = Optional.empty();
            theme = Theme.LIGHT;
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
        try {
            Files.createDirectories(file.getParent());
            try (Writer w = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                p.store(w, "scrcpy GUI settings");
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot save " + file, e);
        }
    }

    /** The adb to run: the troubleshooting override if set, else the one bundled with scrcpy (§3). */
    public Path effectiveAdb(ToolPaths.Resolved resolved) {
        return adbOverride.orElse(resolved.adb());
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
}
