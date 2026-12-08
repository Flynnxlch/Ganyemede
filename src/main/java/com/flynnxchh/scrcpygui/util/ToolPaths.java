package com.flynnxchh.scrcpygui.util;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Finds the scrcpy folder (the one containing scrcpy.exe) using the CLAUDE.md §2 search order,
 * and reports which companion files of the 5.0.1 release are missing from it.
 */
public final class ToolPaths {

    /** Fixed-name files that must sit next to scrcpy.exe. */
    static final List<String> REQUIRED_FILES = List.of(
            "scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll", "libusb-1.0.dll");

    /** FFmpeg DLLs carry a version suffix (e.g. avcodec-63.dll), so match by prefix. */
    static final List<String> REQUIRED_DLL_PREFIXES = List.of("avcodec-", "avformat-", "avutil-", "swresample-");

    private ToolPaths() {
    }

    /** A located scrcpy folder; {@code missingFiles} is empty when the extraction is complete. */
    public record Resolved(Path scrcpyDir, List<String> missingFiles) {
        public Path scrcpyExe() {
            return scrcpyDir.resolve("scrcpy.exe");
        }

        /** The bundled adb, the only adb the app uses (§3). */
        public Path adb() {
            return scrcpyDir.resolve("adb.exe");
        }

        public boolean isComplete() {
            return missingFiles.isEmpty();
        }
    }

    /**
     * Searches (1) the configured folder, (2) {@code <appDir>/Drop}, (3) {@code <workingDir>/Drop}.
     * In each, scrcpy.exe is looked for directly, then one subfolder down. The first hit wins,
     * even if incomplete, so a partial extraction is reported instead of silently skipped.
     *
     * @return empty if no candidate contains scrcpy.exe (caller shows the Drop/README.md dialog)
     */
    public static Optional<Resolved> resolve(Optional<Path> configured, Path appDir, Path workingDir) {
        List<Path> roots = new ArrayList<>();
        configured.ifPresent(roots::add);
        roots.add(appDir.resolve("Drop"));
        roots.add(workingDir.resolve("Drop"));
        return roots.stream().map(ToolPaths::inFolder).flatMap(Optional::stream).findFirst();
    }

    /** Looks only in {@code root} (directly, then one subfolder down); used to validate a folder the user picked. */
    public static Optional<Resolved> inFolder(Path root) {
        return findScrcpyDir(root).map(dir -> new Resolved(dir, missingFiles(dir)));
    }

    /** Folder of the running executable: the app's .exe when packaged, java.exe's bin/ in development. */
    public static Path runningAppDir() {
        return ProcessHandle.current().info().command()
                .map(cmd -> Path.of(cmd).toAbsolutePath().getParent())
                .orElse(Path.of("").toAbsolutePath());
    }

    static Optional<Path> findScrcpyDir(Path root) {
        if (!Files.isDirectory(root)) {
            return Optional.empty();
        }
        if (Files.isRegularFile(root.resolve("scrcpy.exe"))) {
            return Optional.of(root);
        }
        // shortcut: with several extracted releases side by side, the alphabetically first wins; README says keep one.
        try (Stream<Path> children = Files.list(root)) {
            return children.filter(Files::isDirectory)
                    .sorted()
                    .filter(d -> Files.isRegularFile(d.resolve("scrcpy.exe")))
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty(); // a folder we may not read (e.g. access denied) counts as "scrcpy not found"
        }
    }

    static List<String> missingFiles(Path dir) {
        List<String> missing = new ArrayList<>();
        for (String name : REQUIRED_FILES) {
            if (!Files.isRegularFile(dir.resolve(name))) {
                missing.add(name);
            }
        }
        List<String> present;
        try (Stream<Path> files = Files.list(dir)) {
            present = files.map(p -> p.getFileName().toString()).toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + dir, e);
        }
        for (String prefix : REQUIRED_DLL_PREFIXES) {
            if (present.stream().noneMatch(f -> f.startsWith(prefix) && f.endsWith(".dll"))) {
                missing.add(prefix + "*.dll");
            }
        }
        return missing;
    }
}
