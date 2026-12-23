package com.flynnxchh.scrcpygui.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ToolPathsTest {

    private static final List<String> FULL_RELEASE = List.of(
            "scrcpy.exe", "scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll",
            "avcodec-63.dll", "avformat-63.dll", "avutil-61.dll", "swresample-7.dll", "libusb-1.0.dll",
            "LICENSE.txt");

    @TempDir
    Path tmp;

    private static final List<String> LINUX_RELEASE = List.of("scrcpy", "adb", "scrcpy-server", "LICENSE");

    private ToolPaths paths(Os os) {
        return new ToolPaths(os, tmp.resolve("app"), tmp.resolve("work"), List.of(tmp.resolve("empty"), tmp.resolve("bin")));
    }

    private Path release(Path dir, List<String> files) throws IOException {
        Files.createDirectories(dir);
        for (String f : files) {
            Files.createFile(dir.resolve(f));
        }
        return dir;
    }

    @Test
    void layoutA_filesDirectlyInDrop() throws IOException {
        Path drop = release(tmp.resolve("work/Drop"), FULL_RELEASE);

        var r = paths(Os.WINDOWS).resolve(Optional.empty()).orElseThrow();

        assertEquals(drop, r.scrcpyDir());
        assertTrue(r.isComplete(), () -> "missing: " + r.missingFiles());
        assertEquals(drop.resolve("adb.exe"), r.adb());
    }

    @Test
    void layoutB_releaseFolderInsideDrop() throws IOException {
        Path dir = release(tmp.resolve("work/Drop/scrcpy-win64-v5.0.1"), FULL_RELEASE);
        Files.createFile(tmp.resolve("work/Drop/README.md"));

        var r = paths(Os.WINDOWS).resolve(Optional.empty()).orElseThrow();

        assertEquals(dir, r.scrcpyDir());
        assertTrue(r.isComplete());
    }

    @Test
    void searchOrder_configuredThenAppDirThenWorkingDir() throws IOException {
        Path configured = release(tmp.resolve("custom"), FULL_RELEASE);
        Path appDrop = release(tmp.resolve("app/Drop"), FULL_RELEASE);
        release(tmp.resolve("work/Drop"), FULL_RELEASE);

        assertEquals(configured, paths(Os.WINDOWS).resolve(Optional.of(configured))
                .orElseThrow().scrcpyDir());
        assertEquals(appDrop, paths(Os.WINDOWS).resolve(Optional.of(tmp.resolve("gone")))
                .orElseThrow().scrcpyDir());
    }

    @Test
    void onlyOneLevelDeep() throws IOException {
        release(tmp.resolve("work/Drop/a/b"), FULL_RELEASE);

        assertTrue(paths(Os.WINDOWS).resolve(Optional.empty()).isEmpty());
    }

    @Test
    void nothingFound() {
        assertTrue(paths(Os.WINDOWS).resolve(Optional.empty()).isEmpty());
    }

    @Test
    void exeOnly_reportsEveryMissingCompanion() throws IOException {
        release(tmp.resolve("work/Drop"), List.of("scrcpy.exe"));

        var r = paths(Os.WINDOWS).resolve(Optional.empty()).orElseThrow();

        assertEquals(List.of("scrcpy-server", "adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll", "SDL3.dll",
                "libusb-1.0.dll", "avcodec-*.dll", "avformat-*.dll", "avutil-*.dll", "swresample-*.dll"),
                r.missingFiles());
    }

    @Test
    void ffmpegDllsMatchAnyVersionSuffix() throws IOException {
        List<String> otherVersions = FULL_RELEASE.stream()
                .map(f -> f.replace("avcodec-63", "avcodec-64").replace("avutil-61", "avutil-62"))
                .toList();
        Path dir = release(tmp.resolve("work/Drop"), otherVersions);

        assertTrue(paths(Os.WINDOWS).missingFiles(dir).isEmpty());
    }

    @Test
    void linux_bothDropLayouts() throws IOException {
        Path sub = release(tmp.resolve("work/Drop/scrcpy-linux-x86_64-v5.0.1"), LINUX_RELEASE);
        assertEquals(new ToolPaths.Resolved(sub.resolve("scrcpy"), sub.resolve("adb"), List.of()),
                paths(Os.LINUX).resolve(Optional.empty()).orElseThrow());

        Path drop = release(tmp.resolve("work/Drop"), LINUX_RELEASE);
        assertEquals(drop, paths(Os.LINUX).resolve(Optional.empty()).orElseThrow().scrcpyDir());
    }

    @Test
    void windowsAndLinuxBuildsSideBySide_eachOsGetsItsOwn() throws IOException {
        Path linux = release(tmp.resolve("work/Drop/scrcpy-linux-x86_64-v5.0.1"), LINUX_RELEASE);
        Path windows = release(tmp.resolve("work/Drop/scrcpy-win64-v5.0.1"), FULL_RELEASE);

        assertEquals(linux, paths(Os.LINUX).resolve(Optional.empty()).orElseThrow().scrcpyDir());
        assertEquals(windows, paths(Os.WINDOWS).resolve(Optional.empty()).orElseThrow().scrcpyDir());
    }

    @Test
    void pathIsLast_andAPackageInstallNeedsNoCompanionFiles() throws IOException {
        for (Os os : List.of(Os.WINDOWS, Os.LINUX)) {
            Path bin = Files.createDirectories(tmp.resolve("bin"));
            Path scrcpy = executable(bin.resolve(os.exe("scrcpy")));
            Path adb = executable(bin.resolve(os.exe("adb")));
            assertEquals(new ToolPaths.Resolved(scrcpy, adb, List.of()),
                    paths(os).resolve(Optional.empty()).orElseThrow());
        }
        // Picked by hand in the Tool paths dialog: still a package install.
        assertTrue(paths(Os.LINUX).inFolder(tmp.resolve("bin")).orElseThrow().isComplete());

        Path drop = release(tmp.resolve("work/Drop"), LINUX_RELEASE);
        assertEquals(drop, paths(Os.LINUX).resolve(Optional.empty()).orElseThrow().scrcpyDir());
    }

    @Test
    void adb_besideScrcpyThenDropThenPath() throws IOException {
        Path own = release(tmp.resolve("custom"), List.of("scrcpy", "scrcpy-server"));
        assertEquals(List.of("adb"), paths(Os.LINUX).inFolder(own).orElseThrow().missingFiles());

        Files.createDirectories(tmp.resolve("bin"));
        Path onPath = executable(tmp.resolve("bin/adb"));
        assertEquals(new ToolPaths.Resolved(own.resolve("scrcpy"), onPath, List.of()),
                paths(Os.LINUX).inFolder(own).orElseThrow());

        Path drop = release(tmp.resolve("work/Drop"), List.of("adb"));
        assertEquals(drop.resolve("adb"), paths(Os.LINUX).inFolder(own).orElseThrow().adb());

        Path beside = Files.createFile(own.resolve("adb"));
        assertEquals(beside, paths(Os.LINUX).inFolder(own).orElseThrow().adb());
    }

    @Test
    void linux_scrcpyAlone_reportsServerAndAdb() throws IOException {
        release(tmp.resolve("work/Drop"), List.of("scrcpy"));

        assertEquals(List.of("scrcpy-server", "adb"),
                paths(Os.LINUX).resolve(Optional.empty()).orElseThrow().missingFiles());
    }

    @Test
    void pathValue_skipsEntriesThatArentAbsoluteFolders() {
        String sep = File.pathSeparator;
        Path a = tmp.resolve("a b");
        assertEquals(List.of(a), ToolPaths.pathDirs(sep + "relative" + sep + "bad\0dir" + sep + '"' + a + '"' + sep));
        assertEquals(List.of(), ToolPaths.pathDirs(null));
    }

    private static Path executable(Path file) throws IOException {
        Files.createFile(file).toFile().setExecutable(true); // only has an effect on Linux
        return file;
    }
}
