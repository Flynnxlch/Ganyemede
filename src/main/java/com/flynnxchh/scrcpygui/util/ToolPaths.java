package com.flynnxchh.scrcpygui.util;

import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Finds scrcpy and adb using the CLAUDE.md §2 search order, and reports which companion files of the release are
 * missing next to scrcpy.
 *
 * @param appDir   folder of the running program; its {@code Drop/} is searched first (native bundle)
 * @param pathDirs the folders on the system PATH
 */
public record ToolPaths(Os os, Path appDir, Path workingDir, List<Path> pathDirs) {

    /** Fixed-name files that must sit next to scrcpy.exe. */
    static final List<String> REQUIRED_FILES = List.of(
            "scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll", "libusb-1.0.dll");

    /** FFmpeg DLLs carry a version suffix (e.g. avcodec-63.dll), so match by prefix. */
    static final List<String> REQUIRED_DLL_PREFIXES = List.of("avcodec-", "avformat-", "avutil-", "swresample-");

    /** The chosen scrcpy and adb; {@code missingFiles} is empty when the extraction is complete. */
    public record Resolved(Path scrcpyExe, Path adb, List<String> missingFiles) {
        public Path scrcpyDir() {
            return scrcpyExe.getParent();
        }

        public boolean isComplete() {
            return missingFiles.isEmpty();
        }
    }

    public static ToolPaths forThisPc() {
        return new ToolPaths(Os.current(), runningAppDir(), Path.of("").toAbsolutePath(),
                pathDirs(System.getenv("PATH")));
    }

    /**
     * Searches (1) the configured folder, (2) {@code <appDir>/Drop}, (3) {@code <workingDir>/Drop}, (4) the PATH.
     * In the first three, scrcpy is looked for directly, then one subfolder down. The first hit wins, even if
     * incomplete, so a partial extraction is reported instead of silently skipped.
     *
     * @return empty if scrcpy is nowhere (caller shows the Drop/README.md dialog)
     */
    public Optional<Resolved> resolve(Optional<Path> configured) {
        return Stream.concat(configured.stream(), dropDirs()).map(this::inFolder).flatMap(Optional::stream).findFirst()
                .or(() -> onPath("scrcpy").map(exe -> resolved(exe, true)));
    }

    /** Looks for scrcpy only in {@code root} (directly, then one subfolder down); validates a folder the user picked. */
    public Optional<Resolved> inFolder(Path root) {
        // A folder on the PATH, e.g. /usr/bin, holds a package install: its other files live elsewhere.
        return find(root, "scrcpy").map(exe -> resolved(exe, os == Os.LINUX && pathDirs.contains(exe.getParent())));
    }

    private Resolved resolved(Path scrcpy, boolean packageInstall) {
        Path beside = scrcpy.resolveSibling(os.exe("adb"));
        Optional<Path> adb = Optional.of(beside).filter(Files::isRegularFile)
                .or(() -> dropDirs().map(d -> find(d, "adb")).flatMap(Optional::stream).findFirst())
                .or(() -> onPath("adb"));
        List<String> missing = packageInstall ? new ArrayList<>() : missingFiles(scrcpy.getParent());
        if (adb.isEmpty() && !missing.contains(os.exe("adb"))) {
            missing.add(os.exe("adb"));
        }
        return new Resolved(scrcpy, adb.orElse(beside), missing);
    }

    private Stream<Path> dropDirs() {
        return Stream.of(appDir, workingDir).map(d -> d.resolve("Drop"));
    }

    private Optional<Path> onPath(String program) {
        return pathDirs.stream().map(d -> d.resolve(os.exe(program)))
                .filter(p -> Files.isRegularFile(p) && Files.isExecutable(p)).findFirst();
    }

    /** Folder of the running executable: the app's .exe when packaged, java's bin/ in development. */
    public static Path runningAppDir() {
        return ProcessHandle.current().info().command()
                .map(cmd -> Path.of(cmd).toAbsolutePath().getParent())
                .orElse(Path.of("").toAbsolutePath());
    }

    /** Splits a PATH value, skipping entries that aren't absolute folders. */
    static List<Path> pathDirs(String path) {
        List<Path> dirs = new ArrayList<>();
        for (String entry : (path == null ? "" : path).split(File.pathSeparator)) {
            try {
                Path dir = Path.of(entry.replace("\"", "").strip()); // Windows allows quoted entries
                if (dir.isAbsolute()) {
                    dirs.add(dir);
                }
            } catch (InvalidPathException ignored) {
                // a broken PATH entry can't hold a tool
            }
        }
        return dirs;
    }

    private Optional<Path> find(Path root, String program) {
        String name = os.exe(program);
        if (!Files.isDirectory(root)) {
            return Optional.empty();
        }
        if (Files.isRegularFile(root.resolve(name))) {
            return Optional.of(root.resolve(name));
        }
        // shortcut: with several extracted releases side by side, the alphabetically first wins; README says keep one.
        try (Stream<Path> children = Files.list(root)) {
            return children.filter(Files::isDirectory)
                    .sorted()
                    .map(d -> d.resolve(name))
                    .filter(Files::isRegularFile)
                    .findFirst();
        } catch (IOException e) {
            return Optional.empty(); // a folder we may not read (e.g. access denied) counts as "not found"
        }
    }

    List<String> missingFiles(Path dir) {
        List<String> missing = new ArrayList<>();
        for (String name : os == Os.WINDOWS ? REQUIRED_FILES : List.of("scrcpy-server")) {
            if (!Files.isRegularFile(dir.resolve(name))) {
                missing.add(name);
            }
        }
        if (os != Os.WINDOWS) {
            return missing; // the Linux build has its libraries built in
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
